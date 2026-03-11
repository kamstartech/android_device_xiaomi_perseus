# Boot OS Selector - Android/Ubuntu Dual Boot

## Overview

This device uses a custom boot ramdisk with an interactive menu that acts as an OS selector, allowing you to choose between Android and Ubuntu Touch at boot time. The implementation is inspired by Magisk's init replacement approach.

## Current Implementation v2.1 (Jan 20, 2026)

**Full Graphics Boot Menu:**
- Framebuffer/DRM graphics with embedded font rendering
- Hardware button navigation (Volume Up/Down, Power)
- 5-second countdown with visual progress bar
- Color-coded UI with backlight control
- Static C binary (27KB) as PID 1 replacement
- Console fallback if graphics unavailable

## Architecture

```
Power On → Bootloader → Boot Partition
                        ├─ Kernel
                        └─ Boot Ramdisk (initramfs)
                           └─ /init (init.boot_selector - static C binary)
                              ├─ Mount /proc, /sys, /dev
                              ├─ Initialize framebuffer (29,0) + DRM
                              ├─ Setup input devices (event0, event3)
                              ├─ Display graphics menu (5s countdown)
                              │  ├─ Volume Up/Down: Navigate
                              │  └─ Power Button: Confirm
                              └─ Chain exec to selected OS
                                 ├─ 1) Android → exec /init.real
                                 └─ 2) Ubuntu → exec /sbin/switch_to_ubuntu.sh
```

## How It Works

### Boot Process (Recovery-Style Graphics)

1. **Bootloader** loads the boot partition kernel + ramdisk
2. **Custom /init** (statically-linked C binary) runs as PID 1
3. **Early hardware setup:**
   - Mounts essential filesystems (/proc, /sys, /dev)
   - Creates device nodes (/dev/fb0, /dev/input/event*, /dev/dri/card0)
   - Opens framebuffer device and maps memory
   - Unblanks display and sets backlight brightness
4. **Graphics initialization:**
   - Detects screen resolution (1080x2340 for Perseus)
   - Renders embedded 8x16 bitmap font at 4x scale
   - Draws blue/green/orange UI with title bar
5. **Input polling loop** (5 seconds):
   - Monitors Volume Up (select Android), Volume Down (select Ubuntu)
   - Power button confirms selection
   - Visual countdown with progress bar
   - Updates UI at 10 FPS
6. **If Android selected** (or timeout):
   - Display "Booting Android..." message
   - Turn off backlight for handoff
   - Unmount temporary filesystems
   - Exec `/init.real` (original Android init)
7. **If Ubuntu selected**:
   - Display "Booting Ubuntu Touch..." message
   - Exec `/sbin/switch_to_ubuntu.sh`
   - Falls back to Android if script fails

## Files

### Boot Ramdisk Structure (After repack_boot.sh)
```
/init                  # init.boot_selector (static C binary, 27KB)
/init.real             # Original Android init (renamed by repack script)
/sbin/
  ├── sh                     # Static shell (from recovery/toybox)
  └── switch_to_ubuntu.sh    # Ubuntu pivot script
```

**Build Output Structure (Before repack):**
```
/init                        # Original Android init
/system/bin/init.boot_selector  # Boot selector binary (moved by repack)
/sbin/
  ├── sh
  └── switch_to_ubuntu.sh
```

### Components

**init.boot_selector** (init_selector.c - Static C Binary)
- **Hardware Setup:**
  - Mounts essential filesystems (/proc, /sys, /dev)
  - Creates device nodes for fb, input, DRI
  - Opens framebuffer (/dev/fb0 or /dev/graphics/fb0)
  - Maps framebuffer memory with mmap()
- **Display Initialization:**
  - Unblanks display with FBIOBLANK ioctl
  - Sets backlight to 150 brightness
  - Detects RGBA/BGRA pixel format from vinfo
- **Graphics Rendering:**
  - Embedded 8x16 bitmap font (95 ASCII characters)
  - 4x scaled text for 1080p readability
  - Color-coded UI elements (blue highlight, green/orange options)
  - Real-time countdown timer with progress bar
- **Input Handling:**
  - Opens /dev/input/event0 (PMIC keys: Volume Down, Power)
  - Opens /dev/input/event3 (GPIO keys: Volume Up)
  - Non-blocking poll with select() and 100ms intervals
  - Key mappings: Vol Up=Android, Vol Down=Ubuntu, Power=Confirm
