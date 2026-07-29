#!/bin/bash
#
# mount-android-system — HybridOS adaptation
#
# Mounts the real Android system partition for use as the LXC container rootfs.
# Instead of searching for system.img files (standard Halium behaviour), this
# variant mounts /dev/block/by-name/system directly, because in HybridOS the
# full system image lives right where Android left it.
#
# This script conforms to the interface expected by lxc-android-config:
#   - Exit 0 on success
#   - Sets ANDROID_SYSTEM_MOUNTPOINT for subsequent hooks
#

set -e

ANDROID_SYSTEM_MOUNTPOINT="${ANDROID_SYSTEM_MOUNTPOINT:-/android/system}"
ANDROID_VENDOR_MOUNTPOINT="${ANDROID_VENDOR_MOUNTPOINT:-/android/vendor}"
ANDROID_ODM_MOUNTPOINT="${ANDROID_ODM_MOUNTPOINT:-/android/odm}"
ANDROID_ROOT_MOUNTPOINT="${ANDROID_ROOT_MOUNTPOINT:-/android}"

# ---------------------------------------------------------------------------
# Helper: resolve a partition device by name via blkid/by-name
# ---------------------------------------------------------------------------
find_partition() {
    local name="$1"
    local by_name="/dev/block/by-name/${name}"
    if [ -b "${by_name}" ]; then
        echo "${by_name}"
        return 0
    fi
    # Fallback: try /dev/block/platform/*/by-name (older kernels)
    for d in /dev/block/platform/*/by-name; do
        [ -b "${d}/${name}" ] && echo "${d}/${name}" && return 0
    done
    return 1
}

# ---------------------------------------------------------------------------
# Helper: check if a mountpoint is already mounted
# ---------------------------------------------------------------------------
is_mounted() {
    local mp="$1"
    mountpoint -q "$mp" 2>/dev/null
}

# ---------------------------------------------------------------------------
# Mount a partition read-only
# ---------------------------------------------------------------------------
mount_partition() {
    local part_name="$1"
    local target="$2"
    local part_dev

    # Already mounted?
    if is_mounted "$target"; then
        echo "mount-android-system: ${target} already mounted, skipping"
        return 0
    fi

    part_dev="$(find_partition "$part_name")"
    if [ -z "$part_dev" ]; then
        echo "mount-android-system: WARNING — partition '${part_name}' not found, skipping"
        return 0  # Non-fatal; some devices don't have separate vendor/odm
    fi

    mkdir -p "$target"
    mount -o ro,nosuid,nodev,noexec "$part_dev" "$target"
    echo "mount-android-system: mounted ${part_dev} → ${target}"
}

# ===========================================================================
# Main
# ===========================================================================

# Ensure /android base exists
mkdir -p "$ANDROID_ROOT_MOUNTPOINT"

# 1. Mount the real system partition as the LXC container rootfs
#    This is the KEY difference from standard Halium: we mount the real
#    /system partition that Android booted from, not a stripped image.
mount_partition "system" "$ANDROID_SYSTEM_MOUNTPOINT"

# 2. Mount vendor (provides HAL daemons, firmware, EGL libs)
mount_partition "vendor" "$ANDROID_VENDOR_MOUNTPOINT"

# 3. Mount odm (Device-specific HAL overlay, if present)
mount_partition "odm" "$ANDROID_ODM_MOUNTPOINT"

# 4. Verify system is mounted
if ! is_mounted "$ANDROID_SYSTEM_MOUNTPOINT"; then
    echo "mount-android-system: FATAL — system partition not mounted"
    exit 1
fi

echo "mount-android-system: Android system partition ready at ${ANDROID_SYSTEM_MOUNTPOINT}"
exit 0
