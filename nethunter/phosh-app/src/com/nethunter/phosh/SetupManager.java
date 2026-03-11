package com.nethunter.phosh;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;

/**
 * Manages chroot setup: detection, download, extraction, deletion.
 * Distro-aware via DistroManager — supports multiple distros.
 */
public class SetupManager {
    private static final String BRIDGE_PORT = "30000";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private DistroManager distroManager;
    private DistroManager.DistroConfig currentDistro;
    private HybrisLibraryManager hybrisManager;

    public void setDistroManager(DistroManager dm) {
        this.distroManager = dm;
        this.currentDistro = dm.getActiveDistro();
    }

    public void setContext(Context context) {
        this.hybrisManager = new HybrisLibraryManager(context);
    }

    public void setCurrentDistro(String name) {
        if (distroManager != null) {
            this.currentDistro = distroManager.getDistro(name);
        }
    }

    private String getChrootPath() {
        if (currentDistro != null && distroManager.isHybridOSMode()) {
            return currentDistro.getAbsolutePath();
        }
        return "/data/local/nhsystem/kali-arm64";
    }

    private String getArchivePath() {
        if (currentDistro != null && distroManager.isHybridOSMode()) {
            return currentDistro.getArchivePath();
        }
        return "/data/local/nh_install/kalifs.tar.xz";
    }

    private String getShellBinary() {
        if (currentDistro != null) {
            return currentDistro.shell;
        }
        return "/bin/bash";
    }

    private String getDistroFlag() {
        if (currentDistro != null && distroManager.isHybridOSMode()) {
            return " --distro " + currentDistro.name;
        }
        return "";
    }

    public enum State {
        NOT_INSTALLED,
        ARCHIVE_PRESENT,
        INSTALLED
    }

    public interface ProgressCallback {
        void onProgress(String message, int percent);
        void onComplete(boolean success, String message);
    }

    public State checkState() {
        String chrootPath = getChrootPath();
        String shellName = new File(getShellBinary()).getName();
        if (existsViaBridge(chrootPath + "/bin/" + shellName)) return State.INSTALLED;
        if (existsViaBridge(getArchivePath())) return State.ARCHIVE_PRESENT;
        return State.NOT_INSTALLED;
    }

    public String getArchiveSize() {
        String sizeStr = readViaBridge("stat -c %s " + getArchivePath());
        if (sizeStr == null) return "";
        try {
            long size = Long.parseLong(sizeStr.trim());
            if (size > 1_000_000_000L) {
                return String.format("%.1f GB", size / 1_000_000_000.0);
            }
            return String.format("%.0f MB", size / 1_000_000.0);
        } catch (NumberFormatException e) {
            return "";
        }
    }

