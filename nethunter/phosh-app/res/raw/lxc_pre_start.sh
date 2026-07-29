#!/bin/bash
#
# pre-start.sh — LXC pre-start hook for HybridOS
#
# Called before the Android LXC container starts. Sets up bind mounts
# and ensures the container has access to vendor/odm/partition contents.
#
set -e

ANDROID_ROOT="${LXC_ROOTFS_PATH%/*}"  # /android
ANDROID_VENDOR="${ANDROID_ROOT}/vendor"
ANDROID_ODM="${ANDROID_ROOT}/odm"
CONTAINER_ROOTFS="${LXC_ROOTFS_PATH}" # /android/system

# Bind mount vendor into the container
if [ -d "$ANDROID_VENDOR" ] && [ ! -d "${CONTAINER_ROOTFS}/vendor" ]; then
    mkdir -p "${CONTAINER_ROOTFS}/vendor"
    mount --bind "$ANDROID_VENDOR" "${CONTAINER_ROOTFS}/vendor"
fi

# Bind mount odm into the container
if [ -d "$ANDROID_ODM" ] && [ ! -d "${CONTAINER_ROOTFS}/odm" ]; then
    mkdir -p "${CONTAINER_ROOTFS}/odm"
    mount --bind "$ANDROID_ODM" "${CONTAINER_ROOTFS}/odm"
fi

# Mount /proc, /sys, /dev inside container if not already present
# (lxc does this by default, but be safe)
mkdir -p "${CONTAINER_ROOTFS}/proc" "${CONTAINER_ROOTFS}/sys" "${CONTAINER_ROOTFS}/dev"

exit 0
