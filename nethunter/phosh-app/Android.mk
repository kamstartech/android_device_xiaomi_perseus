LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)
LOCAL_MODULE := PhoshApp
LOCAL_MODULE_TAGS := optional
LOCAL_MODULE_CLASS := APPS
LOCAL_CERTIFICATE := platform
LOCAL_MODULE_SUFFIX := $(COMMON_ANDROID_PACKAGE_SUFFIX)
LOCAL_PRIVILEGED_MODULE := true

# Build APK via Gradle
PHOSH_APK_OUTPUT := $(LOCAL_PATH)/gradle_build/outputs/apk/release/phosh-app-release-unsigned.apk

$(PHOSH_APK_OUTPUT):
	cd $(LOCAL_PATH) && \
	ANDROID_HOME=$(ANDROID_HOME) \
	./gradlew assembleRelease --offline --no-daemon \
		-PbuildDir=$(LOCAL_PATH)/gradle_build 2>&1

LOCAL_SRC_FILES := gradle_build/outputs/apk/release/phosh-app-release-unsigned.apk
LOCAL_PREBUILT_MODULE_FILE := $(PHOSH_APK_OUTPUT)
LOCAL_REPLACE_PREBUILT_APK_INSTALLED := $(PHOSH_APK_OUTPUT)

include $(BUILD_PREBUILT)
