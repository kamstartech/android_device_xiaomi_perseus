#
# Copyright (C) 2019-2025 The LineageOS Project
#
# SPDX-License-Identifier: Apache-2.0
#

$(call inherit-product, $(SRC_TARGET_DIR)/product/non_ab_device.mk)

$(call inherit-product, $(SRC_TARGET_DIR)/product/product_launched_with_p.mk)

# Get non-open-source specific aspects
$(call inherit-product, vendor/xiaomi/perseus/perseus-vendor.mk)

# Boot animation
TARGET_SCREEN_HEIGHT := 2340
TARGET_SCREEN_WIDTH := 1080

# Screen density
PRODUCT_AAPT_CONFIG := normal
PRODUCT_AAPT_PREF_CONFIG := xxhdpi

# Inherit from sdm845-common (sets LOCAL_PATH)
$(call inherit-product, device/xiaomi/sdm845-common/sdm845.mk)

# Overlays
DEVICE_PACKAGE_OVERLAYS += \
    $(LOCAL_PATH)/overlay \
    $(LOCAL_PATH)/overlay-lineage

PRODUCT_ENFORCE_RRO_EXCLUDED_OVERLAYS += \
    $(LOCAL_PATH)/overlay-lineage/lineage-sdk

# Permissions
PRODUCT_COPY_FILES += \
    device/xiaomi/perseus/recovery/root/sbin/busybox:$(TARGET_COPY_OUT_RECOVERY)/root/sbin/busybox \
    frameworks/native/data/etc/android.hardware.nfc.xml:$(TARGET_COPY_OUT_VENDOR)/etc/permissions/android.hardware.nfc.xml \
    frameworks/native/data/etc/android.hardware.nfc.hce.xml:$(TARGET_COPY_OUT_VENDOR)/etc/permissions/android.hardware.nfc.hce.xml \
    frameworks/native/data/etc/android.hardware.nfc.hcef.xml:$(TARGET_COPY_OUT_VENDOR)/etc/permissions/android.hardware.nfc.hcef.xml \
    frameworks/native/data/etc/android.hardware.sensor.barometer.xml:$(TARGET_COPY_OUT_VENDOR)/etc/permissions/android.hardware.sensor.barometer.xml \
    frameworks/native/data/etc/android.hardware.sensor.hifi_sensors.xml:$(TARGET_COPY_OUT_VENDOR)/etc/permissions/android.hardware.sensor.hifi_sensors.xml \
    frameworks/native/data/etc/com.android.nfc_extras.xml:$(TARGET_COPY_OUT_VENDOR)/etc/permissions/com.android.nfc_extras.xml \
    frameworks/native/data/etc/com.nxp.mifare.xml:$(TARGET_COPY_OUT_VENDOR)/etc/permissions/com.nxp.mifare.xml

