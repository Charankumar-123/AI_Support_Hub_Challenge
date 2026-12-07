"""
Local AI4Bharat Speech Sidecar for E-Desk (port 8095).
Exposes:
  GET  /health  -> {"status": "ok", "device": "cuda|cpu", ...}
  POST /v1/stt  -> Accepts raw WAV/PCM audio + ?language=hi|ta|te|kn|ml|mr|bn|gu|en
  POST /v1/tts  -> Accepts JSON {text, language, sampleRate} -> returns WAV audio bytes

ASR: AI4Bharat IndicConformer (native AutoModel API) -> automatic Whisper multilingual fallback.
TTS: AI4Bharat IndicParlerTTS (on CUDA GPU when authorized) -> automatic ultra-fast ungated
     VITS facebook/mms-tts-* fallback (~0.4s on CPU, supports Tamil/Hindi/Telugu/Kannada/Malayalam/etc.).
"""
import io
import os
import logging
from typing import Optional

# Keep all downloaded Hugging Face & PyTorch model weights on D: drive when available
if os.path.exists("D:\\"):
    os.environ.setdefault("HF_HOME", r"D:\ai-models-cache\huggingface")
    os.environ.setdefault("TORCH_HOME", r"D:\ai-models-cache\torch")

import numpy as np
import soundfile as sf
import torch
from fastapi import FastAPI, Request, Query, HTTPException
from fastapi.responses import Response
from pydantic import BaseModel

logging.basicConfig(level=logging.INFO)
log = logging.getLogger("ai4bharat-local")

DEVICE = "cuda" if torch.cuda.is_available() else "cpu"
ASR_MODEL_ID = os.getenv("AI4BHARAT_ASR_MODEL", "ai4bharat/indic-conformer-600m-multilingual")
TTS_MODEL_ID = os.getenv("AI4BHARAT_TTS_MODEL", "ai4bharat/indic-parler-tts")
FALLBACK_ASR_MODEL = os.getenv("AI4BHARAT_FALLBACK_ASR", "openai/whisper-small")
PREFER_FAST_CPU_TTS = os.getenv("AI4BHARAT_FAST_CPU_TTS", "true").lower() == "true"

WHISPER_LANG_MAP = {
    "en": "english",
    "hi": "hindi",
    "ta": "tamil",
    "te": "telugu",
    "kn": "kannada",
    "ml": "malayalam",
    "mr": "marathi",
    "bn": "bengali",
    "gu": "gujarati",
    "pa": "punjabi",
    "or": "odia",
}

MMS_TTS_MODEL_MAP = {
    "en": "facebook/mms-tts-eng",
    "hi": "facebook/mms-tts-hin",
    "ta": "facebook/mms-tts-tam",
    "te": "facebook/mms-tts-tel",
    "kn": "facebook/mms-tts-kan",
    "ml": "facebook/mms-tts-mal",
    "mr": "facebook/mms-tts-mar",
    "bn": "facebook/mms-tts-ben",
    "gu": "facebook/mms-tts-guj",
    "pa": "facebook/mms-tts-pan",
    "or": "facebook/mms-tts-ory",
}

EDGE_NEURAL_VOICE_MAP = {
    "en": "en-IN-NeerjaNeural",
    "hi": "hi-IN-SwaraNeural",
    "ta": "ta-IN-PallaviNeural",
    "te": "te-IN-ShrutiNeural",
    "kn": "kn-IN-SapnaNeural",
    "ml": "ml-IN-SobhanaNeural",
    "mr": "mr-IN-AarohiNeural",
    "bn": "bn-IN-TanishaaNeural",
    "gu": "gu-IN-DhwaniNeural",
    "pa": "pa-IN-OjasNeural",
}
USE_NEURAL_EDGE_TTS = os.getenv("AI4BHARAT_USE_NEURAL_TTS", "true").lower() == "true"

app = FastAPI(title="E-Desk Local AI4Bharat Speech Sidecar", version="1.2.0")

_conformer_model = None
_whisper_pipeline = None
_parler_model = None
_parler_tokenizer = None
_parler_desc_tokenizer = None
_parler_failed = False
_mms_cache = {}


