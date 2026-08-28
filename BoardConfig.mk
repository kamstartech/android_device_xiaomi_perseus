#
# Copyright (C) 2019-2025 The LineageOS Project
#
# SPDX-License-Identifier: Apache-2.0
#

# Inherit from sdm845-common
include device/xiaomi/sdm845-common/BoardConfigCommon.mk

BUILD_BROKEN_DUP_RULES := true
BUILD_BROKEN_ELF_PREBUILT_PRODUCT_COPY_FILES := true

DEVICE_PATH := device/xiaomi/perseus

# Kaos boot animation (canonical 1080x2400 asset; other devices can point to the same file)
TARGET_BOOTANIMATION := art/kaos-boot-logo/bootanimation.zip

# Assert
TARGET_OTA_ASSERT_DEVICE := perseus

BOARD_KERNEL_CMDLINE += androidboot.loglevel=7 init=/system/bin/trampoline audit=0 printk.devkmsg=on

# Display
TARGET_SCREEN_DENSITY := 440

# Kernel
BOARD_KERNEL_SEPARATED_DTBO := true
TARGET_KERNEL_CONFIG += vendor/xiaomi/perseus.config

# Use prebuilt kernel to avoid toolchain PATH restrictions
TARGET_NO_KERNEL := false
# TARGET_PREBUILT_KERNEL := $(DEVICE_PATH)/prebuilt/Image.gz-dtb
# BOARD_PREBUILT_DTBOIMAGE := $(DEVICE_PATH)/prebuilt/dtbo.img

# Skip kernel module installation to avoid depmod errors
BOARD_SKIP_VENDOR_KERNEL_MODULES := true

# Partitions
BOARD_DTBOIMG_PARTITION_SIZE := 8388608
BOARD_RECOVERYIMAGE_PARTITION_SIZE := 67108864

BOARD_SUPER_PARTITION_SIZE := 5704253440
BOARD_SUPER_PARTITION_SYSTEM_DEVICE_SIZE := 3758096384

BOARD_QTI_DYNAMIC_PARTITIONS_SIZE := 5700059136 # (BOARD_SUPER_PARTITION_SIZE - 4194304) 4MiB overhead

# SEPolicy — unconditional: hybris-hal needs vendor policy dirs for HAL builds.
BOARD_VENDOR_SEPOLICY_DIRS += $(DEVICE_PATH)/sepolicy/vendor
BOARD_VENDOR_SEPOLICY_DIRS += kaos/sepolicy/vendor
PRODUCT_PRIVATE_SEPOLICY_DIRS += $(DEVICE_PATH)/sepolicy/private

# HIDL manifest — unconditional: needed by hybris-hal for HAL interface resolution.
DEVICE_MANIFEST_FILE += $(DEVICE_PATH)/manifest.xml

# -----------------------------------------------------------------
# Android ROM-only: recovery, TWRP, MultiROM, vendor blobs, CTS/VTS.
# Skipped for hybris-hal / HADK builds (HYBRIS_HAL_BUILD=1) and for
# Droidian builds (DROIDIAN_BUILD=1).
# -----------------------------------------------------------------
ifneq ($(filter 1,$(HYBRIS_HAL_BUILD) $(DROIDIAN_BUILD)),1)

# Properties (system/vendor prop files reference Android-side services)
TARGET_SYSTEM_PROP += $(DEVICE_PATH)/system.prop
TARGET_VENDOR_PROP += $(DEVICE_PATH)/vendor.prop

# Recovery image configuration
BOARD_INCLUDE_RECOVERY_DTBO := true
TARGET_RECOVERY_FSTAB := $(DEVICE_PATH)/recovery.fstab
TARGET_RECOVERY_UI_LIB := librecovery_ui_perseus

# Boot ramdisk OS selector extra mount points
BOARD_ROOT_EXTRA_FOLDERS += mnt/ubuntu sbin

# Disable compatibility test suites (not needed for recovery builds)
PRODUCT_BUILD_CTS := false
PRODUCT_BUILD_VTS := false
DISABLE_ARTIFACT_PATH_REQUIREMENTS := true

# WITH_ADB_INSECURE is set in lineage_perseus.mk (before common_full_phone.mk inherit)
# so vendor/lineage/config/common.mk sees it and adds ro.adb.secure=0.
# BoardConfig.mk is processed after product makefiles, so it cannot affect that check.
ADDITIONAL_DEFAULT_PROPERTIES += ro.debuggable=0

# Inherit from the proprietary version (not present in HADK tree)
include vendor/xiaomi/perseus/BoardConfigVendor.mk
PRODUCT_BUILD_MICRODROID := false

endif # HYBRIS_HAL_BUILD / DROIDIAN_BUILD
