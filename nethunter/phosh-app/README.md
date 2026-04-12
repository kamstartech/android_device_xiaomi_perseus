# NetHunter Phosh App

Android companion app for managing HybridOS distro installation and the Phosh UI stream.

## Purpose

- **Distro installation**: Downloads rootfs tarballs and installs them via the root bridge
- **Namespace management**: Start / stop / status of Linux namespaces
- **Phosh display**: Renders the Wayland compositor output stream inside an Android view

## Installation Pipeline

```
SetupManager.deploy()
  │
  ├── Download rootfs tarball to app's external cache
  │     URL: distros.json url + archive filename
  │     (e.g. kali-nethunter-rootfs-minimal-arm64.tar.xz)
  │
  ├── Convert path: /storage/emulated/0/... → /data/media/0/...
  │                 /data/user/0/...        → /data/data/...
  │
  ├── Send bridge command (nc 127.0.0.1 30000):
  │     nethunter-installer --distro <name> -c restore <archive> <path>
  │
  ├── nethunter-chroot-install (shell script) extracts + validates rootfs
  │
  └── Post-install verification via bridge:
        { [ -f <path>/bin/sh ] || [ -f <path>/usr/bin/env ]; }
        && [ -d <path>/etc ] && echo INSTALL_OK
        → Only marks "installed" if INSTALL_OK received
```

## Key Classes

| Class | File | Responsibility |
|-------|------|---------------|
| `SetupManager` | `src/…/SetupManager.java` | Orchestrates download and bridge install |
| `DeploymentService` | `src/…/DeploymentService.java` | Android foreground service wrapping SetupManager |
| `DistroManager` | `src/…/DistroManager.java` | Reads distros.conf, queries distro status via bridge |

## SetupManager Configuration

| Parameter | Value | Notes |
|-----------|-------|-------|
| Connect timeout | 30 s | `connectTimeout(30, SECONDS)` |
| Read timeout | 300 s | For multi-GB rootfs downloads |
| nc invocation | `nc 127.0.0.1 30000` | No `-w` flag — connection closes when server finishes |
| Stderr drain | Parallel thread | Prevents bridge deadlock on long installs |

## Known Bugs Fixed (April 2026)

### Bug 1 — Missing `java.io.InputStream` import
`SetupManager.java` line ~92 used `InputStream` without importing it. Compilation failed.  
**Fix:** Added `import java.io.InputStream;`

### Bug 2 — 10-second read timeout
Default `readTimeout(10000)` was far too short for rootfs download + extraction (can take
10–30 minutes on a phone CPU decompressing xz).  
**Fix:** `connectTimeout(30, SECONDS)` / `readTimeout(300, SECONDS)`

### Bug 3 — `nc -w 0` flag ambiguity
Some nc builds treat `-w 0` as "no timeout", others as "exit immediately". Caused the
bridge connection to drop before extraction finished.  
**Fix:** Removed `-w 0`. Connection naturally closes when the shell exits.

### Bug 4 — Quoted `-c "restore path1 path2"` arg
`parse_distro_flag()` in `distros-lib.sh` uses unquoted `set -- $_REMAINING_ARGS`
which splits on spaces. The quoted string was being passed as a single `$2` to the
old awk parser which expected space-separated fields in that one string. The fixed
`nethunter-chroot-install` uses `CMD="$2"; ARG1="$3"; ARG2="$4"` so args must be
passed as separate positionals — **not** grouped inside quotes.  
**Fix (app side):** Command now passed as: `-c restore <archive> <path>`  
**Fix (script side):** Parser uses `$2`/`$3`/`$4` instead of awk.

### Bug 5 — `existsViaBridge()` false positive for empty directories
`DistroManager.existsViaBridge()` checked `[ -e <path> ]` which returns true for empty
directories (including skeleton dirs from a failed extraction). This caused the UI to show
kali as "installed" even when rootfs was empty, preventing the user from triggering install.  
**Fix:** Check `[ -f <path>/bin/sh ] || [ -f <path>/usr/bin/env ]` and `[ -d <path>/etc ]`
to verify real rootfs markers exist.

### Bug 6 — No post-install verification in `SetupManager.deploy()`
`nc` always returns exit code 0 regardless of server-side command success. The app checked
only `exitCode != 0` (which never triggered), then blindly set `status=installed` and
reported "Deployment Successful!" even when extraction failed completely.  
**Fix:** After bridge install command, send a verification check via bridge:
`{ [ -f <path>/bin/sh ] || [ -f <path>/usr/bin/env ]; } && [ -d <path>/etc ] && echo INSTALL_OK`.
Only mark installed and report success if `INSTALL_OK` is returned.

### Bug 7 — ANR from `verifyIntegrity()` on main thread
`RomDetailsActivity.onCreate()` and `DeploymentActivity.onCreate()` called
`distroManager.load()` synchronously, causing 15-30s ANR. Moved to background thread.

### Bug 8 — No namespace stop before `rm -rf`
`SetupManager.delete()` ran `rm -rf` without stopping the namespace. Active bind mounts
(proc, sys, dev, etc.) caused rm to fail silently. Now stops namespace and lazy-unmounts
all mount points before deletion.

### Bug 9 — No deletion verification
`delete()` always reported success because `nc` exit code is always 0.
Rewrote with `nohup rm -rf` + `checkPathExistsViaBridge()` polling (up to 120s).

### Bug 10 — No UI refresh after delete
`ServiceCallback` was never set in `RomDetailsActivity`, so completion events were dropped.
Added callback in `onServiceConnected` that reloads distro state and refreshes the UI.

### Bug 11 — Silent failure when service not bound
Delete handler had no user feedback when `isBound` was false or `isRunning` was true.
Added Toast messages for both conditions.

### Bug 12 — Missing WAKE_LOCK permission
`DeploymentService` acquires `WakeLock`/`WifiLock` but `AndroidManifest.xml` lacked
`WAKE_LOCK` and `ACCESS_WIFI_STATE` permissions. Caused `SecurityException` crash.

## Build

```bash
# Build as part of ROM
mka bacon

# Or standalone (requires Android SDK)
cd device/xiaomi/perseus/nethunter/phosh-app
./gradlew assembleRelease
```

Output APK: `build/outputs/apk/release/phosh-app-release.apk`

---
**Last Updated:** April 2026
