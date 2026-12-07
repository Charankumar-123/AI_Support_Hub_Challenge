# Local AI4Bharat Speech Sidecar (`AI4BHARAT_LOCAL`)

Self-hosted FastAPI sidecar that powers E-Desk's `Ai4BharatLocalSttStrategy` and `Ai4BharatLocalTtsStrategy` on `http://127.0.0.1:8095`.

## Quick Start (Windows PowerShell)

```powershell
cd scripts\ai4bharat-local
python -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r requirements.txt
uvicorn server:app --host 127.0.0.1 --port 8095
```

## Notes
- `voice-streaming-service` automatically checks `http://127.0.0.1:8095/health` (cached 30s).
- If this sidecar is running, `VOICE_SPEECH_MODE=AUTO` + `VOICE_INDIC_PRIMARY=AI4BHARAT_LOCAL` automatically routes Indian languages (`hi`, `ta`, `te`, `kn`, `ml`, `mr`, `bn`, `gu`) to it with zero API cost.
- If this sidecar is stopped, `voice-streaming-service` automatically fails over to `SARVAM` -> `BHASHINI` -> `DEEPGRAM` with zero errors.
- For sub-second real-time voice latency, an NVIDIA GPU (6GB+ VRAM) is strongly recommended.
