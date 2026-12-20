FROM python:3.11-slim

ARG TORCH_INDEX_URL=https://download.pytorch.org/whl/cu121

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1 \
    HF_HOME=/cache/huggingface \
    TOKENIZERS_PARALLELISM=false

RUN apt-get update && apt-get install -y --no-install-recommends \
    build-essential \
    curl \
    git \
    libgomp1 \
    && rm -rf /var/lib/apt/lists/*

RUN useradd --create-home --shell /bin/bash appuser \
    && mkdir -p /app /cache/huggingface \
    && chown -R appuser:appuser /app /cache

WORKDIR /app

# Install PyTorch from target CUDA or CPU index
RUN pip install --upgrade pip && \
    pip install --index-url ${TORCH_INDEX_URL} torch

# Core ML, quantization, and FastAPI dependencies
RUN pip install \
    "transformers>=4.44.0,<5.0.0" \
    "accelerate>=0.33.0" \
    "bitsandbytes>=0.43.3" \
    "huggingface-hub>=0.24.0" \
    "sentencepiece>=0.2.0" \
    "numpy>=1.26.0,<2.0.0" \
    "scipy>=1.13.0" \
    "fastapi>=0.115.0" \
    "uvicorn[standard]>=0.30.0" \
    "pydantic>=2.8.0" \
    "httpx>=0.27.0" \
    "pypdf>=5.0.0" \
    "python-docx>=1.1.2" \
    "python-multipart>=0.0.12"

COPY --chown=appuser:appuser app.py /app/app.py

USER appuser

EXPOSE 8000

HEALTHCHECK --interval=30s --timeout=10s --start-period=15s --retries=3 \
    CMD curl -fsS http://127.0.0.1:8000/health || exit 1

# Single worker avoids duplicating model weights in VRAM
CMD ["uvicorn", "app:app", "--host", "0.0.0.0", "--port", "8000", "--workers", "1"]
