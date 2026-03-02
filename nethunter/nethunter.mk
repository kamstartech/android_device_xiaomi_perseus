# NetHunter Configuration for Perseus (Unified Production Version)
# Automated Update - February 27, 2026

# NetHunter Properties
PRODUCT_PROPERTY_OVERRIDES += \
    ro.nethunter.version=2026 \
    ro.nethunter.device=perseus \
    ro.nethunter.kernel=enabled \
    ro.nethunter.preinstalled=1 \
    persist.nethunter.mode=normal

# NetHunter Unified Scripts
PRODUCT_COPY_FILES += \
    device/xiaomi/perseus/nethunter/scripts/nethunter-bridge:$(TARGET_COPY_OUT_VENDOR)/bin/nethunter-bridge \
    device/xiaomi/perseus/nethunter/scripts/nethunter-service:$(TARGET_COPY_OUT_VENDOR)/bin/nethunter-service \
    device/xiaomi/perseus/nethunter/scripts/nethunter-starter:$(TARGET_COPY_OUT_VENDOR)/bin/nethunter-starter \
    device/xiaomi/perseus/nethunter/scripts/nethunter-chroot-install:$(TARGET_COPY_OUT_VENDOR)/bin/nethunter-chroot-install \
    device/xiaomi/perseus/nethunter/scripts/nethunter:$(TARGET_COPY_OUT_VENDOR)/bin/nethunter \
    device/xiaomi/perseus/nethunter/scripts/nethunter-ssh:$(TARGET_COPY_OUT_VENDOR)/bin/nethunter-ssh

# NetHunter Prebuilt Binaries
PRODUCT_PACKAGES += \
    busybox_nh \
    curl_nh \
    iw_nh \
    sqlite3_nh \
    tcpdump

# NetHunter Init Service (Persistent PTY & SU Fix)
PRODUCT_COPY_FILES += \
    device/xiaomi/perseus/nethunter/init.nethunter.rc:$(TARGET_COPY_OUT_VENDOR)/etc/init/init.nethunter.rc

# NetHunter Apps
PRODUCT_PACKAGES += \
    NetHunterTerm \
    Nethunter \
    PhoshApp \
    privapp-permissions-nethunter.xml

