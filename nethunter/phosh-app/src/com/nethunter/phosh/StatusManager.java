package com.nethunter.phosh;

import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;

/**
 * Reads system status: chroot state, namespace, boot mode, disk space.
 * Distro-aware via DistroManager.
 */
public class StatusManager {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private DistroManager distroManager;
    private DistroManager.DistroConfig currentDistro;

    public void setDistroManager(DistroManager dm) {
        this.distroManager = dm;
        this.currentDistro = dm.getActiveDistro();
    }

    public void setCurrentDistro(String name) {
        if (distroManager != null) {
            this.currentDistro = distroManager.getDistro(name);
        }
    }

    private String getChrootPath() {
        if (currentDistro != null) {
            return currentDistro.getAbsolutePath();
        }
        return "/data/local/nhsystem/kali-arm64";
    }

    private String getPidFilePath() {
        if (currentDistro != null) {
            return currentDistro.getPidFile();
        }
        return "/data/local/tmp/nethunter-kali.pid";
    }

    private String getMountCheckPath() {
        return getMountCheckPath(currentDistro);
    }

    private String getMountCheckPath(DistroManager.DistroConfig distro) {
        if (distro != null && distro.isOfficialMode()) {
            if ("kali".equals(distro.name)) {
                return "/data/local/nhsystem/kalifs";
            }
            return distro.getAbsolutePath();
        }
        if (distroManager != null && distroManager.isHybridOSMode()) {
            return "/data/rootfs";
        }
        return "/data/local/nhsystem/kalifs";
    }

    public static class Status {
        public boolean chrootInstalled;
        public boolean chrootMounted;
        public boolean namespaceRunning;
        public String bootMode;
        public String chrootVersion;
        public String diskSpace;
        public String distroName;
        public boolean hybridOSMode;
    }

    public interface Callback {
        void onStatusReady(Status status);
    }

    public void refresh(Callback callback) {
        new Thread(() -> {
            Status s = new Status();
            String chrootPath = getChrootPath();
            String shellName = currentDistro != null
                    ? new File(currentDistro.shell).getName() : "bash";

            s.distroName = currentDistro != null ? currentDistro.name : "kali";
            s.hybridOSMode = distroManager != null && distroManager.isHybridOSMode();

            s.chrootInstalled = existsViaBridge(chrootPath + "/bin/" + shellName)
                    || existsViaBridge(chrootPath + "/usr/bin/env");
            s.chrootMounted = isMounted();
            s.namespaceRunning = isNamespaceRunning();
            s.bootMode = getProp("persist.debug.nethunter.boot_mode");
            if (s.bootMode.isEmpty()) s.bootMode = "android";
            s.chrootVersion = readChrootVersion(chrootPath);
            s.diskSpace = getDataFreeSpace();
            handler.post(() -> callback.onStatusReady(s));
        }).start();
    }

    private boolean isMounted() {
        return isMounted(currentDistro);
    }

    private boolean isMounted(DistroManager.DistroConfig distro) {
        try {
            String mountPath = getMountCheckPath(distro);
            // Use bridge for mount check (app process may lack permissions)
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c",
                    "echo 'mount | grep \"" + mountPath + " \"' | nc 127.0.0.1 " + BRIDGE_PORT});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line = r.readLine();
            p.waitFor();
            return line != null && !line.isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isNamespaceRunning() {
        return isNamespaceRunning(currentDistro);
    }

    private boolean isNamespaceRunning(DistroManager.DistroConfig distro) {
        try {
            String pidFile = distro != null ? distro.getPidFile()
                    : "/data/local/tmp/nethunter-kali.pid";
            String content = readFileViaBridge(pidFile);
            if (content == null || content.trim().isEmpty()) return false;
            String pidStr = content.trim().split("\n")[0].trim();
            return existsViaBridge("/proc/" + pidStr);
        } catch (Exception e) {
            return false;
        }
    }

    private String readChrootVersion(String chrootPath) {
        try {
            String content = readFileViaBridge(chrootPath + "/etc/os-release");
            if (content == null) return "";
            for (String line : content.split("\n")) {
                if (line.startsWith("VERSION=")) {
                    return line.substring(8).replace("\"", "");
                }
                if (line.startsWith("PRETTY_NAME=")) {
                    return line.substring(12).replace("\"", "");
                }
            }
        } catch (Exception e) { /* ignore */ }
        return "";
    }

    /**
     * Refresh status for a specific distro config (used by per-card UI).
     * Thread-safe: uses only local variables, no shared mutable state.
     */
    public void refreshForDistro(DistroManager.DistroConfig distro, Callback callback) {
        new Thread(() -> {
            Status s = new Status();
            String chrootPath = distro.getAbsolutePath();
            String shellName = new java.io.File(distro.shell).getName();

            s.distroName = distro.name;
            s.hybridOSMode = distroManager != null && distroManager.isHybridOSMode();

            s.chrootInstalled = existsViaBridge(chrootPath + "/bin/" + shellName)
                    || existsViaBridge(chrootPath + "/usr/bin/env");
            s.chrootMounted = isMounted(distro);
            s.namespaceRunning = isNamespaceRunning(distro);
            s.bootMode = getProp("persist.debug.nethunter.boot_mode");
            if (s.bootMode.isEmpty()) s.bootMode = "android";
            s.chrootVersion = readChrootVersion(chrootPath);
            s.diskSpace = getDataFreeSpace();

            handler.post(() -> callback.onStatusReady(s));
        }).start();
    }

    /** Static helper for global disk space (no instance needed). */
    public static String getDataFreeSpaceStatic() {
        try {
            android.os.StatFs stat = new android.os.StatFs("/data");
            long free = stat.getAvailableBytes();
            if (free > 1_000_000_000L) {
                return String.format("%.1f GB free", free / 1_000_000_000.0);
            } else {
                return String.format("%.0f MB free", free / 1_000_000.0);
            }
        } catch (Exception e) {
            return "Unknown";
        }
    }

    private String getDataFreeSpace() {
        try {
            StatFs stat = new StatFs("/data");
            long free = stat.getAvailableBytes();
            if (free > 1_000_000_000L) {
                return String.format("%.1f GB free", free / 1_000_000_000.0);
            } else {
                return String.format("%.0f MB free", free / 1_000_000.0);
            }
        } catch (Exception e) {
            return "Unknown";
        }
    }

    static String getProp(String key) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"getprop", key});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String val = r.readLine();
            p.waitFor();
            return val != null ? val.trim() : "";
        } catch (Exception e) {
            return "";
        }
    }

    private static final String BRIDGE_PORT = "30000";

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

    private String readFileViaBridge(String path) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c",
                    "echo 'cat " + path + "' | nc 127.0.0.1 " + BRIDGE_PORT});
            BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append("\n");
            }
            p.waitFor();
            String result = sb.toString().trim();
            if (result.contains("No such file") || result.contains("can't open") || result.isEmpty()) {
                return null;
            }
            return result;
        } catch (Exception e) {
            return null;
        }
    }
}
