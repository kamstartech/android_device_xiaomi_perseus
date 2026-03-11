#!/sbin/sh
# Continue to Android boot
# Exec the original Android init to boot normally

LOG_FILE="/dev/kmsg"

log() {
    echo "[continue_android] $1" > $LOG_FILE
}

log "Booting Android..."

# On system-as-root devices (Android Pie+), the boot ramdisk IS the root filesystem
# The Android init binary is located at /system/bin/init (in the system partition)
# We simply exec it to continue normal Android boot

if [ -f /system/bin/init ]; then
    log "Exec'ing Android init (/system/bin/init)"
    exec /system/bin/init
else
    log "ERROR: Android init not found at /system/bin/init"
    log "Dropping to shell for debugging..."
    exec /sbin/sh
fi

# If we get here, exec failed
log "ERROR: exec of Android init failed!"
exec /sbin/sh