# Crypto for Recovery (Offline Decryption)
PRODUCT_COPY_FILES += \
    vendor/xiaomi/sdm845-common/proprietary/vendor/bin/qseecomd:$(TARGET_COPY_OUT_RECOVERY)/root/vendor/bin/qseecomd \
    vendor/xiaomi/sdm845-common/proprietary/vendor/bin/hw/android.hardware.gatekeeper@1.0-service-qti:$(TARGET_COPY_OUT_RECOVERY)/root/vendor/bin/hw/android.hardware.gatekeeper@1.0-service-qti \
    vendor/xiaomi/perseus/proprietary/vendor/bin/hw/android.hardware.keymaster@4.0-service-qti:$(TARGET_COPY_OUT_RECOVERY)/root/vendor/bin/hw/android.hardware.keymaster@4.0-service-qti \
    vendor/xiaomi/sdm845-common/proprietary/vendor/lib64/libQSEEComAPI.so:$(TARGET_COPY_OUT_RECOVERY)/root/vendor/lib64/libQSEEComAPI.so \
    vendor/xiaomi/sdm845-common/proprietary/vendor/lib64/libdiag.so:$(TARGET_COPY_OUT_RECOVERY)/root/vendor/lib64/libdiag.so \
    vendor/xiaomi/sdm845-common/proprietary/vendor/lib64/libdrmfs.so:$(TARGET_COPY_OUT_RECOVERY)/root/vendor/lib64/libdrmfs.so \
    vendor/xiaomi/sdm845-common/proprietary/vendor/lib64/libdrmtime.so:$(TARGET_COPY_OUT_RECOVERY)/root/vendor/lib64/libdrmtime.so \
    vendor/xiaomi/sdm845-common/proprietary/vendor/lib64/libqisl.so:$(TARGET_COPY_OUT_RECOVERY)/root/vendor/lib64/libqisl.so \
    vendor/xiaomi/sdm845-common/proprietary/vendor/lib64/librpmb.so:$(TARGET_COPY_OUT_RECOVERY)/root/vendor/lib64/librpmb.so \
    vendor/xiaomi/sdm845-common/proprietary/vendor/lib64/libspcom.so:$(TARGET_COPY_OUT_RECOVERY)/root/vendor/lib64/libspcom.so \
    vendor/xiaomi/sdm845-common/proprietary/vendor/lib64/libspl.so:$(TARGET_COPY_OUT_RECOVERY)/root/vendor/lib64/libspl.so \
    vendor/xiaomi/sdm845-common/proprietary/vendor/lib64/libssd.so:$(TARGET_COPY_OUT_RECOVERY)/root/vendor/lib64/libssd.so \
    vendor/xiaomi/sdm845-common/proprietary/vendor/lib64/libStDrvInt.so:$(TARGET_COPY_OUT_RECOVERY)/root/vendor/lib64/libStDrvInt.so \
    vendor/xiaomi/sdm845-common/proprietary/vendor/lib64/libtime_genoff.so:$(TARGET_COPY_OUT_RECOVERY)/root/vendor/lib64/libtime_genoff.so \
    vendor/xiaomi/sdm845-common/proprietary/vendor/lib64/hw/android.hardware.gatekeeper@1.0-impl-qti.so:$(TARGET_COPY_OUT_RECOVERY)/root/vendor/lib64/hw/android.hardware.gatekeeper@1.0-impl-qti.so \
    vendor/xiaomi/perseus/proprietary/vendor/lib64/libqtikeymaster4.so:$(TARGET_COPY_OUT_RECOVERY)/root/vendor/lib64/libqtikeymaster4.so \
    vendor/xiaomi/sdm845-common/proprietary/vendor/lib64/libkeymasterdeviceutils.so:$(TARGET_COPY_OUT_RECOVERY)/root/vendor/lib64/libkeymasterdeviceutils.so \
    vendor/xiaomi/sdm845-common/proprietary/vendor/lib64/libkeymasterutils.so:$(TARGET_COPY_OUT_RECOVERY)/root/vendor/lib64/libkeymasterutils.so

# /sbin/ copies — init.recovery.qcom.rc expects all crypto service binaries here.
# Vendor prebuilts: same ELF as /vendor/bin/ above, just at the /sbin/ path the RC references.
PRODUCT_COPY_FILES += \
    vendor/xiaomi/sdm845-common/proprietary/vendor/bin/qseecomd:$(TARGET_COPY_OUT_RECOVERY)/root/sbin/qseecomd \
    vendor/xiaomi/sdm845-common/proprietary/vendor/bin/hw/android.hardware.gatekeeper@1.0-service-qti:$(TARGET_COPY_OUT_RECOVERY)/root/sbin/android.hardware.gatekeeper@1.0-service-qti \
    vendor/xiaomi/perseus/proprietary/vendor/bin/hw/android.hardware.keymaster@4.0-service-qti:$(TARGET_COPY_OUT_RECOVERY)/root/sbin/android.hardware.keymaster@4.0-service-qti

# System crypto binaries for recovery.
# $(TARGET_OUT_EXECUTABLES) is a Make variable that soong_filesystem_creator cannot
# resolve at Soong analysis time (Android 15+), so PRODUCT_COPY_FILES with output-dir
# sources is rejected. Use PRODUCT_PACKAGES instead — Soong resolves module names
# and, for modules with recovery_available:true, includes them in the recovery image.
PRODUCT_PACKAGES += \
    hwservicemanager \
    servicemanager \
    vold \
    vdc \
    keystore2 \
    libdm \
    libext4_utils \
    libf2fs_sparseblock \
    libhidlbase \
    libhwbinder \
    libkeyutils \
    libvndksupport \
    libutils

# NetHunter integration
$(call inherit-product, device/xiaomi/perseus/nethunter/nethunter.mk)

# Disable built-in su (uses nh_bridge instead for rootless operation)
WITH_SU := false

# Exclude Gallery2 (Java compilation errors with newer build tools)
PRODUCT_PACKAGES += \
    -Gallery2

# Recovery (NetHunter-enabled)
PRODUCT_PACKAGES += \
    librecovery_ui_perseus \
    libfscrypt

PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/multirom/mrom.fstab:$(TARGET_COPY_OUT_RECOVERY)/root/mrom.fstab \
    $(LOCAL_PATH)/multirom/mr_init_devices.c:$(TARGET_COPY_OUT_RECOVERY)/root/mr_init_devices.c \
    $(LOCAL_PATH)/multirom/mr_hooks.c:$(TARGET_COPY_OUT_RECOVERY)/root/mr_hooks.c

# Audio
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/audio/audio_platform_info.xml:$(TARGET_COPY_OUT_VENDOR)/etc/audio_platform_info.xml \
    $(LOCAL_PATH)/audio/audio_policy_volumes.xml:$(TARGET_COPY_OUT_VENDOR)/etc/audio_policy_volumes.xml \
    $(LOCAL_PATH)/audio/default_volume_tables.xml:$(TARGET_COPY_OUT_VENDOR)/etc/default_volume_tables.xml \
    $(LOCAL_PATH)/audio/mixer_paths_overlay_dynamic.xml:$(TARGET_COPY_OUT_VENDOR)/etc/mixer_paths_overlay_dynamic.xml \
    $(LOCAL_PATH)/audio/mixer_paths_overlay_static.xml:$(TARGET_COPY_OUT_VENDOR)/etc/mixer_paths_overlay_static.xml \
    $(LOCAL_PATH)/audio/sound_trigger_mixer_paths_wcd9340.xml:$(TARGET_COPY_OUT_VENDOR)/etc/sound_trigger_mixer_paths_wcd9340.xml \
    $(LOCAL_PATH)/audio/sound_trigger_platform_info.xml:$(TARGET_COPY_OUT_VENDOR)/etc/sound_trigger_platform_info.xml

# Camera
$(call soong_config_set,camera,override_format_from_reserved,true)

# Recovery UI - use perseus custom library
$(call soong_config_set,recovery,target_recovery_ui_lib,librecovery_ui_perseus)

# Device fstab
PRODUCT_PACKAGES += \
    fstab.qcom \
    fstab.qcom.ramdisk

# Device init scripts
PRODUCT_PACKAGES += \
    init.target.rc \
    init.hybridos.rc

# GPS
PRODUCT_PACKAGES += \
    gps.conf_symlink

# Input
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/idc/uinput-fpc.idc:system/usr/idc/uinput-fpc.idc \
    $(LOCAL_PATH)/idc/uinput-goodix.idc:system/usr/idc/uinput-goodix.idc

PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/keylayout/gpio-keys.kl:system/usr/keylayout/gpio-keys.kl \
    $(LOCAL_PATH)/keylayout/uinput-fpc.kl:system/usr/keylayout/uinput-fpc.kl \
    $(LOCAL_PATH)/keylayout/uinput-goodix.kl:system/usr/keylayout/uinput-goodix.kl

# LiveDisplay
PRODUCT_PACKAGES += \
    vendor.lineage.livedisplay-service.xiaomi_sdm845

# NFC
PRODUCT_PACKAGES += \
    android.hardware.nfc-service.nxp \
    com.android.nfc_extras \
    Tag

PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/nfc/libnfc-nci.conf:$(TARGET_COPY_OUT_PRODUCT)/etc/libnfc-nci.conf \
    $(LOCAL_PATH)/nfc/libnfc-nxp.conf:$(TARGET_COPY_OUT_VENDOR)/etc/libnfc-nxp.conf

# Slider settings
PRODUCT_PACKAGES += \
    DeviceSettings

# MultiROM system binaries (system partition counterparts to recovery variants)
PRODUCT_PACKAGES += \
    multirom_system \
    trampoline_system \
    multirom_etc_symlink \
    toybox_etc_symlink

# Soong namespaces
PRODUCT_SOONG_NAMESPACES += \
    $(LOCAL_PATH) \
    system/extras/multirom/trampoline

# WiFi
PRODUCT_PACKAGES += \
    TargetWifiOverlay

# Disable virtualization modules that fail to build
PRODUCT_PACKAGES_EXCLUDE += \
    microdroid_kernel_signed \
    microdroid_kernel_16k_signed \
    LineageSetupWizard
PRODUCT_PACKAGES := $(filter-out Gallery2,$(PRODUCT_PACKAGES))

# GApps Integration - MindTheGapps 15.0.0 arm64
$(call inherit-product-if-exists, vendor/gapps/arm64/arm64-vendor.mk)

# Disable uses-library check for prebuilt GApps
PRODUCT_BROKEN_VERIFY_USES_LIBRARIES := true
