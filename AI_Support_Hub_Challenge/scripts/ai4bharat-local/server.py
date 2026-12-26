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
import asyncio
import io
import os
import logging
import threading
from contextlib import asynccontextmanager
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

INDIC_SCRIPT_RANGES = {
    "hi": (0x0900, 0x097F),
    "mr": (0x0900, 0x097F),
    "bn": (0x0980, 0x09FF),
    "pa": (0x0A00, 0x0A7F),
    "gu": (0x0A80, 0x0AFF),
    "or": (0x0B00, 0x0B7F),
    "ta": (0x0B80, 0x0BFF),
    "te": (0x0C00, 0x0C7F),
    "kn": (0x0C80, 0x0CFF),
    "ml": (0x0D00, 0x0D7F),
}

FOREIGN_SCRIPT_RANGES = (
    (0x0400, 0x04FF),  # Cyrillic
    (0x0590, 0x05FF),  # Hebrew
    (0x0600, 0x06FF),  # Arabic / Urdu
    (0x0E00, 0x0E7F),  # Thai
    (0x3040, 0x30FF),  # Hiragana / Katakana
    (0x4E00, 0x9FFF),  # CJK
    (0xAC00, 0xD7AF),  # Hangul
)

INDIC_WHISPER_MODELS = {
    "te": os.getenv("AI4BHARAT_TE_ASR", "vasista22/whisper-telugu-base"),
    "hi": os.getenv("AI4BHARAT_HI_ASR", "vasista22/whisper-hindi-small"),
    "ta": os.getenv("AI4BHARAT_TA_ASR", "vasista22/whisper-tamil-small"),
    "kn": os.getenv("AI4BHARAT_KN_ASR", "vasista22/whisper-kannada-small"),
    "gu": os.getenv("AI4BHARAT_GU_ASR", "vasista22/whisper-gujarati-small"),
}
PRELOAD_ASR_LANG = os.getenv("AI4BHARAT_PRELOAD_LANG", "te").strip().lower().split("-")[0]

_asr_lock = threading.Lock()
_conformer_model = None
_whisper_pipeline = None
_indic_whisper_cache = {}
_base_whisper_gen_config = None
_suppress_tokens_cache = {}
_asr_loading = False
_asr_error = None
_parler_model = None
_parler_tokenizer = None
_parler_desc_tokenizer = None
_parler_failed = False
_mms_cache = {}


def _has_hf_token() -> bool:
    return bool(
        os.getenv("HF_TOKEN")
        or os.getenv("HUGGING_FACE_HUB_TOKEN")
        or os.getenv("HUGGINGFACE_HUB_TOKEN")
    )


def _load_base_whisper_gen_config():
    global _base_whisper_gen_config
    if _base_whisper_gen_config is not None:
        return _base_whisper_gen_config
    from transformers import GenerationConfig
    try:
        _base_whisper_gen_config = GenerationConfig.from_pretrained(FALLBACK_ASR_MODEL, local_files_only=True)
    except Exception:
        _base_whisper_gen_config = GenerationConfig.from_pretrained(FALLBACK_ASR_MODEL)
    return _base_whisper_gen_config


def _load_whisper_pipeline(model_id: str):
    from transformers import pipeline
    log.info("Loading Whisper ASR %s on %s...", model_id, DEVICE)
    pipe = pipeline(
        "automatic-speech-recognition",
        model=model_id,
        device=0 if DEVICE == "cuda" else -1,
    )
    if model_id != FALLBACK_ASR_MODEL:
        base_cfg = _load_base_whisper_gen_config()
        pipe.model.generation_config = base_cfg
        pipe.generation_config = base_cfg
    log.info("Loaded Whisper ASR %s successfully.", model_id)
    return pipe


