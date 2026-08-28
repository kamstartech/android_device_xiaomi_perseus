#
# Copyright (C) 2019-2025 The LineageOS Project
#
# SPDX-License-Identifier: Apache-2.0
#
# SailfishOS HADK lunch target for Xiaomi Mi MIX 3 (perseus).
#
# Usage (from the HADK Android source tree):
#   source build/envsetup.sh
#   lunch hadk_perseus-bp1a-userdebug
#   make hybris-hal              # HAL adaptation components for SailfishOS
#   make droidmedia              # optional: codec bridge for SailfishOS media
#
# Setting HYBRIS_HAL_BUILD=1 before inheriting device.mk causes all
# Android-ROM-only blocks (distro boot subsystem, TWRP, LineageOS vendor includes,
# recovery crypto blobs, MultiROM, GApps, etc.) to be skipped.
#

# Signal to device.mk and BoardConfig.mk that this is a hybris/HADK build.
# Must be set before inheriting device.mk — guards are evaluated at parse time.
HYBRIS_HAL_BUILD := 1

# Architecture consumed by hybris-boot and droidmedia build scripts.
PORT_ARCH := arm64

$(call inherit-product, device/xiaomi/perseus/device.mk)

PRODUCT_NAME := hadk_perseus
PRODUCT_DEVICE := perseus
PRODUCT_BRAND := Xiaomi
PRODUCT_MODEL := Mi MIX 3
PRODUCT_MANUFACTURER := Xiaomi

# Allow missing vendor blobs — HADK builds from a partial source tree.
ALLOW_MISSING_DEPENDENCIES := true

PRODUCT_GMS_CLIENTID_BASE := android-xiaomi

# Note: apexd-hybris.rc, servicemanager-hybris.rc, init.extraenv.arm64-v8a.rc
# are now included unconditionally via device.mk (safe for both ROM and HADK builds).
