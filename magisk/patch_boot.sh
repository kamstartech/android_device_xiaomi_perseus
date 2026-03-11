#!/bin/bash
# Magisk Boot Image Patcher for ROM Builds
# This script patches boot.img with Magisk during the build process

set -e

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MAGISK_APK="${SCRIPT_DIR}/Magisk.apk"
WORK_DIR="${SCRIPT_DIR}/workdir"
BOOT_IMG="$1"
OUTPUT_IMG="$2"

# Colors
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m'

log() { echo -e "${GREEN}[MAGISK]${NC} $1"; }
warn() { echo -e "${YELLOW}[MAGISK]${NC} $1"; }
error() { echo -e "${RED}[MAGISK]${NC} $1"; exit 1; }

# Check arguments
if [ -z "$BOOT_IMG" ] || [ -z "$OUTPUT_IMG" ]; then
    echo "Usage: $0 <input_boot.img> <output_boot.img>"
    exit 1
fi

if [ ! -f "$BOOT_IMG" ]; then
    error "Input boot image not found: $BOOT_IMG"
fi

# Check for Magisk APK
if [ ! -f "$MAGISK_APK" ]; then
    warn "Magisk APK not found at $MAGISK_APK"
    warn "Downloading latest Magisk..."
    
    # Get latest release URL from GitHub API
    LATEST_URL=$(curl -s https://api.github.com/repos/topjohnwu/Magisk/releases/latest | \
                 grep "browser_download_url.*Magisk-.*\.apk" | \
                 head -1 | cut -d '"' -f 4)
    
    if [ -z "$LATEST_URL" ]; then
        error "Failed to get Magisk download URL"
    fi
    
    log "Downloading from: $LATEST_URL"
    curl -L -o "$MAGISK_APK" "$LATEST_URL" || error "Failed to download Magisk"
fi

# Create work directory
rm -rf "$WORK_DIR"
mkdir -p "$WORK_DIR"
cd "$WORK_DIR"

log "Extracting Magisk APK..."
unzip -q "$MAGISK_APK" -d magisk_apk

# Detect architecture and get magiskboot
ARCH=$(uname -m)
case "$ARCH" in
    x86_64)
        MAGISKBOOT_LIB="lib/x86_64/libmagiskboot.so"
        MAGISKINIT_LIB="lib/x86_64/libmagiskinit.so"
        ;;
    aarch64)
        MAGISKBOOT_LIB="lib/arm64-v8a/libmagiskboot.so"
        MAGISKINIT_LIB="lib/arm64-v8a/libmagiskinit.so"
        ;;
    *)
        # For cross-compilation, we need the target arch (arm64 for device)
        MAGISKBOOT_LIB="lib/x86_64/libmagiskboot.so"
        MAGISKINIT_LIB="lib/arm64-v8a/libmagiskinit.so"
        ;;
esac

if [ ! -f "magisk_apk/$MAGISKBOOT_LIB" ]; then
    error "magiskboot not found in APK"
fi

cp "magisk_apk/$MAGISKBOOT_LIB" magiskboot
chmod +x magiskboot

log "Unpacking boot image..."
cp "$BOOT_IMG" boot.img
./magiskboot unpack boot.img || error "Failed to unpack boot image"

log "Patching ramdisk with Magisk..."

# Get magisk binaries for target arch (arm64)
cp "magisk_apk/lib/arm64-v8a/libmagiskinit.so" magiskinit
cp "magisk_apk/lib/arm64-v8a/libmagisk64.so" magisk64
cp "magisk_apk/lib/arm64-v8a/libmagisk32.so" magisk32 2>/dev/null || true

# Create .backup directory structure
./magiskboot cpio ramdisk.cpio \
    "mkdir 0700 .backup" \
    "mv init .backup/init" \
    "add 0750 init magiskinit"

# Create config file
cat > config << 'EOF'
KEEPVERITY=false
KEEPFORCEENCRYPT=false
PATCHVBMETAFLAG=false
RECOVERYMODE=false
EOF

# Add Magisk files to ramdisk
./magiskboot cpio ramdisk.cpio \
    "add 0644 .backup/.magisk config"

log "Repacking boot image..."
./magiskboot repack boot.img new-boot.img || error "Failed to repack boot image"

# Copy to output
cp new-boot.img "$OUTPUT_IMG"

# Cleanup
cd "$SCRIPT_DIR"
rm -rf "$WORK_DIR"

log "Successfully patched boot image: $OUTPUT_IMG"
log "SHA256: $(sha256sum "$OUTPUT_IMG" | cut -d' ' -f1)"
