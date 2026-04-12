# NetHunter Kali Chroot Integration

## Overview

The Kali chroot is embedded in the ROM and auto-installed on first boot.

## Current Implementation

### Auto-Install at Boot
- Chroot tarball embedded at build time
- `nethunter-chroot-install` service extracts on first boot
- Location: `/data/local/nhsystem/kalifs`

### Available Commands

```bash
# Check chroot status
nethunter-starter status

# Enter chroot shell
nethunter-starter

# Start Kali namespace
nh-service start

# Stop Kali namespace
nh-service stop
```

### SSH Access

SSH server runs inside chroot on port 2022:

```bash
# Forward via ADB
adb forward tcp:2022 tcp:2022

# Connect
ssh root@localhost -p 2022
```

## Files Structure

```
device/xiaomi/perseus/nethunter/
├── chroot/
│   ├── kalifs-arm64-minimal.tar.xz  # Embedded chroot
│   └── README.md
├── scripts/
│   ├── nethunter-starter                    # Chroot manager
│   ├── nethunter-chroot-install            # Installation script
│   ├── nh-service                   # Namespace manager
│   └── nethunter-ssh-server                # SSH starter
└── init.nethunter.rc                # Boot services
```

---

**Last Updated**: 2026-01-25
