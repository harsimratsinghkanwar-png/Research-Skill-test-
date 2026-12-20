#!/usr/bin/env bash
set -euo pipefail

# Unified OSS Academic Stack — Linux / WSL2 Deployment Runbook
# Params: HOST_OS=Linux/WSL2 | GPU_VRAM=8GB | ZOTERO_SYNC=API_v3 | REMOTE_TUNNEL=Tailscale

REMOTE_TUNNEL="${REMOTE_TUNNEL:-Tailscale}"
ENV_FILE=".env"

echo "[1/6] Checking Docker & Compose..."
command -v docker >/dev/null 2>&1 || { echo "ERROR: docker not found."; exit 1; }
docker compose version >/dev/null 2>&1 || { echo "ERROR: docker compose v2 plugin not found."; exit 1; }

echo "[2/6] Bootstrapping ${ENV_FILE}..."
if [ ! -f "${ENV_FILE}" ]; then
  cp .env.example "${ENV_FILE}"
  chmod 600 "${ENV_FILE}"
  echo "Created ${ENV_FILE} from .env.example. Populate ZOTERO_LIB_ID, ZOTERO_API_KEY, and HF_TOKEN if needed."
fi
# shellcheck disable=SC1090
set -a && source "${ENV_FILE}" && set +a

echo "[3/6] Probing GPU VRAM to select hardware tier..."
PROFILE="cpu"
VRAM_MB=0
if command -v nvidia-smi >/dev/null 2>&1; then
  VRAM_MB="$(nvidia-smi --query-gpu=memory.total --format=csv,noheader,nounits | head -n1 | tr -d '[:space:]' || echo 0)"
fi

if [ "${VRAM_MB:-0}" -ge 20000 ]; then
  PROFILE="gpu"
  export DETECTOR_MODE="binoculars"
  export MODEL_QUANT="bf16"
  export OLLAMA_DEFAULT_MODEL="${OLLAMA_DEFAULT_MODEL:-qwen2.5:14b-instruct-q4_K_M}"
  export TORCH_INDEX_URL="https://download.pytorch.org/whl/cu121"
  echo "Tier: 24GB_VRAM (${VRAM_MB} MB) -> Binoculars + ${OLLAMA_DEFAULT_MODEL}"
elif [ "${VRAM_MB:-0}" -ge 6500 ]; then
  PROFILE="gpu"
  export DETECTOR_MODE="fast_detect"
  export MODEL_QUANT="4bit"
  export OLLAMA_DEFAULT_MODEL="${OLLAMA_DEFAULT_MODEL:-qwen2.5:7b-instruct-q4_K_M}"
  export TORCH_INDEX_URL="https://download.pytorch.org/whl/cu121"
  echo "Tier: 8GB_VRAM (${VRAM_MB} MB) -> Fast-DetectGPT / 4-bit BNB guard + ${OLLAMA_DEFAULT_MODEL}"
else
  PROFILE="cpu"
  export DETECTOR_MODE="fast_detect"
  export MODEL_QUANT="none"
  export OLLAMA_DEFAULT_MODEL="${OLLAMA_DEFAULT_MODEL:-qwen2.5:3b-instruct}"
  export TORCH_INDEX_URL="https://download.pytorch.org/whl/cpu"
  echo "Tier: CPU-only -> Fast-DetectGPT (CPU fp32) + ${OLLAMA_DEFAULT_MODEL}"
fi

echo "[4/6] Building and launching services (profile=${PROFILE})..."
docker compose --profile "${PROFILE}" up -d --build

echo "[5/6] Waiting for Ollama & pulling academic drafting model..."
OLLAMA_CONTAINER="ollama"
[ "${PROFILE}" = "cpu" ] && OLLAMA_CONTAINER="ollama-cpu"
for _ in $(seq 1 30); do
  if docker exec "${OLLAMA_CONTAINER}" ollama list >/dev/null 2>&1; then
    break
  fi
  sleep 2
done
docker exec "${OLLAMA_CONTAINER}" ollama pull "${OLLAMA_DEFAULT_MODEL}"

echo "[6/6] Binding mobile HTTPS reverse proxy (${REMOTE_TUNNEL})..."
if [ "${REMOTE_TUNNEL}" = "Tailscale" ]; then
  command -v tailscale >/dev/null 2>&1 || { echo "Install Tailscale: curl -fsSL https://tailscale.com/install.sh | sh"; exit 1; }
  sudo tailscale up
  # Open WebUI PWA on HTTPS :443
  sudo tailscale serve --bg --https=443 "http://127.0.0.1:${OPENWEBUI_PORT:-3000}"
  # AI Detector API on HTTPS :8443 (optional for direct Android app access)
  sudo tailscale serve --bg --https=8443 "http://127.0.0.1:${DETECTOR_PORT:-8000}"
  echo "Tailscale Serve active:"
  tailscale serve status
elif [ "${REMOTE_TUNNEL}" = "Cloudflare" ]; then
  command -v cloudflared >/dev/null 2>&1 || { echo "Install cloudflared from https://developers.cloudflare.com/cloudflare-one/connections/connect-networks/downloads/"; exit 1; }
  echo "Starting quick Cloudflare Tunnel for Open WebUI PWA (Ctrl+C to stop)..."
  cloudflared tunnel --url "http://127.0.0.1:${OPENWEBUI_PORT:-3000}"
fi

cat <<'EOF'

Post-Deploy Checklist:
1. Open the HTTPS URL on Android Chrome -> Menu -> "Add to Home screen" (PWA).
2. Open WebUI -> Workspace -> Tools -> "+" -> paste tools/openwebui_suite.py -> Save.
3. Enable the tool on your Academic Writer model preset and set its system prompt to:
   "You are an academic research writer. Always verify citations via search_zotero_cite()
    before citing, and run check_ai_score() on finalized sections."
4. Smoke-test detector locally:
   curl -s http://127.0.0.1:8000/v1/detect -H 'Content-Type: application/json' \
     -d '{"text":"Academic writing integrates empirical findings with grounded citations.","mode":"fast_detect"}' | python3 -m json.tool
EOF
