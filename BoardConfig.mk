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

# Assert
TARGET_OTA_ASSERT_DEVICE := perseus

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

# Properties
TARGET_SYSTEM_PROP += $(DEVICE_PATH)/system.prop
TARGET_VENDOR_PROP += $(DEVICE_PATH)/vendor.prop

# Recovery
BOARD_INCLUDE_RECOVERY_DTBO := true
TARGET_RECOVERY_FSTAB := $(DEVICE_PATH)/init/fstab.qcom
TARGET_RECOVERY_UI_LIB := librecovery_ui_perseus

# Boot ramdisk OS selector
BOARD_ROOT_EXTRA_FOLDERS += mnt/ubuntu sbin

# TWRP Configuration
TW_THEME := portrait_hdpi
TW_CUSTOM_CPU_TEMP_PATH := "/sys/devices/virtual/thermal/thermal_zone0/temp"
TW_BRIGHTNESS_PATH := "/sys/class/backlight/panel0-backlight/brightness"
TW_MAX_BRIGHTNESS := 255
TW_DEFAULT_BRIGHTNESS := 80
TW_SCREEN_BLANK_ON_BOOT := true
TW_INPUT_BLACKLIST := "hbtp_vm"
TW_USE_TOOLBOX := true
TW_INCLUDE_REPACKTOOLS := true
TW_INCLUDE_RESETPROP := true
TW_INCLUDE_LIBRESETPROP := true
TW_EXCLUDE_SUPERSU := true
TW_EXCLUDE_TWRPAPP := true
TW_INCLUDE_NTFS_3G := true
TW_INCLUDE_CRYPTO := true
TW_INCLUDE_CRYPTO_FBE := true
TW_INCLUDE_FBE_METADATA_DECRYPT := true
TW_USE_NEW_MINADBD := true
TW_INCLUDE_JPEG := true
TWRP_INCLUDE_LOGCAT := true
TW_INCLUDE_FB2PNG := true
TW_CUSTOM_KEYBOARD := true
TW_CUSTOM_THEME := true
#TW_INCLUDE_MULTIROM := true  # Disabled - MultiROM files missing
RECOVERY_SDCARD_ON_DATA := true
BOARD_HAS_NO_REAL_SDCARD := true
TW_BATTERY_SYSFS_WAIT_SECONDS := 5
TW_CRYPTO_USE_SYSTEM_VOLD := true
TW_CRYPTO_SYSTEM_VOLD_MOUNT := "/vendor"
TW_CRYPTO_SYSTEM_VOLD_SERVICES := "qseecomd"

# MultiROM Configuration (temporarily disabled - files missing)
#MR_INPUT_TYPE := type_b
#MR_INIT_DEVICES := device/xiaomi/perseus/multirom/mr_init_devices.c
#MR_DPI := hdpi
#MR_DPI_MUL := 1.5
#MR_FSTAB := device/xiaomi/perseus/multirom/mrom.fstab
#MR_KEXEC_MEM_MIN := 0x85000000
#MR_KEXEC_DTB := true
#MR_USE_MROM_FSTAB := true
#MR_DEVICE_HOOKS := device/xiaomi/perseus/multirom/mr_hooks.c
#MR_DEVICE_VARIANTS := perseus
#MR_PIXEL_FORMAT := "RGBX_8888"

# SEPolicy
BOARD_VENDOR_SEPOLICY_DIRS += $(DEVICE_PATH)/sepolicy/vendor
PRODUCT_PRIVATE_SEPOLICY_DIRS += $(DEVICE_PATH)/sepolicy/private

# HIDL
DEVICE_MANIFEST_FILE += $(DEVICE_PATH)/manifest.xml

# Disable compatibility test suites (not needed for recovery builds)
PRODUCT_BUILD_CTS := false
PRODUCT_BUILD_VTS := false
DISABLE_ARTIFACT_PATH_REQUIREMENTS := true

# Inherit from the proprietary version
include vendor/xiaomi/perseus/BoardConfigVendor.mk
PRODUCT_BUILD_MICRODROID := false
