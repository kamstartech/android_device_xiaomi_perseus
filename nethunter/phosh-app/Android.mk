LOCAL_PATH := $(call my-dir)

# Save path before BUILD_PREBUILT clobbers LOCAL_PATH
PHOSH_APP_PATH := $(LOCAL_PATH)

include $(CLEAR_VARS)
LOCAL_MODULE := PhoshApp
LOCAL_MODULE_TAGS := optional
LOCAL_MODULE_CLASS := APPS
LOCAL_CERTIFICATE := platform
LOCAL_MODULE_SUFFIX := $(COMMON_ANDROID_PACKAGE_SUFFIX)
LOCAL_PRIVILEGED_MODULE := true
LOCAL_ENFORCE_USES_LIBRARIES := false

# Build APK via Gradle into intermediates (not source tree)
phosh_out := $(call local-intermediates-dir)
phosh_apk := $(phosh_out)/gradle-output.apk

LOCAL_PREBUILT_MODULE_FILE := $(phosh_apk)

include $(BUILD_PREBUILT)

$(phosh_apk):
	@echo "Building PhoshApp with Gradle..."
	@mkdir -p $(dir $@)
	@mkdir -p $(abspath $(phosh_out))/.gradle
	@echo "Copying Gradle caches to avoid RO filesystem and offline network errors..."
	@cp -au $$HOME/.gradle/wrapper $(abspath $(phosh_out))/.gradle/ 2>/dev/null || true
	@cp -au $$HOME/.gradle/caches $(abspath $(phosh_out))/.gradle/ 2>/dev/null || true
	cd $(PHOSH_APP_PATH) && \
	HOME=$(abspath $(phosh_out)) \
	ANDROID_HOME=$(ANDROID_HOME) \
	GRADLE_USER_HOME=$(abspath $(phosh_out))/.gradle \
	./gradlew assembleRelease --offline --no-daemon \
		-PbuildDir=$(abspath $(phosh_out))/gradle_build 2>&1
	cp $$(find $(phosh_out)/gradle_build/outputs/apk/release -name "*.apk" | head -n 1) $@
