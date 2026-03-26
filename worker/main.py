import io
import os
import logging
from fastapi import FastAPI, File, UploadFile, HTTPException
from fastapi.responses import Response
from PIL import Image
import rembg

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
logger = logging.getLogger(__name__)

app = FastAPI(title="rembg Worker", version="1.0.0")

MODEL_NAME = os.getenv("MODEL_NAME", "birefnet-general")

# Reuse session for better performance
_session = None


def get_session():
    global _session
    if _session is None:
        logger.info(f"Initializing rembg session with model: {MODEL_NAME}")
        _session = rembg.new_session(MODEL_NAME)
        logger.info("Session initialized successfully")
    return _session


@app.on_event("startup")
async def startup_event():
    """Pre-warm the model on startup to avoid cold start on first request."""
    logger.info("Pre-warming rembg model...")
    try:
        get_session()
        logger.info("Model warm-up complete")
    except Exception as e:
        logger.error(f"Model warm-up failed: {e}")


@app.get("/health")
def health():
    return {"status": "ok", "model": MODEL_NAME}


@app.post("/process")
async def process_image(
    file: UploadFile = File(...),
    quality: str = "free",   # "free" = compressed/resized | "pro" = original resolution
):
    """Remove background from an uploaded image. Returns transparent PNG bytes."""
    logger.info(f"Processing file: {file.filename}, content_type: {file.content_type}, quality: {quality}")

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

        # Resize if needed
        img = Image.open(io.BytesIO(input_bytes))
        original_size = img.size
        if max(img.size) > max_dim:
            img.thumbnail((max_dim, max_dim), Image.LANCZOS)
            buf = io.BytesIO()
            img.save(buf, format="JPEG")
            input_bytes = buf.getvalue()
            logger.info(f"Resized {original_size} → {img.size} (max_dim={max_dim})")

        session = get_session()
        # BiRefNet has built-in high-quality edge detection — alpha matting not needed
        output_bytes = rembg.remove(input_bytes, session=session)

        # Compress PNG output
        out_img = Image.open(io.BytesIO(output_bytes))
        buf = io.BytesIO()
        out_img.save(buf, format="PNG", optimize=True, compress_level=compress_level)
        output_bytes = buf.getvalue()

        logger.info(f"Done: {file.filename} | quality={quality} | output={len(output_bytes)} bytes")

        return Response(
            content=output_bytes,
            media_type="image/png",
            headers={"Content-Disposition": f"attachment; filename=result.png"},
        )

    except HTTPException:
        raise
    except Exception as e:
        logger.error(f"Failed to process {file.filename}: {e}", exc_info=True)
        raise HTTPException(status_code=500, detail=f"Processing failed: {str(e)}")