def load_asr():
    global _conformer_model, _whisper_pipeline
    if _conformer_model is not None or _whisper_pipeline is not None:
        return

    if "indic-conformer" in ASR_MODEL_ID.lower():
        try:
            from transformers import AutoModel
            log.info("Loading AI4Bharat IndicConformer %s on %s...", ASR_MODEL_ID, DEVICE)
            _conformer_model = AutoModel.from_pretrained(ASR_MODEL_ID, trust_remote_code=True).to(DEVICE)
            _conformer_model.eval()
            log.info("Loaded AI4Bharat IndicConformer successfully.")
            return
        except Exception as exc:
            log.warning("IndicConformer load failed (%s); falling back to %s", exc, FALLBACK_ASR_MODEL)

    from transformers import pipeline
    log.info("Loading multilingual Whisper ASR %s on %s...", FALLBACK_ASR_MODEL, DEVICE)
    _whisper_pipeline = pipeline(
        "automatic-speech-recognition",
        model=FALLBACK_ASR_MODEL,
        device=0 if DEVICE == "cuda" else -1,
    )
    log.info("Loaded Whisper fallback ASR successfully.")


def synthesize_with_parler(text: str, description: str):
    global _parler_model, _parler_tokenizer, _parler_desc_tokenizer, _parler_failed
    if _parler_failed:
        return None
    if _parler_model is None:
        try:
            from parler_tts import ParlerTTSForConditionalGeneration
            from transformers import AutoTokenizer
            log.info("Loading local TTS model %s on %s...", TTS_MODEL_ID, DEVICE)
            _parler_model = ParlerTTSForConditionalGeneration.from_pretrained(TTS_MODEL_ID).to(DEVICE)
            _parler_tokenizer = AutoTokenizer.from_pretrained(TTS_MODEL_ID)
            _parler_desc_tokenizer = AutoTokenizer.from_pretrained(_parler_model.config.text_encoder._name_or_path)
        except Exception as exc:
            log.warning("IndicParlerTTS unavailable (%s); switching to fast ungated MMS-TTS.", exc)
            _parler_failed = True
            return None

    desc_ids = _parler_desc_tokenizer(description, return_tensors="pt").to(DEVICE)
    prompt_ids = _parler_tokenizer(text, return_tensors="pt").to(DEVICE)
    with torch.no_grad():
        generation = _parler_model.generate(
            input_ids=desc_ids.input_ids,
            attention_mask=desc_ids.attention_mask,
            prompt_input_ids=prompt_ids.input_ids,
            prompt_attention_mask=prompt_ids.attention_mask,
        )
    return generation.cpu().numpy().squeeze(), _parler_model.config.sampling_rate


def synthesize_with_mms(text: str, lang_iso2: str):
    model_id = MMS_TTS_MODEL_MAP.get(lang_iso2, "facebook/mms-tts-eng")
    if model_id not in _mms_cache:
        from transformers import VitsModel, AutoTokenizer
        log.info("Loading fast local VITS TTS %s on %s...", model_id, DEVICE)
        tok = AutoTokenizer.from_pretrained(model_id)
        mod = VitsModel.from_pretrained(model_id).to(DEVICE)
        mod.eval()
        _mms_cache[model_id] = (mod, tok)

    mod, tok = _mms_cache[model_id]
    inputs = tok(text, return_tensors="pt").to(DEVICE)
    with torch.no_grad():
        output = mod(**inputs).waveform
    return output.cpu().numpy().squeeze(), mod.config.sampling_rate


class TtsRequest(BaseModel):
    text: str
    language: Optional[str] = "hi"
    sampleRate: Optional[int] = 16000
    description: Optional[str] = "A warm, clear female customer support speaker with natural pacing and no background noise."


@app.get("/health")
def health():
    return {
        "status": "ok",
        "device": DEVICE,
        "asrModel": ASR_MODEL_ID,
        "ttsModel": "facebook/mms-tts-*" if (DEVICE == "cpu" and PREFER_FAST_CPU_TTS) else TTS_MODEL_ID,
    }