    public void download(String type, ProgressCallback callback) {
        new Thread(() -> {
            String distroName = currentDistro != null ? currentDistro.name : "kali";
            try {
                postProgress(callback, "[" + distroName + "] Starting download (" + type + ")…", 0);

                // Update status to downloading
                if (distroManager != null && distroManager.isHybridOSMode()) {
                    distroManager.updateDistroStatus(distroName, "downloading");
                }

                String cmd = "echo 'nethunter-starter" + getDistroFlag()
                        + " bootstrap " + type + "' | nc 127.0.0.1 " + BRIDGE_PORT;
                ProcessBuilder pb = new ProcessBuilder("sh", "-c", cmd);
                pb.redirectErrorStream(true);
                Process p = pb.start();

                BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()));
                String line;
                while ((line = reader.readLine()) != null) {
                    final String msg = line;
                    if (line.contains("%")) {
                        try {
                            String pct = line.replaceAll(".*?(\\d+)%.*", "$1");
                            int percent = Integer.parseInt(pct);
                            postProgress(callback, "[" + distroName + "] Downloading… " + pct + "%", percent);
                        } catch (NumberFormatException e) {
                            postProgress(callback, msg, -1);
                        }
                    } else {
                        postProgress(callback, msg, -1);
                    }
                }

                int exitCode = p.waitFor();
                if (exitCode == 0 && existsViaBridge(getArchivePath())) {
                    postComplete(callback, true, "[" + distroName + "] Download complete (" + getArchiveSize() + ")");
                } else {
                    if (distroManager != null && distroManager.isHybridOSMode()) {
                        distroManager.updateDistroStatus(distroName, "available");
                    }
                    postComplete(callback, false, "[" + distroName + "] Download failed (exit " + exitCode + ")");
                }
            } catch (Exception e) {
                postComplete(callback, false, "[" + distroName + "] Download error: " + e.getMessage());
            }
        }).start();
    }

    public void install(ProgressCallback callback) {
        new Thread(() -> {
            String distroName = currentDistro != null ? currentDistro.name : "kali";
            try {
                if (!existsViaBridge(getArchivePath())) {
                    postComplete(callback, false, "[" + distroName + "] No archive found. Download first.");
                    return;
                }

                postProgress(callback, "[" + distroName + "] Extracting chroot (this takes several minutes)…", 0);

                String cmd = "echo '/system/bin/nethunter-chroot-install" + getDistroFlag()
                        + "' | nc 127.0.0.1 " + BRIDGE_PORT;
                ProcessBuilder pb = new ProcessBuilder("sh", "-c", cmd);
                pb.redirectErrorStream(true);
                Process p = pb.start();

                BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()));
                String line;
                while ((line = reader.readLine()) != null) {
                    postProgress(callback, line, -1);
                }

                int exitCode = p.waitFor();
                String shellName = new File(getShellBinary()).getName();
                if (existsViaBridge(getChrootPath() + "/bin/" + shellName)) {
                    // Detect init system and update distros.conf
                    detectAndSetInit(getChrootPath(), distroName, callback);

                    // Inject bundled hybris libraries into the chroot (skips if chroot has its own)
                    if (hybrisManager != null) {
                        hybrisManager.injectLibraries(getChrootPath(), callback);
                    }

                    if (distroManager != null && distroManager.isHybridOSMode()) {
                        distroManager.updateDistroStatus(distroName, "installed");
                    }
                    postComplete(callback, true, "[" + distroName + "] Chroot installed successfully!");
                } else {
                    postComplete(callback, false, "[" + distroName + "] Installation failed — chroot incomplete");
                }
            } catch (Exception e) {
                postComplete(callback, false, "[" + distroName + "] Install error: " + e.getMessage());
            }
        }).start();
    }

    public void delete(ProgressCallback callback) {
        new Thread(() -> {
            String distroName = currentDistro != null ? currentDistro.name : "kali";
            try {
                postProgress(callback, "[" + distroName + "] Removing chroot…", 0);

                // Stop namespace first
                runCommand("echo 'nethunter-service" + getDistroFlag()
                        + " stop' | nc 127.0.0.1 " + BRIDGE_PORT);
                Thread.sleep(2000);

                // Delete via bridge
                String chrootPath = getChrootPath();
                runCommand("echo 'rm -rf " + chrootPath + "' | nc 127.0.0.1 " + BRIDGE_PORT);
                runCommand("echo 'rm -f " + getArchivePath() + "' | nc 127.0.0.1 " + BRIDGE_PORT);
                Thread.sleep(1000);

                if (!existsViaBridge(chrootPath)) {
                    if (distroManager != null && distroManager.isHybridOSMode()) {
                        distroManager.updateDistroStatus(distroName, "available");
                    }
                    postComplete(callback, true, "[" + distroName + "] Chroot deleted");
                } else {
                    postComplete(callback, false, "[" + distroName + "] Failed to delete chroot");
                }
            } catch (Exception e) {
                postComplete(callback, false, "[" + distroName + "] Delete error: " + e.getMessage());
            }
        }).start();
    }

    private void runCommand(String cmd) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c", cmd});
            p.waitFor();
        } catch (Exception e) { /* ignore */ }
    }

    /**
     * Detect the chroot's init system after installation and update distros.conf.
     * Prefers the distro's native init (systemd, openrc) over our custom nethunter-init.
     */
    private void detectAndSetInit(String chrootPath, String distroName, ProgressCallback callback) {
        String detectedInit;

        if (existsViaBridge(chrootPath + "/sbin/init")) {
            detectedInit = "/sbin/init";
            postProgress(callback, "[" + distroName + "] Detected native init: /sbin/init", -1);
        } else if (existsViaBridge(chrootPath + "/usr/lib/systemd/systemd")) {
            detectedInit = "/usr/lib/systemd/systemd";
            postProgress(callback, "[" + distroName + "] Detected systemd", -1);
        } else if (existsViaBridge(chrootPath + "/usr/local/sbin/nethunter-init")) {
            detectedInit = "/usr/local/sbin/nethunter-init";
            postProgress(callback, "[" + distroName + "] Using custom nethunter-init", -1);
        } else {
            detectedInit = "/bin/bash";
            postProgress(callback, "[" + distroName + "] No init found, falling back to /bin/bash", -1);
        }

        // Update distros.conf via bridge
        if (distroManager != null && distroManager.isHybridOSMode()) {
            String sedCmd = "sed -i '/^\\[" + distroName + "\\]/,/^\\[/{/^init=/d}' /data/.stowaway/distros.conf"
                    + " && sed -i '/^\\[" + distroName + "\\]/a init=" + detectedInit + "' /data/.stowaway/distros.conf";
            runCommand("echo '" + sedCmd + "' | nc 127.0.0.1 " + BRIDGE_PORT);
        }
    }

    private void postProgress(ProgressCallback cb, String msg, int pct) {
        handler.post(() -> cb.onProgress(msg, pct));
    }

    private void postComplete(ProgressCallback cb, boolean ok, String msg) {
        handler.post(() -> cb.onComplete(ok, msg));
    }

    private boolean existsViaBridge(String path) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c",
                    "echo '[ -e " + path + " ] && echo EXISTS' | nc 127.0.0.1 " + BRIDGE_PORT});
            BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String output = reader.readLine();
            p.waitFor();
            return output != null && output.trim().equals("EXISTS");
        } catch (Exception e) {
            return false;
        }
    }

    private String readViaBridge(String command) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c",
                    "echo '" + command + "' | nc 127.0.0.1 " + BRIDGE_PORT});
            BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String output = reader.readLine();
            p.waitFor();
            if (output != null && !output.contains("No such file")) {
                return output.trim();
            }
        } catch (Exception e) { /* ignore */ }
        return null;
    }
}
