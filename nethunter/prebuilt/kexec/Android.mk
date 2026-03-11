LOCAL_PATH := $(call my-dir)

##################################################
# kexec binary for NetHunter kernel switching
##################################################
include $(CLEAR_VARS)
LOCAL_MODULE := kexec
LOCAL_MODULE_CLASS := EXECUTABLES
LOCAL_MODULE_TAGS := optional
LOCAL_SRC_FILES := kexec
LOCAL_MODULE_PATH := $(TARGET_OUT_VENDOR)/bin
LOCAL_POST_INSTALL_CMD := chmod 755 $(TARGET_OUT_VENDOR)/bin/kexec
include $(BUILD_PREBUILT)
