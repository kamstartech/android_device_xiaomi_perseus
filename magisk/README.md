# Magisk Integration for NetHunter ROM

This directory contains scripts to automatically patch boot.img with Magisk during the ROM build process.

## Usage

### Option 1: Build and Patch Separately

```bash
# Build the ROM normally
m bacon

# Then patch boot.img with Magisk
./device/xiaomi/perseus/magisk/patch_boot.sh \
    out/target/product/perseus/boot.img \
    out/target/product/perseus/boot-magisk.img

# Flash the patched boot image
fastboot flash boot out/target/product/perseus/boot-magisk.img
```

### Option 2: Manual Script Run After Build

```bash
# After 'm bacon' completes:
cd $ANDROID_BUILD_TOP
./device/xiaomi/perseus/magisk/patch_boot.sh \
    $OUT/boot.img \
    $OUT/boot.img

# The boot.img is now patched with Magisk
# Flash the full ROM as usual
```

## How It Works

1. **Downloads Magisk APK** from GitHub releases (if not already present)
2. **Extracts magiskboot** from the APK (native binary for x86_64 host)
3. **Unpacks boot.img** using magiskboot
4. **Patches ramdisk** with Magisk init and config
5. **Repacks boot.img** with Magisk integrated

## Files

- `patch_boot.sh` - Main patching script
- `magisk.mk` - Makefile integration (for advanced use)
- `Magisk.apk` - Cached Magisk APK (auto-downloaded)

## Configuration

Edit the `config` section in `patch_boot.sh` to customize:

```
KEEPVERITY=false         # Keep dm-verity
KEEPFORCEENCRYPT=false   # Keep force encryption
PATCHVBMETAFLAG=false    # Patch vbmeta flags
RECOVERYMODE=false       # Boot to recovery mode
```

## Requirements

- `curl` - For downloading Magisk
- `unzip` - For extracting APK
- `sha256sum` - For verification

## Troubleshooting

### "magiskboot not found in APK"
The Magisk APK structure may have changed. Download manually from:
https://github.com/topjohnwu/Magisk/releases

### "Failed to unpack boot image"
The boot image format may not be supported. Check if your kernel uses a non-standard format.