def _get_whisper_pipeline_for_lang(lang_iso2: str):
    global _whisper_pipeline
    target_model = INDIC_WHISPER_MODELS.get(lang_iso2, FALLBACK_ASR_MODEL)
    if target_model in _indic_whisper_cache:
        return target_model, _indic_whisper_cache[target_model]
    with _asr_lock:
        if target_model in _indic_whisper_cache:
            return target_model, _indic_whisper_cache[target_model]
        try:
            pipe = _load_whisper_pipeline(target_model)
            _indic_whisper_cache[target_model] = pipe
            if _whisper_pipeline is None:
                _whisper_pipeline = pipe
            return target_model, pipe
        except Exception as exc:
            log.warning("Failed to load Indic Whisper %s (%s); falling back to %s", target_model, exc, FALLBACK_ASR_MODEL)
            if FALLBACK_ASR_MODEL not in _indic_whisper_cache:
                _indic_whisper_cache[FALLBACK_ASR_MODEL] = _load_whisper_pipeline(FALLBACK_ASR_MODEL)
            if _whisper_pipeline is None:
                _whisper_pipeline = _indic_whisper_cache[FALLBACK_ASR_MODEL]
            return FALLBACK_ASR_MODEL, _indic_whisper_cache[FALLBACK_ASR_MODEL]


def load_asr(lang_iso2: str = "te"):
    global _conformer_model, _whisper_pipeline, _asr_loading, _asr_error
    if _conformer_model is not None or _indic_whisper_cache:
        return

    with _asr_lock:
        if _conformer_model is not None or _indic_whisper_cache:
            return
        _asr_loading = True
        _asr_error = None
        try:
            if "indic-conformer" in ASR_MODEL_ID.lower():
                if _has_hf_token():
                    try:
                        from transformers import AutoModel
                        log.info("Loading AI4Bharat IndicConformer %s on %s...", ASR_MODEL_ID, DEVICE)
                        _conformer_model = AutoModel.from_pretrained(ASR_MODEL_ID, trust_remote_code=True).to(DEVICE)
                        _conformer_model.eval()
                        log.info("Loaded AI4Bharat IndicConformer successfully.")
                        return
                    except Exception as exc:
                        log.warning("IndicConformer load failed (%s); falling back to Indic Whisper", exc)
                else:
                    log.info("HF_TOKEN not set for gated %s; loading ungated Indic Whisper ASR directly.", ASR_MODEL_ID)

            preload_model = INDIC_WHISPER_MODELS.get(lang_iso2, FALLBACK_ASR_MODEL)
            pipe = _load_whisper_pipeline(preload_model)
            _indic_whisper_cache[preload_model] = pipe
            _whisper_pipeline = pipe
        except Exception as exc:
            _asr_error = str(exc)
            raise
        finally:
            _asr_loading = False


@asynccontextmanager
async def lifespan(_app: FastAPI):
    # Pre-warm ASR model in a background worker thread so /health stays non-blocking
    # and the first spoken turn does not stall waiting for model download/load.
    threading.Thread(target=_safe_preload_asr, name="asr-preload", daemon=True).start()
    yield


def _safe_preload_asr():
    try:
        load_asr(PRELOAD_ASR_LANG)
    except Exception as exc:
        log.warning("Background ASR preload failed (will retry on request): %s", exc)


app = FastAPI(title="E-Desk Local AI4Bharat Speech Sidecar", version="1.2.0", lifespan=lifespan)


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
    loaded_models = list(_indic_whisper_cache.keys())
    return {
        "status": "ok",
        "device": DEVICE,
        "asrModel": ASR_MODEL_ID if _conformer_model is not None else (loaded_models[0] if loaded_models else INDIC_WHISPER_MODELS.get(PRELOAD_ASR_LANG, FALLBACK_ASR_MODEL)),
        "asrLoadedModels": loaded_models,
        "asrReady": (_conformer_model is not None or bool(_indic_whisper_cache)),
        "asrLoading": _asr_loading,
        "asrError": _asr_error,
        "ttsModel": "facebook/mms-tts-*" if (DEVICE == "cpu" and PREFER_FAST_CPU_TTS) else TTS_MODEL_ID,
    }


def _is_char_disallowed_for_lang(ch: str, lang_iso2: str) -> bool:
    cp = ord(ch)
    target_range = INDIC_SCRIPT_RANGES.get(lang_iso2)
    if target_range and target_range[0] <= cp <= target_range[1]:
        return False
    for lo, hi in INDIC_SCRIPT_RANGES.values():
        if lo <= cp <= hi:
            return True
    for lo, hi in FOREIGN_SCRIPT_RANGES:
        if lo <= cp <= hi:
            return True
    return False


