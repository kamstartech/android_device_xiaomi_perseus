#!/sbin/sh
# Kali NetHunter "Cleaned" HADK Switch Script
# Optimized for Xiaomi Mi Mix 3 (perseus)

set -x
exec > /tmp/kali_switch.log 2>&1

echo "#############################################"
echo "  NetHunter: Starting Kali Host Transition   "
echo "#############################################"

# 1. Configuration
DATA_PART="/dev/block/by-name/userdata"
KALI_PATH="/data/local/nhsystem/kali-arm64"
TARGET="/kali"
BUSYBOX="/sbin/busybox"

# 2. Safety Check: Verify Decryption
if [ ! -d "$KALI_PATH" ]; then
    echo "ERROR: $KALI_PATH not found!"
    echo "Make sure you decrypted Data in the recovery menu first."
    exit 1
fi

# 3. Prepare Target
echo "Preparing Kali rootfs at $TARGET..."
mkdir -p "$TARGET"
mount -o bind "$KALI_PATH" "$TARGET"

# 4. Bind Host Filesystems (Needed for LibHybris/Hardware)
echo "Binding host filesystems..."
for dir in dev dev/pts proc sys; do
    mkdir -p "$TARGET/$dir"
    mount --bind "/$dir" "$TARGET/$dir"
done

# 5. Create Kali-side Init Wrapper
# This script runs inside Kali once switch_root finishes
cat <<WRAPPER > "$TARGET/early_init.sh"
#!/bin/bash
echo "--- Kali Host: PID 1 ---"
# Re-mount proc inside the new namespace
mount -t proc proc /proc
# Launch real Kali init
exec /sbin/init
WRAPPER
chmod +x "$TARGET/early_init.sh"

# 6. Final Handover: switch_root
# This clears the recovery ramdisk and makes Kali the real root.
echo "Pivoting to Kali Linux..."
sync
exec $BUSYBOX switch_root "$TARGET" /early_init.sh
