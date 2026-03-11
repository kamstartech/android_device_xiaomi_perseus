#!/sbin/sh
# Boot ramdisk wrapper init
# This is the actual PID 1 that runs in the boot ramdisk
# It sets up minimal environment and calls the boot selector

# Mount essential filesystems
mount -t proc proc /proc 2>/dev/null
mount -t sysfs sysfs /sys 2>/dev/null
mount -t devtmpfs devtmpfs /dev 2>/dev/null

# On system-as-root, check if /system is accessible
# If not, try to mount it
if [ ! -f /system/bin/sh ]; then
    mkdir -p /system
    mount -t ext4 -o ro /dev/block/bootdevice/by-name/system /system 2>/dev/null || \
    mount -t ext4 -o ro /dev/block/by-name/system /system 2>/dev/null
fi

# Make scripts executable
chmod 755 /sbin/boot_selector.sh 2>/dev/null
chmod 755 /sbin/continue_android.sh 2>/dev/null
chmod 755 /sbin/switch_to_ubuntu.sh 2>/dev/null

# Execute the boot selector
# This will replace PID 1 with either Android or Ubuntu init
exec /sbin/boot_selector.sh
