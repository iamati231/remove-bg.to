FROM python:3.12-slim

WORKDIR /app

# Install system dependencies: curl (healthcheck) + libwebp (Pillow WebP encoding)
RUN apt-get update && apt-get install -y --no-install-recommends \
    curl \
    libwebp7 \
    && rm -rf /var/lib/apt/lists/*

COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY main.py .

# rembg >= 2.0.80 would store models in ~/.rembg by default, outside the volume mounted here.
ENV U2NET_HOME=/root/.u2net

EXPOSE 5000

CMD ["uvicorn", "main:app", "--host", "0.0.0.0", "--port", "5000"]
