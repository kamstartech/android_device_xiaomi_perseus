# NetHunter Configuration for Perseus (Dual Boot Mode)
# System-level integration for unrestricted property access

# NetHunter Properties
PRODUCT_PROPERTY_OVERRIDES += \
    ro.nethunter.version=2026 \
    ro.nethunter.device=perseus \
    ro.nethunter.kernel=enabled \
    ro.nethunter.preinstalled=1

# NetHunter Scripts → /system/bin/
PRODUCT_COPY_FILES += \
    device/xiaomi/perseus/nethunter/scripts/nethunter-bridge:$(TARGET_COPY_OUT_SYSTEM)/bin/nethunter-bridge \
    device/xiaomi/perseus/nethunter/scripts/nethunter-service:$(TARGET_COPY_OUT_SYSTEM)/bin/nethunter-service \
    device/xiaomi/perseus/nethunter/scripts/nethunter-starter:$(TARGET_COPY_OUT_SYSTEM)/bin/nethunter-starter \
    device/xiaomi/perseus/nethunter/scripts/nethunter-initializer:$(TARGET_COPY_OUT_SYSTEM)/bin/nethunter-initializer \
    device/xiaomi/perseus/nethunter/scripts/nethunter-chroot-install:$(TARGET_COPY_OUT_SYSTEM)/bin/nethunter-chroot-install \
    device/xiaomi/perseus/nethunter/scripts/nethunter-installer:$(TARGET_COPY_OUT_SYSTEM)/bin/nethunter-installer \
    device/xiaomi/perseus/nethunter/scripts/nethunter:$(TARGET_COPY_OUT_SYSTEM)/bin/nethunter \
    device/xiaomi/perseus/nethunter/scripts/nethunter-ssh:$(TARGET_COPY_OUT_SYSTEM)/bin/nethunter-ssh \
    device/xiaomi/perseus/nethunter/scripts/distros-lib.sh:$(TARGET_COPY_OUT_SYSTEM)/bin/distros-lib.sh \
    device/xiaomi/perseus/nethunter/scripts/distros.conf:$(TARGET_COPY_OUT_SYSTEM)/etc/distros.conf \
    device/xiaomi/perseus/nethunter/scripts/unshare_nh:$(TARGET_COPY_OUT_SYSTEM)/bin/unshare_nh \
    device/xiaomi/perseus/nethunter/scripts/sailfish-fixup.sh:$(TARGET_COPY_OUT_SYSTEM)/bin/sailfish-fixup.sh

# NetHunter Prebuilt Binaries
# busybox_nh: static Linux binary from prebuilts/arm64/ — provides xzcat, nsenter, etc.
# curl, iw, sqlite3: already installed by AOSP's external/curl, external/iw,
#   external/sqlite modules — do NOT redeclare them here.
PRODUCT_PACKAGES += \
    busybox_nh \
    tcpdump

# NetHunter Init RC → /system/etc/init/ (runs as u:r:init:s0)
PRODUCT_COPY_FILES += \
    device/xiaomi/perseus/nethunter/init.nethunter.rc:$(TARGET_COPY_OUT_SYSTEM)/etc/init/init.nethunter.rc

# Exclude nethunter-touch uinput device from Android InputManager (prevents feedback loop)
PRODUCT_COPY_FILES += \
    device/xiaomi/perseus/nethunter/etc/excluded-input-devices.xml:$(TARGET_COPY_OUT_VENDOR)/etc/excluded-input-devices.xml

# NetHunter Apps (PhoshApp handles display, Nethunter app removed)
PRODUCT_PACKAGES += \
    NetHunterTerm \
    PhoshApp \
    AliceAgent \
    privapp-permissions-nethunter.xml
