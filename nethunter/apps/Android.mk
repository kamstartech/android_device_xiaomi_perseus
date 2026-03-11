LOCAL_PATH := $(call my-dir)

# Prebuilt NetHunterTerm removed - see nethunter-term/Android.mk

# Install privapp permissions for Terminal
include $(CLEAR_VARS)
LOCAL_MODULE := privapp-permissions-nethunter-term.xml
LOCAL_MODULE_CLASS := ETC
LOCAL_MODULE_TAGS := optional
LOCAL_MODULE_PATH := $(TARGET_OUT_SYSTEM_EXT)/etc/permissions
LOCAL_SRC_FILES := $(LOCAL_MODULE)
include $(BUILD_PREBUILT)

# Install privapp permissions for NetHunter App
include $(CLEAR_VARS)
LOCAL_MODULE := privapp-permissions-nethunter-app.xml
LOCAL_MODULE_CLASS := ETC
LOCAL_MODULE_TAGS := optional
LOCAL_MODULE_PATH := $(TARGET_OUT_SYSTEM_EXT)/etc/permissions
LOCAL_SRC_FILES := $(LOCAL_MODULE)
include $(BUILD_PREBUILT)

# Include NetHunter App build (built from source)
# The app's own Android.mk will handle the Gradle build