- **Boot Chain:**
  - Executes /init.real (Android) or /sbin/switch_to_ubuntu.sh
  - Cleans up graphics and turns off backlight before handoff

**switch_to_ubuntu.sh**
- Mounts /data/ubuntu.img as loop device
- Sets up container environment with bind mounts
- Pivot root to Ubuntu filesystem
- Execs Ubuntu init (/sbin/init)

## Usage

### Graphical Boot Menu

On every boot, the display shows a recovery-style GUI:

```
┌─────────────────────────────────────┐
│       BOOT SELECTOR                 │  ← Title bar (dark gray)
├─────────────────────────────────────┤
│                                     │
│  >>> 1. Android         [GREEN]     │  ← Blue highlight (selected)
│                                     │
│      2. Ubuntu Touch    [ORANGE]    │
│                                     │
├─────────────────────────────────────┤
│  VOL UP/DOWN: Select                │  ← Instructions (gray)
│  POWER: Confirm                     │
│  Auto-boot in 5 seconds...          │
│  [████████████▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓]     │  ← Progress bar
└─────────────────────────────────────┘
```

**To boot Android:**
- Press **Volume Up** or wait 5 seconds (default)
- Press **Power** to confirm immediately

**To boot Ubuntu Touch:**
- Press **Volume Down** to select
- Press **Power** to confirm

### Viewing the Menu

**On Device Screen:**
- Menu displays directly on the phone screen
- No external connection needed
- Backlight automatically turns on
- Use physical volume/power buttons to navigate

**Console Access (for debugging):**
```bash
# Via USB Serial (if console cable available)
screen /dev/ttyUSB0 115200

# Via ADB (after Android boots)
adb shell dmesg | grep "Boot Selector"
```

### Console Fallback

If framebuffer initialization fails, the selector falls back to text-only console mode with the same 5-second timeout.

## Advantages Over Recovery-Based Approach

| Feature | Boot Ramdisk Selector | Recovery Selector |
|---------|----------------------|-------------------|
| Boot speed | Fast (1 boot) | Slow (2 boots) |
| User steps | 1 command + reboot | Manual recovery boot |
| Default OS | Android | Must choose |
| Integration | Seamless | Visible |
| Complexity | Low | Medium |

## Technical Details

### Recovery-Inspired Design

This implementation uses techniques from Android Recovery mode:

**Key Similarities:**
- Static C binary for PID 1 operation
- Direct framebuffer access for graphics
- Embedded bitmap font for text rendering
- Hardware button input via /dev/input/event*
- Backlight and display power control

**Key Differences:**
- Recovery uses minui library, we use custom rendering
- Recovery has full touch support, we use volume buttons only
- We chain to Android init, Recovery flashes and reboots
- We support dual-boot selection, Recovery is for maintenance

### Build-Time Integration

**Compilation:**
- Built with Android.bp as static executable
- Links against static libc only (no dependencies)
- Installed to ramdisk target

**Post-Build Processing (repack_boot.sh):**
- Unpacks boot.img after Android build
- Extracts ramdisk cpio archive
- Renames original /init to /init.real
- Moves /system/bin/init.boot_selector to /init
- Repacks ramdisk and recreates boot.img
- Output: boot-selector.img ready for flashing

### Why This Works

**Clean PID 1 Environment:**
- Boot ramdisk has minimal processes
- No Android framework running
- No complex service dependencies
- Easy to replace PID 1 with exec

**System-as-Root Handling:**
- On Android Pie+, `/system` contains the init binary
- We mount `/system` early so `/system/bin/init` is accessible
- Original Android init is preserved and accessible
- No need to rename or copy init binaries

**Proper Isolation:**
- Android and Ubuntu never run simultaneously
- Clean switch via exec (replaces process)
- No namespace/cgroup conflicts
- No PID 1 replacement issues

### Fallback Behavior

If Ubuntu boot fails at any point:
- Missing ubuntu.img → Fall back to Android
- Mount failure → Fall back to Android
- Invalid rootfs → Fall back to Android

The system always has a safe fallback to Android (timeout default).

## Debugging

### View Boot Logs

From Android:
```bash
dmesg | grep boot_selector
dmesg | grep continue_android
dmesg | grep switch_to_ubuntu
```

