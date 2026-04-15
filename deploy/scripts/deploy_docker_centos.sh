#!/usr/bin/env bash
set -euo pipefail

APP_DIR="/opt/webhook-file-sink"
DATA_DIR="/var/lib/webhook-file-sink"
IMAGE_TAG="webhook-file-sink-java:1.0.0"
CONTAINER_NAME="webhook-file-sink"

if command -v dnf >/dev/null 2>&1; then
  echo "[INFO] dnf detected (CentOS/RHEL 8+)"
  sudo dnf -y update
  sudo dnf -y install dnf-plugins-core
  sudo dnf config-manager --add-repo https://download.docker.com/linux/centos/docker-ce.repo
  sudo dnf -y install docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
elif command -v yum >/dev/null 2>&1; then
  echo "[INFO] yum detected (CentOS 7 style)"
  sudo yum -y update
  sudo yum -y install yum-utils device-mapper-persistent-data lvm2
  sudo yum-config-manager --add-repo https://download.docker.com/linux/centos/docker-ce.repo
  sudo yum -y install docker-ce docker-ce-cli containerd.io
else
  echo "[ERROR] Neither dnf nor yum found. Unsupported OS for this script."
  exit 1
fi

sudo systemctl enable --now docker

sudo mkdir -p "$APP_DIR"
sudo chown -R "$USER":"$USER" "$APP_DIR"

if [[ "$PWD" != "$APP_DIR" ]]; then
  echo "[INFO] Copy repository content to $APP_DIR before running container build."
fi

sudo mkdir -p "$DATA_DIR"
sudo chown -R "$USER":"$USER" "$DATA_DIR"

docker build -t "$IMAGE_TAG" .

docker rm -f "$CONTAINER_NAME" 2>/dev/null || true

docker run -d \
  --name "$CONTAINER_NAME" \
  --restart unless-stopped \
  -p 8000:8000 \
  -e PORT=8000 \
  -e WEBHOOK_FILE_PATH=/data/webhook-events.ndjson \
  -v "$DATA_DIR":/data \
  "$IMAGE_TAG"

echo "[INFO] Deployment complete."
echo "[INFO] Health check: curl -i http://127.0.0.1:8000/healthz"
