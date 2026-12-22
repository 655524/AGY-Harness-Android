#!/bin/bash
set -euo pipefail

export DEBIAN_FRONTEND=noninteractive
export HOME="/root"
export PATH="/root/.local/bin:/opt/node/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
export AGY_CLI_DISABLE_AUTO_UPDATE=true

echo "[GMH-Bootstrap] Starting Ubuntu 24.04 container bootstrap (Antigravity CLI / Gemini 4)..."

mkdir -p /root/.local/bin /root/.gemini/antigravity-cli /run /tmp /workspace /usr/local/bin
chmod 1777 /tmp

if [ ! -f /etc/hosts ]; then
    printf "127.0.0.1 localhost\n::1 localhost\n" > /etc/hosts
fi

# Ensure APT can work inside proot without sandbox user switching issues
mkdir -p /etc/apt/apt.conf.d
cat > /etc/apt/apt.conf.d/99gmh-proot << 'EOF'
APT::Sandbox::User "root";
Acquire::Retries "3";
Acquire::http::Timeout "30";
Acquire::https::Timeout "30";
EOF

echo "[GMH-Bootstrap] Installing CA certificates, curl, git, python3..."
apt-get update -y
apt-get install -y --no-install-recommends ca-certificates curl git python3
update-ca-certificates || true
apt-get clean
rm -rf /var/lib/apt/lists/*

echo "[GMH-Bootstrap] Verifying Node.js runtime (for Local Bridge)..."
node -v

# Configure $BROWSER shim for native OAuth URL capture
chmod 755 /opt/gmh-bridge/bin/gmh-open-url
ln -sf /opt/gmh-bridge/bin/gmh-open-url /usr/local/bin/gmh-open-url
ln -sf /opt/gmh-bridge/bin/gmh-open-url /usr/local/bin/xdg-open

echo "[GMH-Bootstrap] Installing official Antigravity CLI (agy arm64)..."
rm -f /root/.local/bin/agy /usr/local/bin/agy
curl -fsSL https://antigravity.google/cli/install.sh | bash

if [ -x /root/.local/bin/agy ]; then
    ln -sf /root/.local/bin/agy /usr/local/bin/agy
fi

AGY_BIN="$(command -v agy || true)"
if [ -z "${AGY_BIN}" ]; then
    echo "[GMH-Bootstrap] ERROR: agy binary not found after official install!" >&2
    exit 1
fi

echo "[GMH-Bootstrap] Installed Antigravity CLI at: ${AGY_BIN}"
"${AGY_BIN}" --version || true
"${AGY_BIN}" acp --help >/dev/null 2>&1 && echo "[GMH-Bootstrap] Verified: agy acp supported." || true

printf "antigravity-cli %s\n" "$(date -u +"%Y-%m-%dT%H:%M:%SZ")" > /opt/gmh-bridge/.bootstrap_ok
echo "[GMH-Bootstrap] Bootstrap completed successfully."
