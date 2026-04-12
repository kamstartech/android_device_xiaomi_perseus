# NetHunter Chroot Detection & Status System

## Overview
A comprehensive system to **detect, monitor, and display** the NetHunter chroot status in your ROM.

## Components Created

### 1. Detection Script ✅
**File**: `nethunter-service detect`
**Location**: `/vendor/bin/nethunter-service detect` (after build)

**Features:**
- Detects if chroot is installed
- Checks if chroot is mounted
- Gets chroot size, version, and variant
- Scans for available tools
- Sets system properties for status
- Creates status file for quick checks

**Usage:**
```bash
# Full status display
nethunter-service detect

# Quick status only
nethunter-service detect quick

# Set properties only (no output)
nethunter-service detect props
```

### 2. Boot Service ✅
**File**: `nethunter-detect.rc`
**Location**: `/vendor/etc/init/nethunter-detect.rc` (after build)

**What it does:**
- Runs automatically at boot
- Detects chroot presence
- Sets system properties
- Updates status when chroot is mounted/unmounted

### 3. System Properties Set

After boot, these properties are available:

```bash
# Check if chroot is installed
getprop nethunter.chroot.installed
# Returns: true or false

# Check if chroot is mounted
getprop nethunter.chroot.mounted  
# Returns: true or false

# Get overall status
getprop nethunter.chroot.status
# Returns: READY, NOT MOUNTED, or NOT INSTALLED

# Get chroot size
getprop nethunter.chroot.size
# Returns: e.g., "512M" or "1.5G"

# Get Kali version
getprop nethunter.chroot.version
# Returns: e.g., "2024.1"

# Get variant
getprop nethunter.chroot.variant
# Returns: nano, minimal, or full

# Get number of tools found
getprop nethunter.chroot.tools_count
# Returns: number

# Get general NH status
getprop nethunter.status
# Returns: "Chroot Active", "Chroot Inactive", or "Chroot Not Installed"
```

## How to Check Chroot Status

### Method 1: Command Line
```bash
# Full detailed status
adb shell su 0 nethunter-service detect

# Output example:
════════════════════════════════════════════════
  NetHunter Chroot Detection & Status
════════════════════════════════════════════════

Status: READY

✓ Chroot directory exists: /data/local/nhsystem
✓ Chroot filesystems are mounted
ℹ Chroot size: 512M
ℹ Kali version: 2024.1
ℹ Variant: minimal

Available NetHunter Tools:
─────────────────────────────────────────────
  ✓ aircrack-ng
  ✓ metasploit
  ✓ nmap
  ✓ sqlmap

Quick Commands:
─────────────────────────────────────────────
  $ nethunter-starter shell          # Enter Kali Linux
  $ nethunter-starter stop           # Unmount chroot
```

### Method 2: System Properties
```bash
# Quick check
adb shell getprop nethunter.status

# Detailed check
adb shell getprop | grep nethunter.chroot
```

### Method 3: Status File
```bash
# Read status file
adb shell cat /data/local/.nethunter_status

# Output example:
NetHunter Chroot Status
Generated: Sat Dec  7 20:30:15 UTC 2024

Installed: true
Mounted: true
Status: READY
Size: 512M
Version: 2024.1
Variant: minimal
Tools: 4
```

### Method 4: From Android App
Apps can check the properties:
```java
// In Android app code
SystemProperties.get("nethunter.chroot.installed"); // "true" or "false"
SystemProperties.get("nethunter.status"); // Current status
```

## Visual Indicators

### Terminal Output
```
✓ = Success (green)
⚠ = Warning (yellow)
✗ = Error (red)
ℹ = Information (blue)
```

### Status Values
```
READY           - Chroot installed and mounted
NOT MOUNTED     - Chroot installed but not active
NOT INSTALLED   - No chroot found
```

## Integration with ROM

### During Boot:
1. System boots
2. `nethunter-detect` service starts
3. Runs `nethunter-service detect props` (silent mode)
4. Sets all system properties
5. Creates status file

### When Chroot Changes:
1. User runs `nethunter-starter start`
2. Init system detects property change
3. Updates `nethunter.status` property
4. Apps/tiles can react to change

