#
# Copyright (C) 2019-2020,2022 The LineageOS Project
#
# SPDX-License-Identifier: Apache-2.0
#

$(call inherit-product, device/xiaomi/perseus/device.mk)

# Inherit distro boot subsystem configuration (safe version)
$(call inherit-product-if-exists, kaos/kaos.mk)

# Must be set before common_full_phone.mk so that vendor/lineage/config/common.mk
# sees WITH_ADB_INSECURE and adds ro.adb.secure=0 instead of =1.
WITH_ADB_INSECURE := true

# Inherit some common Lineage stuff.
$(call inherit-product, vendor/lineage/config/common_full_phone.mk)

# Disable built-in su (detectable by banking apps)
WITH_SU := false

# Force ro.debuggable=0 even in userdebug builds for root detection bypass
PRODUCT_NOT_DEBUGGABLE_IN_USERDEBUG := true

# Device identifier. This must come after all inclusions.
PRODUCT_NAME := lineage_perseus
PRODUCT_DEVICE := perseus
PRODUCT_BRAND := Xiaomi
PRODUCT_MODEL := Mi MIX 3
PRODUCT_MANUFACTURER := Xiaomi

# Kaos per-device property
PRODUCT_PROPERTY_OVERRIDES += \
    ro.kaos.device=perseus

# Use release keys by default
DEFAULT_SYSTEM_DEV_CERTIFICATE := vendor/lineage-priv/keys/releasekey

PRODUCT_BUILD_PROP_OVERRIDES += \
    BuildDesc="perseus-user 10 QKQ1.190828.002 V11.0.3.0.QEEMIXM release-keys" \
    BuildFingerprint=Xiaomi/perseus/perseus:10/QKQ1.190828.002/V11.0.3.0.QEEMIXM:user/release-keys

PRODUCT_GMS_CLIENTID_BASE := android-xiaomi

# Perseus doesn't have UWB hardware - allow missing ranging package
ALLOW_MISSING_DEPENDENCIES := true
