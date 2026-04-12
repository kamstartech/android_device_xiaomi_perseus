# NetHunter Root Server Bridge Architecture

## Overview

This ROM uses a **Root Server Bridge** architecture that provides root access without a traditional su binary. This makes root completely invisible to detection methods.

## How It Works

### Root Server (nh-server)
- Runs as init service with root privileges
- Listens on localhost:30000
- Spawns root shell for incoming connections

### Root Client (nh_bridge)
- Connects to localhost:30000
- Pipes commands to root shell
- Acts as su replacement for apps

### Flow
```
App/Script → nh_bridge → localhost:30000 → nh-server → root shell
```

## Why This Works

### No su Binary Detection
Traditional root detection looks for:
- `/system/xbin/su` - **Does not exist**
- `/system/bin/su` - **Does not exist**
- `/sbin/su` - **Does not exist**
- `which su` - **Returns nothing**

### SELinux Spoofing
- `getenforce` returns "Enforcing"
- Apps see a "secure" device

## Compatibility

| Feature | Status |
|---------|--------|
| Root access | ✅ Via nh_bridge |
| Banking apps | ✅ Work normally |
| Streaming apps | ✅ Work normally |
| Games | ✅ Work normally |
| NetHunter tools | ✅ Full functionality |
| Kali chroot | ✅ Works |

## Usage

```bash
# Execute command as root
echo "id" | nh_bridge

# Interactive root shell
nh_bridge

# Kali chroot
nethunter-starter
```

---

**Last Updated**: 2026-01-25
