# NetHunter Root Access Audit

## Current Implementation

The NetHunter ROM uses a **Root Server Bridge** architecture for root access.

### Components

| Component | Location | Purpose |
|-----------|----------|---------|
| nh-server | /vendor/bin | Root server on localhost:30000 |
| nh_bridge | /system/bin | Client to connect to root server |
| nh-service | /vendor/bin | Kali namespace manager |

### Root Detection Status

**Not Detectable Because**:
- ❌ No `/system/xbin/su`
- ❌ No `/system/bin/su`
- ❌ No `/sbin/su`
- ❌ No Magisk files
- ❌ No SuperSU artifacts
- ✅ SELinux appears as enforcing

### Compatibility

| App Type | Status | Notes |
|----------|--------|-------|
| Banking apps | ✅ Works | No su binary to detect |
| Streaming (Netflix, etc.) | ✅ Works | No root indicators |
| Games with anti-cheat | ✅ Works | SELinux appears enforcing |
| NetHunter App | ✅ Works | Uses nh_bridge for root |
| Root apps (expecting su) | ⚠️ May fail | No traditional su binary |

### Scripts Using Root

All NetHunter scripts use `nh_bridge` for root access:

| Script | Root Method | Status |
|--------|-------------|--------|
| nh-service | Init context (already root) | ✅ |
| nethunter-starter | Init context | ✅ |
| nethunter-ssh-server | Init context | ✅ |
| nh-kexec | Via nh_bridge | ✅ |
| nethunter-service detect | No root needed | ✅ |

### How to Get Root

```bash
# Via nh_bridge
echo "id" | nh_bridge
# Output: uid=0(root) gid=0(root)

# Interactive shell
nh_bridge
```

---

**Last Updated**: 2026-01-25
