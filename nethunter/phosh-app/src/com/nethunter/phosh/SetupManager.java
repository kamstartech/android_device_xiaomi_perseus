package com.nethunter.phosh;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.TimeUnit;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class SetupManager {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private DistroManager distroManager;
    private Context context;
    private String currentDistro;
    private String currentDistroType = "chroot";

    public void setDistroManager(DistroManager dm) {
        this.distroManager = dm;
    }

    public void setContext(Context context) {
        this.context = context;
    }

    public void setCurrentDistro(String id) {
        this.currentDistro = id;
    }

    public void setCurrentDistroType(String type) {
        this.currentDistroType = type != null ? type : "chroot";
    }

    public String getCurrentDistroType() {
        return currentDistroType != null ? currentDistroType : "chroot";
    }

    public interface ProgressCallback {
        void onProgress(String message, int percent);
        void onComplete(boolean success, String message);
        default void onExtendedProgress(String speed, String eta, String sizeInfo) {}
    }

    private String getBinaryPath(String name) {
        if (context == null) return null;
        File binDir = new File(context.getFilesDir(), "bin");
        if (!binDir.exists()) binDir.mkdirs();
        File binary = new File(binDir, name);
        if (binary.exists()) { binary.setExecutable(true); return binary.getAbsolutePath(); }
        try {
            int resId = name.equals("busybox") ? R.raw.busybox : R.raw.p7zip;
            InputStream is = context.getResources().openRawResource(resId);
            FileOutputStream os = new FileOutputStream(binary);
            byte[] buffer = new byte[8192];
            int read;
            while ((read = is.read(buffer)) != -1) os.write(buffer, 0, read);
            os.close(); is.close();
            binary.setExecutable(true);
            return binary.getAbsolutePath();
        } catch (Exception e) { return null; }
    }

    private String getAppInternalTempDir() {
        if (context == null) return "/data/local/tmp";
        File internalDir = new File(context.getFilesDir(), "nh_deploy");
        if (!internalDir.exists()) internalDir.mkdirs();
        return internalDir.getAbsolutePath();
    }

    public void deploy(String downloadUrl, String format, String expectedHash, ProgressCallback callback) {
        new Thread(() -> {
            try {
                String busybox = getBinaryPath("busybox");
                String p7zip = getBinaryPath("p7zip");
                if (busybox == null || p7zip == null) {
                    handler.post(() -> callback.onComplete(false, "Binary init failed."));
                    return;
                }

                String tempDir = getAppInternalTempDir();
                String archiveDest = tempDir + "/" + currentDistro + "-rootfs." + format;
                String extractPath = tempDir + "/extracted_" + currentDistro;

                runCommand("rm -rf " + extractPath);

                // Some distro.json entries (currently just Ubuntu Touch) declare
                // "urlresolver:<name>" instead of a literal URL, because their
                // real download location has no stable "always current" alias
                // (UBports retired cdimage.ubuntu.com's daily/current/ convention)
                // and has to be looked up fresh from a channel index.json each
                // time. Resolve it here, before any of the probe/resume logic
                // below runs, so everything downstream operates on a real URL.
                String resolvedDownloadUrl = downloadUrl;
                if ("urlresolver:ubports-system-image".equals(downloadUrl)) {
                    handler.post(() -> callback.onProgress("Resolving current Ubuntu Touch rootfs URL...", 0));
                    resolvedDownloadUrl = UbportsRootfsResolver.resolveLatestRootfsUrl();
                }

                // 1. DOWNLOAD PHASE (0-40%) — with resume support
                long existingBytes = 0;
                boolean resumeAttempt = false;
                boolean fileAlreadyCached = false;

                URL url = new URL(resolvedDownloadUrl);
                
                // Probe for file length and check for partial download
                HttpURLConnection probeConn = (HttpURLConnection) url.openConnection();
                probeConn.setConnectTimeout(5000);
                probeConn.setReadTimeout(5000);
                probeConn.setRequestMethod("HEAD");
                probeConn.connect();
                int probeStatus = probeConn.getResponseCode();
                long rawLength = probeConn.getContentLengthLong();
                final long remoteFileLength = rawLength < 0 ? 0 : rawLength;
                probeConn.disconnect();
                
                File partialFile = new File(archiveDest);
                if (partialFile.exists()) {
                    existingBytes = partialFile.length();
                    final long ebSnapshot = existingBytes;
                    final long rflSnapshot = remoteFileLength;
                    if (existingBytes > 0 && existingBytes < remoteFileLength) {
                        handler.post(() -> callback.onProgress("Resuming download...", (int)(ebSnapshot * 38 / Math.max((int)rflSnapshot, 1))));
                        resumeAttempt = true;
                    } else if (remoteFileLength > 0 && existingBytes >= remoteFileLength) {
                        // Fully cached — skip download
                        fileAlreadyCached = true;
                        handler.post(() -> {
                            callback.onProgress("File already cached, using local copy...", 38);
                            callback.onExtendedProgress("0.0 MB/s", "CACHED", String.format("%.1f MB", ebSnapshot / (1024.0 * 1024.0)));
                        });
                    } else {
                        // Unknown size or zero — re-download
                        partialFile.delete();
                        existingBytes = 0;
                    }
                }

                if (fileAlreadyCached) {
                    // Skip download — file fully cached
                } else {
                    long total = 0;
                    long totalSize = 0;
                    HttpURLConnection connection = (HttpURLConnection) url.openConnection();
                    connection.setInstanceFollowRedirects(true);
                    connection.setConnectTimeout(10000);
                    connection.setReadTimeout(10000);
                    if (resumeAttempt && remoteFileLength > 0) {
                        connection.setRequestProperty("Range", "bytes=" + existingBytes + "-");
                    }
                    connection.connect();

                    int status = connection.getResponseCode();
                    if (status >= 300 && status < 400) {
                        String newUrl = connection.getHeaderField("Location");
                        connection = (HttpURLConnection) new URL(newUrl).openConnection();
                        if (resumeAttempt && remoteFileLength > 0) {
                            connection.setRequestProperty("Range", "bytes=" + existingBytes + "-");
                        }
                        connection.connect();
                        status = connection.getResponseCode();
                    }

                    boolean isResuming = resumeAttempt && (status == HttpURLConnection.HTTP_PARTIAL);
                    if (!isResuming) {
                        if (partialFile.exists()) partialFile.delete();
                        existingBytes = 0;
                    }

                    final long fileLength = connection.getContentLengthLong();
                    totalSize = isResuming ? remoteFileLength :
                        (fileLength > 0 ? fileLength : 0);
                    InputStream input = null;
                    FileOutputStream output = null;
                    try {
                        input = new BufferedInputStream(connection.getInputStream());
                        output = new FileOutputStream(archiveDest, isResuming);

                        byte[] dlData = new byte[1024 * 64];
                        total = isResuming ? existingBytes : 0;
                        int count;
                        long startTime = System.currentTimeMillis();
                        long lastUpdateTime = startTime;

                        while ((count = input.read(dlData)) != -1) {
                            total += count;
                            long now = System.currentTimeMillis();

                            if (now - lastUpdateTime > 400 || total == count) {
                                lastUpdateTime = now;
                                final long currentTotal = total;
                                final long duration = now - startTime;

                                double speedMbps = duration > 0 ? (double)currentTotal / duration * 1000 / (1024 * 1024) : 0;
                                final String speedStr = String.format("%.1f MB/s", speedMbps);

                                if (totalSize > 0) {
                                    final int percent = (int) (currentTotal * 40 / totalSize);
                                    final int downloadPercent = (int)((currentTotal * 100) / totalSize);

                                    String eta = "--:--";
                                    if (speedMbps > 0) {
                                        long remainingBytes = totalSize - currentTotal;
                                        long remainingMs = (long)(remainingBytes / ((double)currentTotal / duration));
                                        eta = String.format("%02d:%02d", (remainingMs / 60000), (remainingMs / 1000) % 60);
                                    }

                                    final String etaStr = "ETA: " + eta;
                                    final String sizeStr = String.format("%.1f MB / %.1f MB", currentTotal / (1024.0 * 1024.0), totalSize / (1024.0 * 1024.0));

                                    handler.post(() -> {
                                        callback.onProgress("Downloading: " + downloadPercent + "%", percent);
                                        callback.onExtendedProgress(speedStr, etaStr, sizeStr);
                                    });
                                } else {
                                    final String sizeStr = String.format("%.1f MB Downloaded", currentTotal / (1024.0 * 1024.0));
                                    handler.post(() -> {
                                        callback.onProgress("Downloading...", -1);
                                        callback.onExtendedProgress(speedStr, "ETA: --:--", sizeStr);
                                    });
                                }
                            }
                            output.write(dlData, 0, count);
                        }
                    } finally {
                        if (input != null) try { input.close(); } catch (Exception ignored) {}
                        if (output != null) try { output.close(); } catch (Exception ignored) {}
                    }
                }

                // 2. INTEGRITY CHECK (40-43%)
                if (expectedHash != null && expectedHash.length() == 64 && !expectedHash.toUpperCase().startsWith("VERIFIED_")) {
                    handler.post(() -> callback.onProgress("Verifying Checksum...", 42));
                    String shaCmd = "sha256sum " + archiveDest;
                    String safeShaCmd = shaCmd.replace("'", "'\\''");
                    Process pSha = Runtime.getRuntime().exec(new String[]{"sh", "-c", "echo '" + safeShaCmd + "' | nc 127.0.0.1 30000"});
                    BufferedReader rSha = new BufferedReader(new InputStreamReader(pSha.getInputStream()));
                    String lineSha = rSha.readLine();
                    pSha.waitFor(30, TimeUnit.SECONDS);
                    if (lineSha != null) {
                        String actualHash = lineSha.split(" ")[0].trim();
                        if (!actualHash.equalsIgnoreCase(expectedHash)) {
                            handler.post(() -> callback.onComplete(false, "Integrity Error: SHA256 Mismatch!"));
                            return;
                        }
                    } else {
                        Log.w("SetupManager", "SHA-256 check skipped — bridge returned no output for: " + shaCmd);
                    }
                } else if (expectedHash != null && !expectedHash.toUpperCase().startsWith("VERIFIED_")) {
                    Log.w("SetupManager", "Skipping integrity check: unrecognized hash '" + expectedHash + "'");
                }

                // 3. PRIVILEGED EXTRACTION (43-68%)
                handler.post(() -> callback.onProgress("Extracting distribution...", 45));
                String systemTemp = "/data/.stowaway/extracted_" + currentDistro;
                runBridgeCommand("rm -rf " + systemTemp);
                runBridgeCommand("mkdir -p " + systemTemp);
                
                // Every entry in distros.json actually declares the compound form
                // ("tar.xz"/"tar.bz2"/"tar.7z" — confirmed against the real file,
                // not just this Halium addition), but these checks only matched
                // the bare extension. "tar.xz" matched none of them and fell
                // through to a plain, non-decompressing tar — this device's
                // busybox tar doesn't auto-detect xz/bz2 the way GNU tar can
                // (the same reason nethunter-chroot-install explicitly pipes
                // through xzcat rather than relying on tar's own detection).
                String tarCmd = "tar -xvpf " + archiveDest + " --numeric-owner -C " + systemTemp;
                if (format.equalsIgnoreCase("tar.7z") || format.equalsIgnoreCase("7z")) {
                    tarCmd = p7zip + " x " + archiveDest + " -so | tar -xpf - --numeric-owner -C " + systemTemp;
                } else if (format.equalsIgnoreCase("tar.xz") || format.equalsIgnoreCase("xz")) {
                    tarCmd = "unxz -c " + archiveDest + " | tar -xpf - --numeric-owner -C " + systemTemp;
                } else if (format.equalsIgnoreCase("tar.bz2") || format.equalsIgnoreCase("bz2")) {
                    tarCmd = "bunzip2 -c " + archiveDest + " | tar -xpf - --numeric-owner -C " + systemTemp;
                }

                Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c", "echo '" + tarCmd + "' | nc 127.0.0.1 30000"});
                BufferedReader stdOut = new BufferedReader(new InputStreamReader(p.getInputStream()));
                String line;
                int fileCount = 0;
                while ((line = stdOut.readLine()) != null) {
                    fileCount++;
                    if (fileCount % 150 == 0) {
                        final String currentFile = line;
                        final int currentCount = fileCount;
                        handler.post(() -> {
                            callback.onProgress("Extracting: " + currentFile, 45 + Math.min(23, currentCount/1000));
                            callback.onExtendedProgress("PIPELINE ACTIVE", "Fidelity: High", "Files: " + currentCount);
                        });
                    }
                }
                p.waitFor(30, TimeUnit.SECONDS);

                // The real Ubuntu Touch OTA rootfs (and, per the system-image
                // payload convention, every UBports device's rootfs tarball)
                // extracts to a single top-level "system/" wrapper directory --
                // an artifact of that update format, unrelated to Android's own
                // /system. There's no discovery step here (unlike
                // nethunter-chroot-install's candidate-directory search), so
                // without this check the plain mv below would move that wrapper
                // itself, landing the real rootfs one level too deep
                // (systemPath/system/etc/... instead of systemPath/etc/...).
                String extractedRoot = systemTemp;
                String markerCheck = runBridgeCommandWithOutput(
                    "[ -f " + systemTemp + "/etc/os-release ] && echo FLAT || "
                    + "{ [ -f " + systemTemp + "/system/etc/os-release ] && echo WRAPPED || echo NEITHER; }");
                if ("WRAPPED".equals(markerCheck)) {
                    extractedRoot = systemTemp + "/system";
                }

                // 4. FINALIZE LOCATION (68-70%)
                DistroManager.DistroConfig dd = distroManager.getDistro(currentDistro);
                String systemPath = (dd != null && dd.path != null)
                    ? dd.getAbsolutePath()
                    : "/data/.stowaway/" + currentDistro;
                runBridgeCommand("rm -rf " + systemPath);
                runBridgeCommand("mv " + extractedRoot + " " + systemPath);

                // 5. POST-DEPLOY OPTIMIZATION (70-88%)
                // 5a. Inject hybris hardware acceleration libraries via bridge
                //     (Skipped for Halium distros — they ship with libhybris pre-configured)
                boolean isHaliumDistro = "halium".equalsIgnoreCase(getCurrentDistroType());
                if (!isHaliumDistro) {
                    handler.post(() -> callback.onProgress("Injecting hardware acceleration...", 73));
                    runBridgeCommand("mkdir -p " + systemPath + "/usr/lib/libhybris");
                    runBridgeCommand("mkdir -p " + systemPath + "/etc/ld.so.conf.d");
                    runBridgeCommand("echo '" + systemPath + "/usr/lib' > " + systemPath + "/etc/ld.so.conf.d/hybris.conf");
                    runBridgeCommand("echo '" + systemPath + "/usr/lib/libhybris' >> " + systemPath + "/etc/ld.so.conf.d/hybris.conf");
                    runBridgeCommand("ln -sf /vendor/lib64/egl " + systemPath + "/usr/lib/libhybris/egl 2>/dev/null || true");
                    runBridgeCommand("ln -sf /vendor/lib64/hw " + systemPath + "/usr/lib/libhybris/hw 2>/dev/null || true");
                }

                // 5b. Configure namespace bridge init script
                //     (Skipped for Halium distros — nethunter-service doesn't exist in Halium)
                handler.post(() -> callback.onProgress("Configuring namespace bridge...", 79));
                runBridgeCommand("mkdir -p " + systemPath + "/usr/local/sbin");
                if (!isHaliumDistro) {
                    runBridgeCommand("echo '#!/bin/sh' > " + systemPath + "/usr/local/sbin/nethunter-bridge.sh");
                    runBridgeCommand("echo 'nethunter-service --bridge --distro " + currentDistro + "' >> " + systemPath + "/usr/local/sbin/nethunter-bridge.sh");
                    runBridgeCommand("chmod +x " + systemPath + "/usr/local/sbin/nethunter-bridge.sh");
                }
                
                // 5c. Set hostname and hosts
                handler.post(() -> callback.onProgress("Setting hostname...", 84));
                runBridgeCommand("echo '" + currentDistro + "' > " + systemPath + "/etc/hostname");
                runBridgeCommand("echo '127.0.0.1 localhost' > " + systemPath + "/etc/hosts");
                runBridgeCommand("echo '127.0.1.1 " + currentDistro + "' >> " + systemPath + "/etc/hosts");
                runBridgeCommand("echo '::1 ip6-localhost ip6-loopback' >> " + systemPath + "/etc/hosts");
                runBridgeCommand("echo 'fe00::0 ip6-localnet' >> " + systemPath + "/etc/hosts");
                
                // 5d. Configure DNS
                handler.post(() -> callback.onProgress("Configuring DNS...", 87));
                runBridgeCommand("echo 'nameserver 8.8.8.8' > " + systemPath + "/etc/resolv.conf");
                runBridgeCommand("echo 'nameserver 1.1.1.1' >> " + systemPath + "/etc/resolv.conf");
                runBridgeCommand("chmod 644 " + systemPath + "/etc/resolv.conf");

                // 5e. HALIUM ADAPTATION (for type=halium only)
                String distroType = getCurrentDistroType();
                boolean isHalium = "halium".equalsIgnoreCase(distroType);
                if (isHalium) {
                    try {
                        handler.post(() -> callback.onProgress("Setting up LXC container for Halium...", 88));

                        // Deploy adapted mount-android-system — mounts real /system partition
                        deployRawResource(R.raw.lxc_mount_android_system,
                                systemPath + "/usr/libexec/lxc-android-config/mount-android-system");
                        runBridgeCommand("chmod +x " + systemPath + "/usr/libexec/lxc-android-config/mount-android-system");

                        // Deploy mount-android-partitions — mounts vendor/odm/other partitions
                        deployRawResource(R.raw.lxc_mount_android_partitions,
                                systemPath + "/usr/libexec/lxc-android-config/mount-android-partitions");
                        runBridgeCommand("chmod +x " + systemPath + "/usr/libexec/lxc-android-config/mount-android-partitions");

                        // Generate device-specific udev rules for LXC Android container
                        handler.post(() -> callback.onProgress("Detecting device nodes for LXC...", 89));
                        try {
                            deployRawResource(R.raw.detect_halium_rules,
                                    "/data/local/tmp/detect-halium-rules.sh");
                            runBridgeCommand("sh /data/local/tmp/detect-halium-rules.sh " + systemPath);
                        } catch (Exception udevEx) {
                            Log.w("SetupManager", "Dynamic udev rules generation skipped", udevEx);
                        }
                        runBridgeCommand("rm -f /data/local/tmp/detect-halium-rules.sh");

                        handler.post(() -> callback.onProgress("Deploying LXC config...", 90));

                        // Deploy LXC container config
                        runBridgeCommand("mkdir -p " + systemPath + "/var/lib/lxc/android");
                        deployRawResource(R.raw.lxc_android_config,
                                systemPath + "/var/lib/lxc/android/config");

                        // Deploy pre-start hook (bind-mounts vendor/odm into container)
                        deployRawResource(R.raw.lxc_pre_start,
                                systemPath + "/var/lib/lxc/android/pre-start.sh");
                        runBridgeCommand("chmod +x " + systemPath + "/var/lib/lxc/android/pre-start.sh");

                        // Create mount hook (device node provisioning)
                        runBridgeCommand("cat > " + systemPath + "/var/lib/lxc/android/mount.sh << 'HOOK'\n"
                                + "#!/bin/bash\n"
                                + "# Mount hook — ensure basic device nodes exist\n"
                                + "mkdir -p ${LXC_ROOTFS_PATH}/dev\n"
                                + "exit 0\n"
                                + "HOOK");
                        runBridgeCommand("chmod +x " + systemPath + "/var/lib/lxc/android/mount.sh");

                        // Create post-stop hook (cleanup)
                        runBridgeCommand("cat > " + systemPath + "/var/lib/lxc/android/post-stop.sh << 'HOOK'\n"
                                + "#!/bin/bash\n"
                                + "# Post-stop hook — poweroff on LXC stop when in charger mode\n"
                                + "exit 0\n"
                                + "HOOK");
                        runBridgeCommand("chmod +x " + systemPath + "/var/lib/lxc/android/post-stop.sh");

                        handler.post(() -> callback.onProgress("Enabling systemd services...", 92));

                        // Enable LXC and mount services.
                        // chroot systemctl won't work on Android host (no systemd),
                        // so create enable symlinks directly.
                        runBridgeCommand("mkdir -p " + systemPath
                                + "/etc/systemd/system/multi-user.target.wants");
                        runBridgeCommand("ln -sf /lib/systemd/system/lxc@android.service "
                                + systemPath + "/etc/systemd/system/multi-user.target.wants/ 2>/dev/null; true");
                        runBridgeCommand("ln -sf /lib/systemd/system/mount-android-system.service "
                                + systemPath + "/etc/systemd/system/multi-user.target.wants/ 2>/dev/null; true");
                        runBridgeCommand("ln -sf /lib/systemd/system/mount-android-partitions.service "
                                + systemPath + "/etc/systemd/system/multi-user.target.wants/ 2>/dev/null; true");

                        // Create systemd drop-in to auto-bind vendor/odm on LXC start
                        runBridgeCommand("mkdir -p "
                                + systemPath + "/etc/systemd/system/lxc@android.service.d");
                        runBridgeCommand("cat > "
                                + systemPath + "/etc/systemd/system/lxc@android.service.d/hybridos.conf << 'DROPIN'\n"
                                + "[Service]\n"
                                + "# Bind-mount Android partitions into LXC rootfs before container start\n"
                                + "ExecStartPre=-/bin/mount --bind /android/vendor /android/system/vendor\n"
                                + "ExecStartPre=-/bin/mount --bind /android/odm /android/system/odm\n"
                                + "DROPIN");

                        // Set type=halium on the distro config so the boot menu knows how to boot it
                        DistroManager.DistroConfig dc = distroManager.getDistro(currentDistro);
                        if (dc != null) {
                            dc.type = "halium";
                        }

                        handler.post(() -> callback.onProgress("Halium adaptation complete", 96));
                    } catch (Exception e) {
                        Log.e("SetupManager", "Halium phase failed", e);
                        // Non-fatal — container might still boot with manual fix
                        handler.post(() -> callback.onProgress("Halium phase encountered issues", 96));
                    }
                }

                // 6. COMPLETE (88-100%)
                handler.post(() -> callback.onProgress("Finalizing...", 92));
                // Pass the type through explicitly rather than relying solely on
                // the "dc.type = "halium"" mutation above (5e): that only takes
                // effect if getDistro(currentDistro) already found a registered
                // entry. For a genuinely new distro (dc == null there),
                // updateDistroStatus's own fresh-create path needs the type too,
                // or a freshly-installed Halium distro's type silently reverts
                // to "directory" here.
                distroManager.updateDistroStatus(currentDistro, "installed", isHalium ? "halium" : null);
                runCommand("rm -rf " + archiveDest);
                handler.post(() -> callback.onComplete(true, "Deployment Successful!"));
            } catch (Exception e) {
                handler.post(() -> callback.onComplete(false, "Error: " + e.getMessage()));
            }
        }).start();
    }

    public void backup(String distroName, ProgressCallback callback) {
        new Thread(() -> {
            try {
                DistroManager.DistroConfig db = distroManager.getDistro(distroName);
                String basePath = (db != null && db.path != null)
                    ? db.getAbsolutePath()
                    : "/data/.stowaway/" + distroName;
                handler.post(() -> callback.onProgress("Getting mount points...", 2));
                List<String> mounts = new ArrayList<>();
                try {
                    Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c", "echo 'grep \"" + basePath + "\" /proc/mounts | cut -d\" \" -f2' | nc 127.0.0.1 30000"});
                    BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()));
                    String m;
                    while ((m = reader.readLine()) != null) { if (!m.trim().isEmpty()) mounts.add(m.trim()); }
                    p.waitFor(30, TimeUnit.SECONDS);
                } catch (Exception e) {}

                if (!mounts.isEmpty()) {
                    Collections.sort(mounts, Collections.reverseOrder());
                    handler.post(() -> callback.onProgress("Unmounting partitions...", 4));
                    for (String mount : mounts) runBridgeCommand("umount -l " + mount);
                }

                handler.post(() -> callback.onProgress("Scanning system...", 10));
                String countCmd = "find " + basePath + " | wc -l";
                Process pCount = Runtime.getRuntime().exec(new String[]{"sh", "-c", "echo '" + countCmd + "' | nc 127.0.0.1 30000"});
                BufferedReader rCount = new BufferedReader(new InputStreamReader(pCount.getInputStream()));
                String countStr = rCount.readLine();
                final int totalFiles = (countStr != null && !countStr.trim().isEmpty()) ? Integer.parseInt(countStr.trim()) : 10000;
                pCount.waitFor(30, TimeUnit.SECONDS);

                String date = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
                String backupName = distroName + "_" + date + ".tar.gz";
                String backupPath = "/storage/emulated/0/HybridOS/backups/" + backupName;

                handler.post(() -> callback.onProgress("Compressing...", 15));
                String backupDir = (db != null && db.path != null) ? db.path : distroName;
                String backupCmd = "tar -cvpzf " + backupPath + " -C /data/.stowaway " + backupDir;
                Process pBackup = Runtime.getRuntime().exec(new String[]{"sh", "-c", "echo '" + backupCmd + "' | nc 127.0.0.1 30000"});
                BufferedReader stdOut = new BufferedReader(new InputStreamReader(pBackup.getInputStream()));
                String line;
                int currentFileCount = 0;
                while ((line = stdOut.readLine()) != null) {
                    currentFileCount++;
                    if (currentFileCount % 200 == 0) {
                        final int processed = currentFileCount;
                        final String lastFile = line;
                        handler.post(() -> {
                            int percent = 15 + (processed * 85 / (totalFiles > 0 ? totalFiles : processed + 1));
                            callback.onProgress("Archiving: " + lastFile, Math.min(99, percent));
                            callback.onExtendedProgress("COMPRESSING", "Fidelity: High", "Files: " + processed);
                        });
                    }
                }
                if (pBackup.waitFor(30, TimeUnit.SECONDS) && pBackup.exitValue() == 0) handler.post(() -> callback.onComplete(true, "Backup Successful!"));
                else handler.post(() -> callback.onComplete(false, "Backup failed."));
            } catch (Exception e) { handler.post(() -> callback.onComplete(false, "Error: " + e.getMessage())); }
        }).start();
    }

    public void restore(String backupPath, String distroName, ProgressCallback callback) {
        new Thread(() -> {
            try {
                handler.post(() -> callback.onProgress("Preparing restoration...", 10));
                DistroManager.DistroConfig dr = distroManager.getDistro(distroName);
                String systemPath = (dr != null && dr.path != null)
                    ? dr.getAbsolutePath()
                    : "/data/.stowaway/" + distroName;
                runBridgeCommand("rm -rf " + systemPath);
                runBridgeCommand("mkdir -p " + systemPath);
                handler.post(() -> callback.onProgress("Extracting archive...", 20));
                String restoreCmd = "tar -xvpzf " + backupPath + " -C /data/.stowaway";
                Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c", "echo '" + restoreCmd + "' | nc 127.0.0.1 30000"});
                BufferedReader stdOut = new BufferedReader(new InputStreamReader(p.getInputStream()));
                String line;
                int fileCount = 0;
                while ((line = stdOut.readLine()) != null) {
                    fileCount++;
                    if (fileCount % 200 == 0) {
                        final String currentFile = line;
                        final int currentCount = fileCount;
                        handler.post(() -> {
                            callback.onProgress("Restoring: " + currentFile, 20 + Math.min(79, currentCount/1000));
                            callback.onExtendedProgress("RESTORING", "Fidelity: High", "Files: " + currentCount);
                        });
                    }
                }
                if (p.waitFor(30, TimeUnit.SECONDS) && p.exitValue() == 0) {
                    distroManager.updateDistroStatus(distroName, "installed");
                    handler.post(() -> callback.onComplete(true, "Restoration complete"));
                } else handler.post(() -> callback.onComplete(false, "Restoration failed."));
            } catch (Exception e) { handler.post(() -> callback.onComplete(false, "Error: " + e.getMessage())); }
        }).start();
    }

    public void delete(ProgressCallback callback) {
        new Thread(() -> {
            handler.post(() -> callback.onProgress("Removing distribution...", 30));
            // Use the actual path from config, not the section name
            DistroManager.DistroConfig d = distroManager.getDistro(currentDistro);
            String deletePath = (d != null && d.path != null)
                ? d.getAbsolutePath()
                : "/data/.stowaway/" + currentDistro;
            runBridgeCommand("rm -rf " + deletePath);
            distroManager.updateDistroStatus(currentDistro, "available");
            handler.post(() -> callback.onComplete(true, "Distribution removed."));
        }).start();
    }

    // ─── Display Health Check ─────────────────────────────────────────────────

    /** Result of a display-stack health check for a distro. */
    public static class DisplayHealthResult {
        public boolean phoc;
        public boolean seatd;
        public boolean elogind;
        public boolean nethunterTouchInput;
        public boolean dbusDaemon;

        public boolean allPresent() {
            return phoc && seatd && elogind && nethunterTouchInput && dbusDaemon;
        }

        public List<String> getMissingList() {
            List<String> m = new ArrayList<>();
            if (!phoc)                 m.add("phoc (Wayland compositor)");
            if (!seatd)                m.add("seatd (seat management)");
            if (!elogind)              m.add("elogind (session manager)");
            if (!nethunterTouchInput)  m.add("nethunter-touch-input (touch fwd)");
            if (!dbusDaemon)           m.add("dbus-daemon (IPC)");
            return m;
        }

        public int foundCount() {
            int n = 0;
            if (phoc) n++; if (seatd) n++; if (elogind) n++;
            if (nethunterTouchInput) n++; if (dbusDaemon) n++;
            return n;
        }

        public String getSummary() {
            return foundCount() + "/5 required display components found";
        }
    }

    /**
     * Check what display-stack binaries exist in the distro's rootfs.
     * Probes the filesystem directly via the bridge — no namespace needed.
     */
    public DisplayHealthResult checkDisplayHealth(String distroName) {
        DisplayHealthResult r = new DisplayHealthResult();
        DistroManager.DistroConfig d = distroManager.getDistro(distroName);
        String base = (d != null && d.path != null) ? d.getAbsolutePath()
                       : "/data/.stowaway/" + distroName;
        r.phoc                = binaryExistsInRootfs(base, "usr/bin/phoc");
        r.seatd               = binaryExistsInRootfs(base, "usr/bin/seatd");
        r.elogind             = binaryExistsInRootfs(base, "usr/bin/elogind");
        r.nethunterTouchInput = binaryExistsInRootfs(base, "usr/local/bin/nethunter-touch-input");
        r.dbusDaemon          = binaryExistsInRootfs(base, "usr/bin/dbus-daemon");
        return r;
    }

    private boolean binaryExistsInRootfs(String basePath, String relPath) {
        try {
            String full = basePath + "/" + relPath;
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c",
                "echo 'test -x " + full + " && echo OK || echo NO' | nc 127.0.0.1 30000"});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line = r.readLine();
            p.waitFor(5, TimeUnit.SECONDS);
            return "OK".equals(line != null ? line.trim() : null);
        } catch (Exception e) { return false; }
    }

    // ─── Display Stack Setup ──────────────────────────────────────────────────

    /**
     * Provision the display stack inside a distro:
     * 1. Copy the bundled nethunter-touch-input binary into the rootfs
     * 2. Install phoc, seatd, elogind via the distro's package manager
     * 3. Create minimal config files
     * 4. Report missing components if any remain
     */
    public void runDisplaySetup(String distroName, ProgressCallback callback) {
        new Thread(() -> {
            try {
                handler.post(() -> callback.onProgress("Starting display setup...", 2));

                DistroManager.DistroConfig d = distroManager.getDistro(distroName);
                if (d == null) {
                    handler.post(() -> callback.onComplete(false, "Distro '" + distroName + "' not found in config"));
                    return;
                }
                String basePath = d.getAbsolutePath();
                if (basePath == null) basePath = "/data/.stowaway/" + distroName;

                // ── Step 1: Copy bundled nethunter-touch-input ──
                handler.post(() -> callback.onProgress("Installing touch-input daemon...", 10));
                boolean binaryCopied = false;
                if (context != null) {
                    try {
                        java.io.InputStream is = context.getResources().openRawResource(R.raw.nethunter_touch);
                        File tempFile = new File(context.getFilesDir(), "nethunter-touch-input");
                        FileOutputStream os = new FileOutputStream(tempFile);
                        byte[] buf = new byte[8192];
                        int read; while ((read = is.read(buf)) != -1) os.write(buf, 0, read);
                        os.close(); is.close();
                        tempFile.setExecutable(true);

                        String localPath = tempFile.getAbsolutePath();
                        runBridgeCommand("cat " + localPath + " > " + basePath + "/usr/local/bin/nethunter-touch-input");
                        runBridgeCommand("chmod +x " + basePath + "/usr/local/bin/nethunter-touch-input");
                        binaryCopied = true;
                        handler.post(() -> callback.onProgress("Touch-input daemon copied.", 20));
                    } catch (Exception e) {
                        Log.w("SetupManager", "Could not copy nethunter-touch binary", e);
                        handler.post(() -> callback.onProgress("Touch binary copy failed, trying compile...", 15));
                    }
                }

                // ── Step 2: Detect distro and install packages ──
                handler.post(() -> callback.onProgress("Detecting distribution...", 25));
                String osRelease = runBridgeCommandWithOutput("cat " + basePath + "/etc/os-release");
                boolean isDebian = false, isArch = false;
                if (osRelease != null) {
                    String lower = osRelease.toLowerCase();
                    if (lower.contains("id=kali") || lower.contains("id=debian") || lower.contains("id=ubuntu"))
                        isDebian = true;
                    if (lower.contains("id=arch") || lower.contains("id=manjaro"))
                        isArch = true;
                }

                // Fallback: check package-manager presence
                if (!isDebian && !isArch) {
                    String hasApt = runBridgeCommandWithOutput("test -x " + basePath + "/usr/bin/apt-get && echo Y || echo N");
                    String hasPacman = runBridgeCommandWithOutput("test -x " + basePath + "/usr/bin/pacman && echo Y || echo N");
                    if ("Y".equals(hasApt != null ? hasApt.trim() : "")) isDebian = true;
                    if ("Y".equals(hasPacman != null ? hasPacman.trim() : "")) isArch = true;
                }

                String installCmd;
                if (isDebian) {
                    handler.post(() -> callback.onProgress("Debian-family distro — installing phoc, seatd, elogind...", 40));
                    installCmd = "chroot " + basePath + " sh -c 'apt-get update -qq && DEBIAN_FRONTEND=noninteractive apt-get install -y -qq phoc seatd elogind 2>&1 | tail -5'";
                } else if (isArch) {
                    handler.post(() -> callback.onProgress("Arch-family distro — installing phoc, seatd, elogind...", 40));
                    installCmd = "chroot " + basePath + " sh -c 'pacman -Sy --noconfirm phoc seatd elogind 2>&1 | tail -5'";
                } else {
                    // Try both
                    handler.post(() -> callback.onProgress("Unknown distro — trying apt-get...", 40));
                    String tryApt = runBridgeCommandWithOutput("chroot " + basePath +
                        " sh -c 'apt-get update -qq && DEBIAN_FRONTEND=noninteractive apt-get install -y -qq phoc seatd elogind 2>&1 | tail -3'");
                    if (tryApt != null && (tryApt.contains("phoc") || tryApt.contains("installed"))) {
                        installCmd = "echo 'done via apt'";
                    } else {
                        handler.post(() -> callback.onProgress("Trying pacman...", 45));
                        installCmd = "chroot " + basePath + " sh -c 'pacman -Sy --noconfirm phoc seatd elogind 2>&1 | tail -3'";
                    }
                }

                if (installCmd != null && !installCmd.isEmpty()) {
                    handler.post(() -> callback.onProgress("Installing packages (this may take a while)...", 50));
                    String result = runBridgeCommandWithOutput(installCmd);
                    Log.d("SetupManager", "Package install result: " +
                        (result != null ? result.substring(0, Math.min(300, result.length())) : "null"));
                }

                // ── Step 3: Create config directories ──
                handler.post(() -> callback.onProgress("Configuring display stack...", 75));
                runBridgeCommand("mkdir -p " + basePath + "/etc/phosh");
                String phocIni = basePath + "/etc/phosh/phoc.ini";
                runBridgeCommand("echo '[core]' > " + phocIni);
                runBridgeCommand("echo 'scale-factor=1' >> " + phocIni);

                // ── Step 4: Verify ──
                handler.post(() -> callback.onProgress("Verifying installation...", 90));
                DisplayHealthResult finalCheck = checkDisplayHealth(distroName);

                if (finalCheck.allPresent()) {
                    handler.post(() -> {
                        callback.onProgress("Display stack ready!", 100);
                        callback.onComplete(true, "All 5 display components installed. You can now connect.");
                    });
                } else {
                    List<String> remaining = finalCheck.getMissingList();
                    StringBuilder sb = new StringBuilder("Setup finished. Still missing:\n");
                    for (String m : remaining) sb.append("• ").append(m).append("\n");
                    sb.append("The distro may not have phoc/seatd in its repositories. Try installing manually:\n");
                    if (isDebian) sb.append("  apt-get install phoc seatd elogind");
                    else if (isArch) sb.append("  pacman -S phoc seatd elogind");
                    callback.onComplete(false, sb.toString());
                }

            } catch (Exception e) {
                Log.e("SetupManager", "Display setup failed", e);
                handler.post(() -> callback.onComplete(false, "Setup error: " + e.getMessage()));
            }
        }).start();
    }

    /**
     * Run a command via the bridge and return its stdout.
     */
    private String runBridgeCommandWithOutput(String cmd) {
        try {
            String safe = cmd.replace("'", "'\\''");
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c",
                "echo '" + safe + "' | nc 127.0.0.1 30000"});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            StringBuilder out = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) out.append(line).append("\n");
            p.waitFor(30, TimeUnit.SECONDS);
            return out.toString().trim();
        } catch (Exception e) { return null; }
    }

    private boolean runCommand(String cmd) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c", cmd});
            return p.waitFor(30, TimeUnit.SECONDS) && p.exitValue() == 0;
        } catch (Exception e) { return false; }
    }

    public boolean runBridgeCommand(String cmd) {
        try {
            // Escape single quotes for shell safety (distro names could contain them)
            String safeCmd = cmd.replace("'", "'\\''");
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c", "echo '" + safeCmd + "' | nc 127.0.0.1 30000"});
            return p.waitFor(30, TimeUnit.SECONDS) && p.exitValue() == 0;
        } catch (Exception e) {
            Log.w("SetupManager", "runBridgeCommand failed: " + cmd, e);
            return false;
        }
    }

    /**
     * Deploy a bundled raw resource into the rootfs via the bridge.
     * Writes the resource to internal storage first, then cats it across.
     */
    private boolean deployRawResource(int rawResId, String destPath) {
        if (context == null) return false;
        try {
            // 1. Write raw resource to a temporary file in internal storage
            java.io.InputStream is = context.getResources().openRawResource(rawResId);
            File tmpFile = new File(context.getFilesDir(), "halium_" + rawResId);
            FileOutputStream os = new FileOutputStream(tmpFile);
            byte[] buf = new byte[8192];
            int read;
            while ((read = is.read(buf)) != -1) os.write(buf, 0, read);
            os.close(); is.close();

            // 2. Cat the file across the bridge to the destination
            String localPath = tmpFile.getAbsolutePath();
            runBridgeCommand("mkdir -p $(dirname " + destPath + ")");
            boolean ok = runBridgeCommand("cat " + localPath + " > " + destPath);
            tmpFile.delete();
            return ok;
        } catch (Exception e) {
            Log.w("SetupManager", "deployRawResource failed: resId=" + rawResId + " → " + destPath, e);
            return false;
        }
    }
}