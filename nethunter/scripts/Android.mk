LOCAL_PATH := $(call my-dir)

# unshare_nh — custom unshare(1) compiled from source.
# Required because Android's toybox unshare lacks -C (cgroup namespace) support.
include $(CLEAR_VARS)
LOCAL_MODULE            := unshare_nh
LOCAL_MODULE_CLASS      := EXECUTABLES
LOCAL_SRC_FILES         := unshare.c
LOCAL_CFLAGS            := -Wall -static
LOCAL_FORCE_STATIC_EXECUTABLE := true
LOCAL_MODULE_PATH       := $(TARGET_OUT)/bin
include $(BUILD_EXECUTABLE)

# phosh-display-bridge — SF surface lifecycle daemon for Phosh/LibHybris display.
include $(CLEAR_VARS)
LOCAL_MODULE            := phosh-display-bridge
LOCAL_MODULE_TAGS       := optional
LOCAL_SRC_FILES         := phosh-display-bridge.cpp
LOCAL_C_INCLUDES        := $(TOP)/external/libhybris/hybris/include
LOCAL_SHARED_LIBRARIES  := libsf_compat_layer libcutils libutils liblog
LOCAL_CFLAGS            := -Wall -Werror
include $(BUILD_EXECUTABLE)

# phosh-display-ctl — CLI to send show/hide/quit to phosh-display-bridge.
include $(CLEAR_VARS)
LOCAL_MODULE            := phosh-display-ctl
LOCAL_MODULE_TAGS       := optional
LOCAL_SRC_FILES         := phosh-display-ctl.c
LOCAL_CFLAGS            := -Wall -Werror
include $(BUILD_EXECUTABLE)

# nethunter-touch-input — uinput touchscreen bridge for Phosh native touch.
include $(CLEAR_VARS)
LOCAL_MODULE            := nethunter-touch-input
LOCAL_MODULE_TAGS       := optional
LOCAL_SRC_FILES         := nethunter-input.c
LOCAL_CFLAGS            := -Wall -Werror
LOCAL_MODULE_PATH       := $(TARGET_OUT)/bin
include $(BUILD_EXECUTABLE)

# nethunter.c — compiled NetHunter helper binary.
include $(CLEAR_VARS)
LOCAL_MODULE            := nethunter_bin
LOCAL_MODULE_STEM       := nethunter
LOCAL_MODULE_CLASS      := EXECUTABLES
LOCAL_SRC_FILES         := nethunter.c
LOCAL_CFLAGS            := -Wall -Werror
LOCAL_MODULE_PATH       := $(TARGET_OUT)/bin
include $(BUILD_EXECUTABLE)
