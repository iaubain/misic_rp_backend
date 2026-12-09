#!/usr/bin/env bash
# -----------------------------------------------------------------------------
# ParkingManager image-rollout helper. Run on the server from the directory that
# holds docker-compose.yml (and optionally the .tar.gz artefact).
#
# Usage:
#   ./deploy.sh                                   # pick newest *.tar.gz here
#   ./deploy.sh parking-manager-0.0.17-amd64.tar.gz
#   COMPOSE_FILE=/opt/pm/docker-compose.yml ./deploy.sh ~/parking-manager-*.tar.gz
#
# What it does:
#   1. Loads the image tar into the local docker daemon.
#   2. Reads the resulting tag (e.g. parking-manager:0.0.17-amd64).
#   3. Rewrites the "image:" line in docker-compose.yml (one backup kept).
#   4. docker compose up -d (recreates the app container with the new image).
#   5. Tails the last 50 log lines so you see the boot banner.
# -----------------------------------------------------------------------------
set -euo pipefail

TARBALL="${1:-}"
COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.yml}"
SERVICE="${SERVICE:-app}"

if [[ -z "$TARBALL" ]]; then
    TARBALL="$(ls -1t ./*.tar.gz 2>/dev/null | head -n1 || true)"
    if [[ -z "$TARBALL" ]]; then
        echo "deploy.sh: no tarball argument and no *.tar.gz in current directory" >&2
        exit 1
    fi
    echo "deploy.sh: picked newest tarball -> $TARBALL"
fi

if [[ ! -f "$TARBALL" ]]; then
    echo "deploy.sh: file not found: $TARBALL" >&2
    exit 1
fi

if [[ ! -f "$COMPOSE_FILE" ]]; then
    echo "deploy.sh: compose file not found: $COMPOSE_FILE (override with COMPOSE_FILE=)" >&2
    exit 1
fi

if ! command -v docker >/dev/null 2>&1; then
    echo "deploy.sh: docker not on PATH" >&2
    exit 1
fi

echo "deploy.sh: loading $TARBALL ..."
if [[ "$TARBALL" == *.gz ]]; then
    LOAD_OUT="$(gunzip -c "$TARBALL" | docker load)"
else
    LOAD_OUT="$(docker load -i "$TARBALL")"
fi
echo "$LOAD_OUT"

# docker load prints a line like: "Loaded image: parking-manager:0.0.17-amd64"
# (sometimes multiple lines for multi-arch tars — we take the first parking-manager match).
IMAGE_TAG="$(echo "$LOAD_OUT" | grep -oE 'parking-manager:[^[:space:],]+' | head -n1 || true)"
if [[ -z "$IMAGE_TAG" ]]; then
    echo "deploy.sh: could not parse loaded image tag from docker load output" >&2
    exit 1
fi
echo "deploy.sh: loaded $IMAGE_TAG"

CURRENT_TAG="$(grep -oE "image:[[:space:]]*parking-manager:[^[:space:]]+" "$COMPOSE_FILE" | awk '{print $2}' | head -n1 || true)"
if [[ "$CURRENT_TAG" == "$IMAGE_TAG" ]]; then
    echo "deploy.sh: $COMPOSE_FILE already pins $IMAGE_TAG; recreating anyway"
else
    BACKUP="${COMPOSE_FILE}.bak.$(date +%Y%m%d-%H%M%S)"
    cp "$COMPOSE_FILE" "$BACKUP"
    echo "deploy.sh: backed up $COMPOSE_FILE -> $BACKUP"
    # Replace the parking-manager image line (preserves indentation).
    sed -i -E "s|^([[:space:]]*image:[[:space:]]*)parking-manager:[^[:space:]]+|\1${IMAGE_TAG}|" "$COMPOSE_FILE"
    echo "deploy.sh: rewrote image -> $IMAGE_TAG"
fi

echo "deploy.sh: compose up -d ..."
docker compose -f "$COMPOSE_FILE" up -d "$SERVICE"

echo "deploy.sh: tail of recent logs:"
docker compose -f "$COMPOSE_FILE" logs --tail=50 "$SERVICE" || true

echo "deploy.sh: done. Watch:  docker compose -f $COMPOSE_FILE logs -f $SERVICE"
