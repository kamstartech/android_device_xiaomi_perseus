#
# Copyright (C) 2019-2025 The LineageOS Project
#
# SPDX-License-Identifier: Apache-2.0
#
# Droidian lunch target for Xiaomi Mi MIX 3 (perseus).
#
# Usage (from the AOSP source tree):
#   source build/envsetup.sh
#   lunch droidian_perseus-bp1a-userdebug
#
# The Kaos ROM builds a unified boot/system image shared by Android,
# SailfishOS, Droidian, and other distros, so this target does not build
# its own boot image. It exists for parity with hadk_perseus and can be
# used to verify that the Droidian-guarded Android tree parses cleanly.
#

# Signal to device.mk and BoardConfig.mk that this is a Droidian build.
# Must be set before inheriting device.mk — guards are evaluated at parse time.
DROIDIAN_BUILD := 1

# Reuse the hybris-hal guard to skip Android-ROM-only blocks.
HYBRIS_HAL_BUILD := 1

$(call inherit-product, device/xiaomi/perseus/device.mk)

PRODUCT_NAME := droidian_perseus
PRODUCT_DEVICE := perseus
PRODUCT_BRAND := Xiaomi
PRODUCT_MODEL := Mi MIX 3
PRODUCT_MANUFACTURER := Xiaomi

# Allow missing vendor blobs — Droidian builds from a partial source tree.
ALLOW_MISSING_DEPENDENCIES := true

PRODUCT_GMS_CLIENTID_BASE := android-xiaomi

# Note: apexd-hybris.rc, servicemanager-hybris.rc, init.extraenv.arm64-v8a.rc
# are included unconditionally via device.mk (safe for ROM, HADK, and Droidian).
