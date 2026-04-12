#!/system/bin/sh
# sailfish-fixup.sh — Fix SailfishOS rootfs mount units for the current device
# The SailfishOS rootfs ships with OnePlus 6 (enchilada) partition paths.
# This script detects the current device and rewrites the systemd mount units
# to use the correct block device paths.
#
# Usage: sailfish-fixup.sh <rootfs_path>
# Example: sailfish-fixup.sh /data/.stowaway/sailfish
#
# Runs automatically on first namespace start (creates .fixup_done marker).

ROOTFS="${1:-/data/.stowaway/sailfish}"
UNITS="$ROOTFS/usr/lib/systemd/system"
MARKER="$ROOTFS/.fixup_done"
LOG_TAG="sailfish-fixup"

log() { echo "[$LOG_TAG] $*"; }

if [ -f "$MARKER" ]; then
    log "Already applied (marker exists). Use --force to re-run."
    [ "$2" != "--force" ] && exit 0
fi

if [ ! -d "$UNITS" ]; then
    log "ERROR: Mount units directory not found at $UNITS"
    exit 1
fi

# Detect device from Android properties or by-name symlinks
DEVICE=$(getprop ro.product.device 2>/dev/null)
log "Device: ${DEVICE:-unknown}"

# Build partition map from /dev/block/platform/*/by-name/ symlinks
BY_NAME=""
for d in /dev/block/platform/*/by-name /dev/block/platform/*/*/by-name; do
    [ -d "$d" ] && BY_NAME="$d" && break
done

if [ -z "$BY_NAME" ]; then
    log "ERROR: Cannot find by-name partition directory"
    exit 1
fi

log "Partition directory: $BY_NAME"

# Map partition names to block devices (strip /dev/block/ prefix for devtmpfs)
resolve() {
    local name="$1"
    local link=$(readlink "$BY_NAME/$name" 2>/dev/null)
    if [ -z "$link" ]; then
        echo ""
        return
    fi
    # Keep full /dev/block/sdXN path — kernel devtmpfs creates nodes under /dev/block/
    # (Android ueventd also creates /dev/sdXN but that's not available after switch_root)
    echo "$link" | sed 's|^\.\./\.\./||; s|^|/dev/block/|' | sed 's|/dev/block//dev/block/|/dev/block/|'
}

SYSTEM_DEV=$(resolve system)
VENDOR_DEV=$(resolve vendor)
MODEM_DEV=$(resolve modem)
DSP_DEV=$(resolve dsp)
BLUETOOTH_DEV=$(resolve bluetooth)
PERSIST_DEV=$(resolve persist)

log "Resolved partitions:"
log "  system=$SYSTEM_DEV vendor=$VENDOR_DEV"
log "  modem/firmware=$MODEM_DEV dsp=$DSP_DEV"
log "  bluetooth=$BLUETOOTH_DEV persist=$PERSIST_DEV"

fix_unit() {
    local unit="$1"
    local new_what="$2"
    local file="$UNITS/$unit"

    if [ ! -f "$file" ]; then
        log "  SKIP $unit (not found)"
        return
    fi

    if [ -z "$new_what" ]; then
        log "  SKIP $unit (no device resolved)"
        return
    fi

    # Replace the What= line
    local old_what=$(grep '^What=' "$file" | head -1)
    if [ -n "$old_what" ]; then
        sed -i "s|^What=.*|What=$new_what|" "$file"
        log "  FIXED $unit: $old_what → What=$new_what"
    fi
}

log "Fixing mount units..."
fix_unit "system_root.mount" "$SYSTEM_DEV"
fix_unit "vendor.mount" "$VENDOR_DEV"
fix_unit "vendor-firmware_mnt.mount" "$MODEM_DEV"
fix_unit "vendor-dsp.mount" "$DSP_DEV"
fix_unit "vendor-bt_firmware.mount" "$BLUETOOTH_DEV"
fix_unit "mnt-vendor-persist.mount" "$PERSIST_DEV"

# Create mount point directories if missing
for mp in system_root system vendor vendor/firmware_mnt vendor/dsp \
          vendor/bt_firmware mnt/vendor/persist config; do
    mkdir -p "$ROOTFS/$mp" 2>/dev/null
done

# Write marker with device info
echo "device=$DEVICE date=$(date '+%Y-%m-%d %H:%M:%S')" > "$MARKER"
log "Done. Marker written to $MARKER"
