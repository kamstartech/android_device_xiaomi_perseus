#!/bin/bash
#
# mount-android-partitions — HybridOS adaptation
#
# Mounts additional Android partitions (cache, persist, etc.) inside the LXC
# container according to the device fstab. The system/vendor/odm partitions
# are mounted by mount-android-system.service.
#
set -e

ANDROID_ROOT_MOUNTPOINT="${ANDROID_ROOT_MOUNTPOINT:-/android}"

# Fstab to parse — try vendor first, fall back to system
FSTAB="${ANDROID_ROOT_MOUNTPOINT}/vendor/etc/fstab.sdm845"
[ -r "$FSTAB" ] || FSTAB="${ANDROID_ROOT_MOUNTPOINT}/system/vendor/etc/fstab.sdm845"
[ -r "$FSTAB" ] || FSTAB="${ANDROID_ROOT_MOUNTPOINT}/system/etc/fstab.sdm845"
[ -r "$FSTAB" ] || { echo "mount-android-partitions: no fstab found, skipping"; exit 0; }

echo "mount-android-partitions: using fstab: ${FSTAB}"

# Parse fstab for non-system partitions we should mount inside the LXC
# Format: <src> <mount_point> <type> <flags> <options>
# We skip: system, vendor, odm, /data, swap, and invalid lines
while read -r line; do
    # Skip comments, empty lines, and lines without 5 fields
    case "$line" in
        \#*|"") continue ;;
    esac

    set -- $line
    [ $# -lt 5 ] && continue

    src="$1"
    mp="$2"
    fstype="$3"
    opts="$4"

    # Only mount these partitions inside the LXC
    # (/system, /vendor, /odm handled by mount-android-system)
    case "$(basename "$mp")" in
        system|vendor|odm|data|userdata|cache|metadata|swap)
            continue ;;
        *)
            # Mount whatever remains (persist, misc, bt_firmware, etc.)
            target="${ANDROID_ROOT_MOUNTPOINT}${mp}"
            mkdir -p "$target"
            mount -o "$opts,ro" -t "$fstype" "$src" "$target" 2>/dev/null \
                || echo "mount-android-partitions: WARNING — could not mount ${mp} (non-fatal)"
            ;;
    esac
done < "$FSTAB"

echo "mount-android-partitions: done"
exit 0