def _get_script_suppress_tokens(lang_iso2: str, model_id: str, pipe):
    if pipe is None:
        return None
    cache_key = (model_id, lang_iso2)
    if cache_key in _suppress_tokens_cache:
        return _suppress_tokens_cache[cache_key]

    tok = pipe.tokenizer
    base_sup = list(pipe.model.generation_config.suppress_tokens or [])
    extra_sup = []
    for tid in range(tok.vocab_size):
        decoded = tok.decode([tid], skip_special_tokens=True)
        if any(_is_char_disallowed_for_lang(ch, lang_iso2) for ch in decoded):
            extra_sup.append(tid)
    merged = sorted(set(base_sup + extra_sup))
    _suppress_tokens_cache[cache_key] = merged
    log.info("Cached %d script-restricted suppress_tokens for model=%s lang=%s", len(merged), model_id, lang_iso2)
    return merged


def _strip_disallowed_scripts(text: str, lang_iso2: str) -> str:
    if not text:
        return ""
    cleaned = "".join(ch for ch in text if not _is_char_disallowed_for_lang(ch, lang_iso2))
    return " ".join(cleaned.split()).strip()


def _run_stt_blocking(audio_data: np.ndarray, sr: int, lang_iso2: str) -> str:
    load_asr(lang_iso2)
    transcript = ""
    if _conformer_model is not None:
        wav_tensor = torch.from_numpy(audio_data).unsqueeze(0).to(DEVICE)
        with torch.no_grad():
            transcript = str(_conformer_model(wav_tensor, lang_iso2, "ctc")).strip()
    else:
        model_id, pipe = _get_whisper_pipeline_for_lang(lang_iso2)
        whisper_lang = WHISPER_LANG_MAP.get(lang_iso2, "english")
        gen_kwargs = {
            "language": whisper_lang,
            "task": "transcribe",
        }
        # Only restrict vocab on generic multilingual Whisper; fine-tuned Indic models
        # (e.g. vasista22/whisper-telugu-base) already decode in their target script.
        if model_id == FALLBACK_ASR_MODEL:
            gen_kwargs["no_repeat_ngram_size"] = 3
            gen_kwargs["condition_on_prev_tokens"] = False
            sup_tokens = _get_script_suppress_tokens(lang_iso2, model_id, pipe)
            if sup_tokens:
                gen_kwargs["suppress_tokens"] = sup_tokens
        result = pipe(
            {"raw": audio_data, "sampling_rate": sr},
            generate_kwargs=gen_kwargs,
        )
        transcript = result.get("text", "").strip() if isinstance(result, dict) else str(result).strip()

    transcript = _strip_disallowed_scripts(transcript, lang_iso2)
    if len(transcript) > 120 and len(set(transcript.split())) <= 3:
        log.info("STT [lang=%s] -> dropped repetition hallucination", lang_iso2)
        return ""
    return transcript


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

        transcript = await asyncio.to_thread(_run_stt_blocking, audio_data, sr, lang_iso2)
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

        # 2. Local GPU IndicParlerTTS or Offline CPU VITS MMS-TTS fallback (run off event loop)
        def _run_local_tts():
            audio_sr = None
            if DEVICE == "cuda" or not PREFER_FAST_CPU_TTS:
                audio_sr = synthesize_with_parler(req.text.strip(), req.description)
            if audio_sr is None:
                audio_sr = synthesize_with_mms(req.text.strip(), lang_iso2)
            audio_arr, sr = audio_sr
            buf = io.BytesIO()
            sf.write(buf, audio_arr, sr, format="WAV", subtype="PCM_16")
            return buf.getvalue()

        wav_bytes = await asyncio.to_thread(_run_local_tts)
        log.info("TTS Local [lang=%s, chars=%d] -> %d WAV bytes", lang_iso2, len(req.text), len(wav_bytes))
        return Response(content=wav_bytes, media_type="audio/wav")
    except Exception as exc:
        log.exception("Local TTS failed for lang=%s", lang_iso2)
        raise HTTPException(status_code=500, detail=str(exc))
