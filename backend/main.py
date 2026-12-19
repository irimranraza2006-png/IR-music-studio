import os
import shutil
import uuid
from pathlib import Path
from typing import Dict, Optional

from fastapi import BackgroundTasks, Depends, FastAPI, File, Form, Header, HTTPException, UploadFile
from fastapi.responses import FileResponse
from pydantic import BaseModel

from audio_pipeline import JobState, process_audio_job, validate_authorized_audio_url

app = FastAPI(
    title="IR Music Studio Cloud AI Backend",
    description="AI-Powered Vocal & Music Separation Server (Demucs / MDX-Net / Spectral DSP)",
    version="1.0.0",
)

WORK_DIR = Path(os.getenv("IR_STUDIO_WORK_DIR", "./studio_jobs"))
WORK_DIR.mkdir(parents=True, exist_ok=True)

# Security: Configure IR_STUDIO_API_KEY in server environment variables.
EXPECTED_API_KEY = os.getenv("IR_STUDIO_API_KEY", "").strip()
JOBS: Dict[str, JobState] = {}


def verify_api_key(authorization: Optional[str] = Header(default=None)):
    if not EXPECTED_API_KEY:
        return
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(status_code=401, detail="Missing Bearer API key")
    token = authorization.removeprefix("Bearer ").strip()
    if token != EXPECTED_API_KEY:
        raise HTTPException(status_code=403, detail="Invalid API key")


class LinkCheckRequest(BaseModel):
    url: str


@app.get("/api/v1/health")
def health_check():
    demucs_available = shutil.which("demucs") is not None
    ffmpeg_available = shutil.which("ffmpeg") is not None
    return {
        "status": "ok",
        "service": "IR Music Studio Cloud AI",
        "models": ["htdemucs", "mdx_extra_q", "spectral_dsp"],
        "demucs_installed": demucs_available,
        "ffmpeg_installed": ffmpeg_available,
    }


@app.post("/api/v1/separate", dependencies=[Depends(verify_api_key)])
async def create_separation_job(
    background_tasks: BackgroundTasks,
    file: UploadFile = File(...),
    mode: str = Form("both_stems"),
    model: str = Form("htdemucs"),
    export_format: str = Form("wav"),
    bitrate_kbps: int = Form(192),
):
    job_id = str(uuid.uuid4())
    job_dir = WORK_DIR / job_id
    job_dir.mkdir(parents=True, exist_ok=True)

    safe_filename = Path(file.filename or "audio.wav").name
    input_path = job_dir / safe_filename
    with input_path.open("wb") as buffer:
        shutil.copyfileobj(file.file, buffer)

    state = JobState(
        job_id=job_id,
        status="queued",
        progress=5,
        stage="Queued for Cloud AI processing",
        mode=mode,
        model=model,
        export_format=export_format,
    )
    JOBS[job_id] = state

    background_tasks.add_task(
        process_audio_job,
        state=state,
        input_path=input_path,
        job_dir=job_dir,
        mode=mode,
        model=model,
        export_format=export_format,
        bitrate_kbps=bitrate_kbps,
    )

    return {"job_id": job_id, "status": state.status, "progress": state.progress}


@app.get("/api/v1/jobs/{job_id}", dependencies=[Depends(verify_api_key)])
def get_job_status(job_id: str):
    state = JOBS.get(job_id)
    if not state:
        raise HTTPException(status_code=404, detail="Job not found")
    return {
        "job_id": state.job_id,
        "status": state.status,
        "progress": state.progress,
        "stage": state.stage,
        "primary_ready": state.primary_path is not None and state.primary_path.exists(),
        "secondary_ready": state.secondary_path is not None and state.secondary_path.exists(),
        "error": state.error,
    }


@app.get("/api/v1/jobs/{job_id}/download/{stem}", dependencies=[Depends(verify_api_key)])
def download_stem(job_id: str, stem: str):
    state = JOBS.get(job_id)
    if not state or state.status != "completed":
        raise HTTPException(status_code=404, detail="Processed audio not ready")

    target = state.primary_path if stem == "primary" else state.secondary_path
    if not target or not target.exists():
        raise HTTPException(status_code=404, detail=f"Stem '{stem}' not found")

    return FileResponse(path=str(target), filename=target.name)


@app.post("/api/v1/import-link", dependencies=[Depends(verify_api_key)])
def check_import_link(payload: LinkCheckRequest):
    return validate_authorized_audio_url(payload.url)