### Test Boot Selector

Check if scripts exist in ramdisk:
```bash
adb shell ls -la /sbin/boot_selector.sh
adb shell ls -la /sbin/continue_android.sh
adb shell ls -la /sbin/switch_to_ubuntu.sh
adb shell ls -la /sbin/sh
```

### Verify Init Wrapper
```bash
adb shell ls -la /init
adb shell head -5 /init
```

## Troubleshooting

**Menu doesn't appear:**
1. Connect via USB serial console to see the menu
2. Check if scripts are executable: `ls -la /sbin/*.sh`
3. Check boot logs: `dmesg | grep boot_selector`
4. Verify shell exists: `ls -la /sbin/sh`

**Ubuntu won't boot:**
1. Check if ubuntu.img exists: `ls -lh /data/ubuntu.img`
2. Check boot logs: `dmesg | grep switch_to_ubuntu`
3. Verify image is mountable: `mount -t ext4 -o loop /data/ubuntu.img /mnt`
4. Check Ubuntu rootfs structure: `ls /mnt/system/sbin/init`

**Android won't boot:**
1. Boot selector defaults to Android on timeout
2. Check if /system/bin/init exists: `ls -la /system/bin/init`
3. Verify /system is mounted: `mount | grep system`
4. Check boot logs: `dmesg | grep continue_android`

**Can't see menu (headless boot):**
- Menu times out after 5 seconds and boots Android automatically
- No user interaction needed for default Android boot
- Use serial console or modify timeout in boot_selector.sh

## Building

### Step 1: Build Android
```bash
cd projects/active/android
mka bootimage
```

This produces:
- `out/target/product/perseus/boot.img` - Standard boot image with init.boot_selector in /system/bin/

### Step 2: Inject Boot Selector
```bash
../../repack_boot.sh out/target/product/perseus/boot.img
```

This creates:
- `boot-selector.img` - Modified boot image with swapped init binaries

### Step 3: Flash to Device
```bash
fastboot flash boot boot-selector.img
fastboot reboot
```

### Build System Integration

**device.mk:**
- Adds `init.boot_selector` to PRODUCT_PACKAGES
- Copies switch_to_ubuntu.sh to /sbin/
- Copies static shell to /sbin/sh (from recovery)

**rootdir/Android.bp:**
- Defines init.boot_selector as static cc_binary
- Sets ramdisk: true for installation target
- Links against static libc only

### Build Issues Fixed

**Jan 20, 2026 (v2.1):**
1. **Display initialization:**
   - Problem: Screen stayed black after boot
   - Fix: Added FBIOBLANK unblank + backlight activation sequence

2. **Input device detection:**
   - Problem: Volume keys not responding
   - Fix: Mapped event0 (PMIC) and event3 (GPIO) for Mi Mix 3 hardware

3. **Pixel format compatibility:**
   - Problem: Colors wrong on some devices
   - Fix: Auto-detect RGBA vs BGRA from vinfo.red.offset

**Jan 19, 2026 (v2.0):**
1. **Static binary compilation:**
   - Problem: Dynamic linking caused init to fail
   - Fix: Use cc_binary with static_executable: true

2. **Device node creation:**
   - Problem: /dev/fb0 not available at early boot
   - Fix: Create device nodes with mknod() in mount_fs()

3. **Build system location:**
   - Problem: Binary not found in ramdisk
   - Fix: Use Android.bp with ramdisk: true target

## Implementation History

### Version 2.1 (Jan 20, 2026) - Current
- **Full graphics UI** with framebuffer rendering
- **Hardware button navigation** (Volume Up/Down, Power)
- **Display control** (unblank, backlight, RGBA/BGRA auto-detect)
- **Visual countdown** with progress bar
- **27KB static C binary** replacing shell scripts
- **Console fallback** if graphics unavailable

### Version 2.0 (Jan 19, 2026)
- Static C binary implementation
- Android.bp build system
- Post-build repack script
- Init binary swap (init → init.real)

### Version 1.0 (Jan 2026)
- Shell script implementation
- Console-only text menu
- 5-second timeout

### Version 0.5 (Jan 2026) - Deprecated
- Flag-based system
- No interactive menu

## Credits

This boot selector design is inspired by:
- **MultiROM** - Multi-boot concept and recovery-based approach
- **Magisk** - Init replacement technique and early boot handling
