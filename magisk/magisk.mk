# Magisk Integration for Perseus ROM Build
# This Makefile provides targets for integrating Magisk into the build

MAGISK_DIR := device/xiaomi/perseus/magisk
MAGISK_PATCH_SCRIPT := $(MAGISK_DIR)/patch_boot.sh

# Target boot images
PRODUCT_OUT := $(TARGET_PRODUCT_OUT_ROOT)/$(TARGET_DEVICE)
BOOT_IMG := $(PRODUCT_OUT)/boot.img
MAGISK_BOOT_IMG := $(PRODUCT_OUT)/boot-magisk.img

# Make the patch script executable during build
$(shell chmod +x $(MAGISK_PATCH_SCRIPT) 2>/dev/null)

# Define a phony target that patches boot.img after the main build
.PHONY: magisk-boot
magisk-boot: bootimage
	@echo "=== Patching boot.img with Magisk ==="
	@$(MAGISK_PATCH_SCRIPT) $(BOOT_IMG) $(MAGISK_BOOT_IMG)
	@echo "=== Magisk boot image created: $(MAGISK_BOOT_IMG) ==="

# Replace boot.img with Magisk-patched version
.PHONY: magisk-replace
magisk-replace: magisk-boot
	@echo "=== Replacing boot.img with Magisk-patched version ==="
	@cp $(MAGISK_BOOT_IMG) $(BOOT_IMG)
	@echo "=== boot.img is now Magisk-patched ==="

# Full build with Magisk integration
.PHONY: nethunter
nethunter: bacon magisk-replace
	@echo "=== NetHunter ROM build complete with Magisk ==="
