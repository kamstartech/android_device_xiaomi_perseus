LOCAL_PATH := $(call my-dir)

# Helper function to define a prebuilt script binary
# $(1): Source filename (in ../nethunter-app/assets/scripts/bin/)
# $(2): Module name
define define-nh-script-binary
include $(CLEAR_VARS)
LOCAL_MODULE := $(2)
LOCAL_SRC_FILES := ../nethunter-app/assets/scripts/bin/$(1)
LOCAL_MODULE_CLASS := EXECUTABLES
LOCAL_MODULE_PATH := $(TARGET_OUT_ETC)/nethunter/scripts/bin
LOCAL_MODULE_STEM := $(1)
LOCAL_CHECK_ELF_FILES := false
include $(BUILD_PREBUILT)
endef

$(eval $(call define-nh-script-binary,busybox_nh-arm64,nh_script_busybox_nh_arm64))
$(eval $(call define-nh-script-binary,busybox_nh-armeabi,nh_script_busybox_nh_armeabi))
$(eval $(call define-nh-script-binary,curl-arm64,nh_script_curl_arm64))
$(eval $(call define-nh-script-binary,curl-armeabi,nh_script_curl_armeabi))
$(eval $(call define-nh-script-binary,hid-keyboard-arm64,nh_script_hid_keyboard_arm64))
$(eval $(call define-nh-script-binary,hid-keyboard-armeabi,nh_script_hid_keyboard_armeabi))
$(eval $(call define-nh-script-binary,iw-arm64,nh_script_iw_arm64))
$(eval $(call define-nh-script-binary,iw-armeabi,nh_script_iw_armeabi))
$(eval $(call define-nh-script-binary,macchanger-arm64,nh_script_macchanger_arm64))
$(eval $(call define-nh-script-binary,macchanger-armeabi,nh_script_macchanger_armeabi))
$(eval $(call define-nh-script-binary,magic-flash,nh_script_magic_flash))
$(eval $(call define-nh-script-binary,sqlite3-arm64,nh_script_sqlite3_arm64))
$(eval $(call define-nh-script-binary,sqlite3-armeabi,nh_script_sqlite3_armeabi))

# phosh-display-bridge: SF surface lifecycle daemon
# Manages a fullscreen SurfaceFlinger surface that Phoc renders to via libhybris.
# Controlled by PhoshDisplayActivity via Unix socket commands.
include $(CLEAR_VARS)
LOCAL_MODULE := phosh-display-bridge
LOCAL_MODULE_TAGS := optional
LOCAL_SRC_FILES := phosh-display-bridge.cpp
LOCAL_C_INCLUDES := \
    $(TOP)/external/libhybris/hybris/include
LOCAL_SHARED_LIBRARIES := \
    libsf_compat_layer \
    libcutils \
    libutils \
    liblog
LOCAL_CFLAGS := -Wall -Werror
include $(BUILD_EXECUTABLE)

# phosh-display-ctl: CLI tool to send show/hide/quit commands
include $(CLEAR_VARS)
LOCAL_MODULE := phosh-display-ctl
LOCAL_MODULE_TAGS := optional
LOCAL_SRC_FILES := phosh-display-ctl.c
LOCAL_CFLAGS := -Wall -Werror
include $(BUILD_EXECUTABLE)