### For Developers:
```bash
# Check status in your scripts
if [ "$(getprop nethunter.chroot.installed)" = "true" ]; then
    echo "Chroot is ready!"
else
    echo "Please install chroot"
fi

# Wait for chroot to be ready
while [ "$(getprop nethunter.chroot.status)" != "READY" ]; do
    sleep 1
done
```

## Use Cases

### 1. Quick Status Check
```bash
$ nethunter-service detect quick
Status: READY
```

### 2. Verify Before Running Tools
```bash
#!/system/bin/sh
# Your script that needs chroot

if [ "$(getprop nethunter.chroot.installed)" != "true" ]; then
    echo "Error: NetHunter chroot not installed"
    echo "Please install using NetHunter app"
    exit 1
fi

if [ "$(getprop nethunter.chroot.mounted)" != "true" ]; then
    echo "Starting chroot..."
    nethunter-starter start
fi

# Now run your tools
nethunter-starter shell -c "aircrack-ng --help"
```

### 3. System Monitoring
```bash
# Watch chroot status in real-time
watch -n 1 'getprop | grep nethunter'
```

### 4. Boot Notification
Add to init.rc:
```
on property:nethunter.chroot.status=READY
    exec - root -- /system/bin/log -t NetHunter "Kali chroot ready!"

on property:nethunter.chroot.status=NOT\ INSTALLED
    exec - root -- /system/bin/log -t NetHunter "Chroot not found - install via app"
```

## Status File Format

Location: `/data/local/.nethunter_status`

```
NetHunter Chroot Status
Generated: Sat Dec  7 20:30:15 UTC 2024

Installed: true
Mounted: true
Status: READY
Size: 512M
Version: 2024.1
Variant: minimal
Tools: 4
```

This file is:
- Created at boot
- Updated when chroot status changes
- Readable by all users (644 permissions)
- Machine-parseable

## Troubleshooting

### Chroot Shows as NOT INSTALLED but it exists
```bash
# Check directory
ls -la /data/local/nhsystem

# If exists but incomplete:
# - Missing files
# - Incomplete extraction
# - Wrong permissions

# Fix: Reinstall chroot
nethunter-chroot-install
```

### Properties Not Set
```bash
# Manually run detection
nethunter-service detect props

# Check if service is running
getprop | grep nethunter

# Restart detection service
setprop ctl.restart nethunter-detect
```

### Status File Missing
```bash
# Recreate
nethunter-service detect props

# Check permissions
ls -la /data/local/.nethunter_status
```

## Future Enhancements

### Potential Additions:
1. **Quick Settings Tile** for chroot status
2. **Notification** when chroot is ready
3. **Boot animation** showing detection
4. **Widget** displaying status on home screen
5. **Web dashboard** for remote monitoring

### Property Extensions:
```bash
nethunter.chroot.last_used    # Timestamp
nethunter.chroot.uptime       # How long mounted
nethunter.chroot.errors       # Error count
nethunter.chroot.auto_start   # Auto-mount on boot
```

## Files Modified

### New Files:
1. `device/xiaomi/perseus/nethunter/scripts/nethunter-service detect`
2. `device/xiaomi/perseus/nethunter/init/nethunter-detect.rc`

### Modified Files:
1. `device/xiaomi/perseus/nethunter/nethunter.mk`
   - Added nethunter-service detect script
   - Added nethunter-detect.rc init service

## Build Integration

After next ROM build, the system will have:

```
/vendor/bin/nethunter-service detect                    # Detection script
/vendor/etc/init/nethunter-detect.rc     # Boot service
/data/local/.nethunter_status            # Status file (created at boot)
```

## Testing After Flash

```bash
# 1. Boot device and wait ~30 seconds

# 2. Check if detection ran
adb shell getprop nethunter.status

# 3. Run manual detection
adb shell su 0 nethunter-service detect

# 4. If chroot exists, should show:
#    ✓ Chroot directory exists
#    ✓ Filesystems mounted (if started)
#    ℹ Size, version, variant

# 5. If no chroot:
#    ✗ Chroot not found
#    Quick Commands: nethunter-chroot-install
```

## Summary

**Problem**: No way to know if chroot is installed
**Solution**: Comprehensive detection and status system
**Result**: 
- ✅ Automatic detection at boot
- ✅ System properties for easy checking
- ✅ Status file for quick reference
- ✅ Command-line tool for detailed info
- ✅ Integration with init system

Now you can **always know** if NetHunter chroot is present and ready! 🎉
