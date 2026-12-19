import shutil
import subprocess
from dataclasses import dataclass
from pathlib import Path
from typing import Optional
from urllib.parse import urlparse

import numpy as np
from scipy.io import wavfile
from scipy.signal import butter, filtfilt


@dataclass
class JobState:
    job_id: str
    status: str
    progress: int
    stage: str
    mode: str
    model: str
    export_format: str
    primary_path: Optional[Path] = None
    secondary_path: Optional[Path] = None
    error: Optional[str] = None


RESTRICTED_DOMAINS = (
    "youtube.com",
    "youtu.be",
    "facebook.com",
    "fb.watch",
    "instagram.com",
    "tiktok.com",
    "spotify.com",
)


def validate_authorized_audio_url(url: str) -> dict:
    parsed = urlparse(url.strip())
    if parsed.scheme not in ("http", "https") or not parsed.netloc:
        return {"allowed": False, "reason": "Invalid HTTP/HTTPS URL."}

    host = parsed.netloc.lower()
    if any(domain in host for domain in RESTRICTED_DOMAINS):
        return {
            "allowed": False,
            "platform": host,
            "reason": (
                "Direct audio downloading from this platform is restricted by copyright and "
                "platform Terms of Service. Please upload your local audio file instead."
            ),
        }
    return {"allowed": True, "url": url.strip()}


def process_audio_job(
    state: JobState,
    input_path: Path,
    job_dir: Path,
    mode: str,
    model: str,
    export_format: str,
    bitrate_kbps: int,
):
    try:
        state.status = "processing"
        state.progress = 15
        state.stage = "Decoding audio stream..."

        wav_input = job_dir / "normalized_input.wav"
        if shutil.which("ffmpeg"):
            subprocess.run(
                ["ffmpeg", "-y", "-i", str(input_path), "-ar", "44100", "-ac", "2", str(wav_input)],
                check=True,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
            )
        else:
            wav_input = input_path

        demucs_bin = shutil.which("demucs")
        if demucs_bin and mode in ("vocal_remover", "music_remover", "both_stems"):
            state.progress = 35
            state.stage = f"Running {model} neural separation..."
            demucs_out = job_dir / "demucs_out"
            subprocess.run(
                [demucs_bin, "--two-stems=vocals", "-n", model, "-o", str(demucs_out), str(wav_input)],
                check=True,
            )
            stem_dir = next((demucs_out / model).iterdir())
            vocals_wav = stem_dir / "vocals.wav"
            no_vocals_wav = stem_dir / "no_vocals.wav"

            if mode == "vocal_remover":
                prim_wav, sec_wav = no_vocals_wav, None
            elif mode == "music_remover":
                prim_wav, sec_wav = vocals_wav, None
            else:
                prim_wav, sec_wav = vocals_wav, no_vocals_wav
        else:
            state.progress = 45
            state.stage = "Running studio spectral DSP pipeline..."
            prim_wav = job_dir / "primary.wav"
            sec_wav = job_dir / "secondary.wav" if mode == "both_stems" else None
            _run_scipy_fallback(wav_input, prim_wav, sec_wav, mode)

        state.progress = 85
        state.stage = f"Encoding output ({export_format.upper()})..."
        state.primary_path = _transcode_if_needed(prim_wav, job_dir / f"primary.{export_format}", export_format, bitrate_kbps)
        if sec_wav is not None:
            state.secondary_path = _transcode_if_needed(sec_wav, job_dir / f"secondary.{export_format}", export_format, bitrate_kbps)

        state.progress = 100
        state.status = "completed"
        state.stage = "Completed"
    except Exception as exc:
        state.status = "failed"
        state.error = str(exc)
        state.stage = "Failed"


def _run_scipy_fallback(wav_in: Path, prim_out: Path, sec_out: Optional[Path], mode: str):
    sr, data = wavfile.read(str(wav_in))
    audio = data.astype(np.float32) / 32768.0
    if audio.ndim == 1:
        audio = np.stack([audio, audio], axis=1)

    mid = 0.5 * (audio[:, 0] + audio[:, 1])
    side = 0.5 * (audio[:, 0] - audio[:, 1])

    b_hp, a_hp = butter(4, 120.0 / (0.5 * sr), btype="high")
    vocal_est = filtfilt(b_hp, a_hp, mid)

    if mode == "vocal_remover":
        inst = np.stack([side + 0.15 * mid, -side + 0.15 * mid], axis=1)
        _save_wav(prim_out, sr, inst)
    elif mode == "music_remover":
        _save_wav(prim_out, sr, np.stack([vocal_est, vocal_est], axis=1))
    elif mode == "both_stems":
        _save_wav(prim_out, sr, np.stack([vocal_est, vocal_est], axis=1))
        inst = np.stack([side + 0.15 * mid, -side + 0.15 * mid], axis=1)
        if sec_out:
            _save_wav(sec_out, sr, inst)
    elif mode == "voice_enhancer":
        b_v, a_v = butter(2, 85.0 / (0.5 * sr), btype="high")
        enhanced = np.tanh(filtfilt(b_v, a_v, audio, axis=0) * 1.35)
        _save_wav(prim_out, sr, enhanced)
    else:
        # Noise reduction gate
        rms = np.sqrt(np.mean(audio ** 2, axis=1, keepdims=True))
        gate = np.clip((rms - 0.012) / 0.02, 0.12, 1.0)
        _save_wav(prim_out, sr, audio * gate)


def _save_wav(path: Path, sr: int, audio: np.ndarray):
    clipped = np.clip(audio, -1.0, 1.0)
    pcm16 = (clipped * 32767.0).astype(np.int16)
    wavfile.write(str(path), sr, pcm16)


def _transcode_if_needed(src_wav: Path, dst_path: Path, fmt: str, bitrate_kbps: int) -> Path:
    if fmt.lower() == "wav" or not shutil.which("ffmpeg"):
        if src_wav != dst_path and fmt.lower() == "wav":
            shutil.copy2(src_wav, dst_path)
            return dst_path
        return src_wav
    subprocess.run(
        ["ffmpeg", "-y", "-i", str(src_wav), "-b:a", f"{bitrate_kbps}k", str(dst_path)],
        check=True,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )
    return dst_path
