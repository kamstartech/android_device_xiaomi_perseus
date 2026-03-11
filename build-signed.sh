#!/bin/bash
# Build and sign LineageOS for Perseus (Mi Mix 3)
# Usage: source build/envsetup.sh && ./device/xiaomi/perseus/build-signed.sh

set -e

DEVICE="perseus"
KEYS_DIR="vendor/lineage-priv/keys"
OUT_DIR="out/dist"
SIGNED_DIR="out/signed"

# Colors
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m'

log() { echo -e "${GREEN}[BUILD]${NC} $1"; }
warn() { echo -e "${YELLOW}[WARN]${NC} $1"; }
die() { echo -e "${RED}[ERROR]${NC} $1"; exit 1; }

# Verify we're in the Android source root
[ -f build/envsetup.sh ] || die "Run this from the Android source root"
[ -d "$KEYS_DIR" ] || die "Signing keys not found at $KEYS_DIR"
[ -f "$KEYS_DIR/releasekey.pk8" ] || die "releasekey.pk8 not found in $KEYS_DIR"

# Source envsetup if not already sourced
if ! type breakfast &>/dev/null; then
    log "Sourcing build/envsetup.sh..."
    source build/envsetup.sh
fi

mkdir -p "$SIGNED_DIR"

# Step 1: Setup build environment
log "Setting up build for $DEVICE..."
breakfast "$DEVICE" || die "breakfast failed"

# Step 2: Build target-files package
log "Building target-files package (this will take a while)..."
mka target-files-package dist || die "Build failed"

# Find the target files zip
TARGET_FILES=$(ls -t "$OUT_DIR"/*-target_files-*.zip 2>/dev/null | head -1)
[ -n "$TARGET_FILES" ] && [ -f "$TARGET_FILES" ] || die "No target-files zip found in $OUT_DIR"
log "Built: $TARGET_FILES"

# Step 3: Sign target files
log "Signing target files..."
./build/tools/releasetools/sign_target_files_apks \
    -o -d "$KEYS_DIR" \
    "$TARGET_FILES" \
    "$SIGNED_DIR/signed-target_files.zip" || die "Signing failed"

# Step 4: Generate signed OTA zip
log "Generating signed OTA zip..."
./build/tools/releasetools/ota_from_target_files \
    -k "$KEYS_DIR/releasekey" \
    --block --backup=true \
    "$SIGNED_DIR/signed-target_files.zip" \
    "$SIGNED_DIR/signed-ota_update.zip" || die "OTA generation failed"

# Done
OTA_SIZE=$(du -h "$SIGNED_DIR/signed-ota_update.zip" | cut -f1)
log "========================================="
log "Signed ROM ready! ($OTA_SIZE)"
log "Flash: $SIGNED_DIR/signed-ota_update.zip"
log "========================================="