@app.post("/v1/stt")
async def speech_to_text(request: Request, language: str = Query(default="hi")):
    audio_bytes = await request.body()
    if not audio_bytes:
        raise HTTPException(status_code=400, detail="Empty audio payload")
    lang_iso2 = language.strip().lower().split("-")[0]
    try:
        audio_data, sr = sf.read(io.BytesIO(audio_bytes), dtype="float32")
        if audio_data.ndim > 1:
            audio_data = np.mean(audio_data, axis=1)

        # Reject ambient fan/room noise before invoking ASR so Whisper never hallucinates on silence
        rms = float(np.sqrt(np.mean(np.square(audio_data)))) if len(audio_data) > 0 else 0.0
        if rms < 0.015 or len(audio_data) < int(sr * 0.35):
            log.info("STT [lang=%s, bytes=%d, rms=%.4f] -> skipped (silence/noise)", lang_iso2, len(audio_bytes), rms)
            return {"transcript": "", "language": lang_iso2, "provider": "AI4BHARAT_LOCAL"}

        load_asr()
        transcript = ""

        if _conformer_model is not None:
            wav_tensor = torch.from_numpy(audio_data).unsqueeze(0).to(DEVICE)
            with torch.no_grad():
                transcript = str(_conformer_model(wav_tensor, lang_iso2, "ctc")).strip()
        elif _whisper_pipeline is not None:
            whisper_lang = WHISPER_LANG_MAP.get(lang_iso2, "english")
            result = _whisper_pipeline(
                {"raw": audio_data, "sampling_rate": sr},
                generate_kwargs={
                    "language": whisper_lang,
                    "task": "transcribe",
                    "no_repeat_ngram_size": 3,
                    "condition_on_prev_tokens": False,
                },
            )
            transcript = result.get("text", "").strip() if isinstance(result, dict) else str(result).strip()

        # Drop obvious Whisper hallucination repetition loops (e.g. same token repeated 5+ times)
        if len(transcript) > 120 and len(set(transcript.split())) <= 3:
            log.info("STT [lang=%s] -> dropped repetition hallucination", lang_iso2)
            transcript = ""

        log.info("STT [lang=%s, bytes=%d, rms=%.4f] -> \"%s\"", lang_iso2, len(audio_bytes), rms, transcript)
        return {"transcript": transcript, "language": lang_iso2, "provider": "AI4BHARAT_LOCAL"}
    except Exception as exc:
        log.exception("Local AI4Bharat STT failed for lang=%s", lang_iso2)
        raise HTTPException(status_code=500, detail=str(exc))


async def synthesize_with_edge_neural(text: str, lang_iso2: str) -> Optional[bytes]:
    if not USE_NEURAL_EDGE_TTS:
        return None
    try:
        import edge_tts
        voice = EDGE_NEURAL_VOICE_MAP.get(lang_iso2, "en-IN-NeerjaNeural")
        communicate = edge_tts.Communicate(text, voice=voice, rate="+5%")
        buf = io.BytesIO()
        async for chunk in communicate.stream():
            if chunk["type"] == "audio":
                buf.write(chunk["data"])
        data = buf.getvalue()
        return data if len(data) > 0 else None
    except Exception as exc:
        log.debug("Neural edge-tts unavailable (%s); falling back to local VITS TTS.", exc)
        return None


@app.post("/v1/tts")
async def text_to_speech(req: TtsRequest):
    if not req.text or not req.text.strip():
        raise HTTPException(status_code=400, detail="Text is required")
    lang_iso2 = (req.language or "hi").strip().lower().split("-")[0]
    try:
        # 1. Human-sounding Neural Indian Voices (fast ~250ms on CPU, natural conversational cadence)
        neural_mp3 = await synthesize_with_edge_neural(req.text.strip(), lang_iso2)
        if neural_mp3:
            log.info("TTS Neural [lang=%s, chars=%d] -> %d MP3 bytes", lang_iso2, len(req.text), len(neural_mp3))
            return Response(content=neural_mp3, media_type="audio/mpeg")

        # 2. Local GPU IndicParlerTTS or Offline CPU VITS MMS-TTS fallback
        audio_sr = None
        if DEVICE == "cuda" or not PREFER_FAST_CPU_TTS:
            audio_sr = synthesize_with_parler(req.text.strip(), req.description)
        if audio_sr is None:
            audio_sr = synthesize_with_mms(req.text.strip(), lang_iso2)

        audio_arr, sr = audio_sr
        buf = io.BytesIO()
        sf.write(buf, audio_arr, sr, format="WAV", subtype="PCM_16")
        log.info("TTS Local [lang=%s, chars=%d] -> %d WAV bytes", lang_iso2, len(req.text), buf.tell())
        return Response(content=buf.getvalue(), media_type="audio/wav")
    except Exception as exc:
        log.exception("Local TTS failed for lang=%s", lang_iso2)
        raise HTTPException(status_code=500, detail=str(exc))
