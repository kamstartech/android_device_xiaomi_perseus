# NetHunter Chroot Auto-Install Status

## Status: ✅ ENABLED

The Kali chroot is embedded in the ROM and auto-installs on first boot.

### How It Works

1. Chroot tarball included at: `chroot/kalifs-arm64-minimal.tar.xz`
2. Copied to: `/data/local/nh_install/kalifs.tar.xz` during ROM flash
3. `nethunter-chroot-install` service extracts on first boot
4. Kali available at: `/data/local/nhsystem/kalifs`

### Boot Services

On `sys.boot_completed=1`:
- `nethunter-setup`: Creates directories
- `nethunter-chroot-install`: Extracts chroot if not present
- `nethunter-mounts`: Sets up bind mounts
- `nethunter-bridge`: Starts root server
- `nethunter-ssh`: Starts SSH server in chroot

### Usage

```bash
# Check status
nh-service status

# Enter chroot
nh-chroot

# SSH access (port 2022)
adb forward tcp:2022 tcp:2022
ssh root@localhost -p 2022
```

---

**Last Updated**: 2026-01-25
