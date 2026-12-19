# IR Music Studio — FastAPI AI Audio Separation Backend

This folder contains the complete Python FastAPI backend for **Online Processing** (Demucs / MDX-Net neural vocal separation + FFmpeg MP3/M4A/FLAC transcoding).

## Local or Cloud Deployment

```bash
cd backend
python -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
# Optional for full Demucs neural separation:
# pip install demucs torch torchaudio

export IR_STUDIO_API_KEY="your-secret-studio-key"
uvicorn main:app --host 0.0.0.0 --port 8000
```

## Connecting from the Android App

1. Open **IR Music Studio** -> **Settings** -> **AI Processing Engine**.
2. Set **FastAPI Server URL** (e.g., `http://10.0.2.2:8000` on Android Emulator or your HTTPS server URL).
3. Enter your **Server API Key** (never hardcoded in APK source code).
4. Tap **Test Server Health**.
