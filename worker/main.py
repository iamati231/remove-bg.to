import gc
import io
import os
import logging
import secrets
from contextlib import asynccontextmanager
from fastapi import FastAPI, File, UploadFile, HTTPException, Header
from fastapi.responses import Response
from typing import Optional
from PIL import Image, ImageOps
from pillow_heif import register_heif_opener
import rembg

# HEIC/HEIF-Unterstützung für Pillow aktivieren
register_heif_opener()

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
logger = logging.getLogger(__name__)

MODEL_NAME = os.getenv("MODEL_NAME", "birefnet-general")
WORKER_SECRET = os.getenv("WORKER_SECRET", "")

if not WORKER_SECRET:
    logger.warning("WORKER_SECRET is not set — worker accepts requests from any caller!")


def verify_secret(x_worker_secret: Optional[str]) -> None:
    """Validate the shared secret. No-op when WORKER_SECRET is not configured (dev mode)."""
    if not WORKER_SECRET:
        return
    if not x_worker_secret or not secrets.compare_digest(WORKER_SECRET, x_worker_secret):
        raise HTTPException(status_code=401, detail="Unauthorized")

# Reuse session for better performance
_session = None


def get_session():
    global _session
    if _session is None:
        logger.info(f"Initializing rembg session with model: {MODEL_NAME}")
        _session = rembg.new_session(MODEL_NAME)
        logger.info("Session initialized successfully")
    return _session


@asynccontextmanager
async def lifespan(app: FastAPI):
    """Pre-warm the model on startup to avoid cold start on first request."""
    logger.info("Pre-warming rembg model...")
    try:
        get_session()
        logger.info("Model warm-up complete")
    except Exception as e:
        logger.error(f"Model warm-up failed: {e}")
    yield


app = FastAPI(title="rembg Worker", version="1.0.0", docs_url=None, redoc_url=None, lifespan=lifespan)


@app.get("/health")
def health():
    return {"status": "ok", "model": MODEL_NAME}


@app.post("/process")
async def process_image(
    file: UploadFile = File(...),
    quality: str = "free",          # "free" = compressed/resized | "pro" = original resolution
    output_format: str = "png",     # "png" | "jpeg" | "webp"
    x_worker_secret: Optional[str] = Header(default=None),
):
    """Remove background from an uploaded image. Returns the result in the requested format."""
    verify_secret(x_worker_secret)
    fmt = output_format.lower().strip()
    if fmt not in ("png", "jpeg", "jpg", "webp"):
        fmt = "png"
    if fmt == "jpg":
        fmt = "jpeg"
    logger.info(f"Processing file: {file.filename}, content_type: {file.content_type}, quality: {quality}, output_format: {fmt}")

    try:
        input_bytes = await file.read()

        # Validate that we can actually open this as an image
        try:
            Image.open(io.BytesIO(input_bytes)).verify()
        except Exception:
            raise HTTPException(status_code=400, detail="Invalid or corrupt image file")

        # Quality settings
        is_pro = quality == "pro"
        max_dim = int(os.getenv("MAX_DIM_PRO", "6000")) if is_pro else int(os.getenv("MAX_DIM_FREE", "1500"))
        compress_level = 2 if is_pro else 9

        # Resize if needed (apply EXIF orientation first — fixes 90° rotation on iPhone photos)
        img = Image.open(io.BytesIO(input_bytes))
        img = ImageOps.exif_transpose(img)
        original_size = img.size
        if max(img.size) > max_dim:
            img.thumbnail((max_dim, max_dim), Image.LANCZOS)
            buf = io.BytesIO()
            # JPEG unterstützt kein Alpha (RGBA/LA) → auf RGB konvertieren
            save_img = img.convert("RGB") if img.mode in ("RGBA", "LA", "P") else img
            save_img.save(buf, format="JPEG")
            input_bytes = buf.getvalue()
            logger.info(f"Resized {original_size} → {img.size} (max_dim={max_dim}, mode={img.mode})")

        session = get_session()
        # BiRefNet has built-in high-quality edge detection — alpha matting not needed
        output_bytes = rembg.remove(input_bytes, session=session)
        # Explicitly free intermediate tensors to avoid memory accumulation
        # between consecutive requests (prevents OOM on the second image)
        input_bytes = None
        gc.collect()

        # Convert to requested output format
        out_img = Image.open(io.BytesIO(output_bytes))
        buf = io.BytesIO()
        if fmt == "jpeg":
            # JPEG has no alpha — composite on white background
            bg = Image.new("RGB", out_img.size, (255, 255, 255))
            if out_img.mode in ("RGBA", "LA"):
                bg.paste(out_img, mask=out_img.split()[-1])
            else:
                bg.paste(out_img)
            bg.save(buf, format="JPEG", quality=90, optimize=True)
            media_type = "image/jpeg"
            filename = "result.jpg"
        elif fmt == "webp":
            out_img.save(buf, format="WEBP", lossless=False, quality=90, method=4)
            media_type = "image/webp"
            filename = "result.webp"
        else:  # png (default)
            out_img.save(buf, format="PNG", optimize=True, compress_level=compress_level)
            media_type = "image/png"
            filename = "result.png"
        output_bytes = buf.getvalue()

        logger.info(f"Done: {file.filename} | quality={quality} | format={fmt} | output={len(output_bytes)} bytes")

        return Response(
            content=output_bytes,
            media_type=media_type,
            headers={"Content-Disposition": f"attachment; filename={filename}"},
        )

    except HTTPException:
        raise
    except Exception as e:
        logger.error(f"Failed to process {file.filename}: {e}", exc_info=True)
        raise HTTPException(status_code=500, detail=f"Processing failed: {str(e)}")
