package com.nethunter.phosh;

import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads system status: chroot state, namespace, boot mode, disk space.
 * Distro-aware via DistroManager.
 */
public class StatusManager {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private DistroManager distroManager;
    private DistroManager.DistroConfig currentDistro;
    private static final String BRIDGE_PORT = "30000";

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
        if (currentDistro != null && currentDistro.isOfficialMode()) {
            if ("kali".equals(currentDistro.name)) {
                return "/data/local/nhsystem/kalifs";
            }
            return currentDistro.getAbsolutePath();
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
        public boolean isHaliumTarget;
        public String bootMode;
        public String chrootVersion;
        public String diskSpace;
        public String distroName;
        public boolean hybridOSMode;
        public String uptime;
    }

    public interface Callback {
        void onStatusReady(Status status);
    }

    public void refresh(Callback callback) {
        new Thread(() -> {
            Status s = new Status();
            
            // Standardized Detection (from Details Page logic)
            boolean isHaliumTarget = currentDistro != null && currentDistro.isHalium();
            String activeTarget = isHaliumTarget ? null : getActiveSymlinkTargetSync();
            boolean isRootfsMounted = isHaliumTarget ? false : isRootfsMounted();

            String verifiedRunning = null;
            if (!isHaliumTarget && isRootfsMounted && activeTarget != null) {
                verifiedRunning = activeTarget;
            } else if (!isHaliumTarget) {
                // Check all distros via process root fallback
                if (distroManager != null) {
                    for (DistroManager.DistroConfig d : distroManager.getInstalledDistros()) {
                        if (isNamespaceRunningStatic(d.name)) {
                            verifiedRunning = d.name;
                            break;
                        }
                    }
                }
            }

            if (verifiedRunning != null) {
                setCurrentDistro(verifiedRunning);
                s.namespaceRunning = true;
            } else {
                s.namespaceRunning = false;
            }
            s.isHaliumTarget = isHaliumTarget;

            String chrootPath = getChrootPath();
            String shellName = currentDistro != null
                    ? new File(currentDistro.shell).getName() : "bash";

            s.distroName = currentDistro != null ? currentDistro.name : "kali";
            s.hybridOSMode = distroManager != null && distroManager.isHybridOSMode();

            s.chrootInstalled = isRootfsInstalled(chrootPath);
            s.chrootMounted = isRootfsMounted();
            s.bootMode = getProp("persist.debug.nethunter.boot_mode");
            if (s.bootMode.isEmpty()) s.bootMode = "android";
            s.chrootVersion = readChrootVersion(chrootPath);
            s.diskSpace = getDataFreeSpace();
            s.uptime = getUptime();
            handler.post(() -> callback.onStatusReady(s));
        }).start();
    }

    public String getRunningDistroSync() {
        String name = getActiveSymlinkTargetSync();
        if (name != null && isRootfsMounted()) return name;
        return detectRunningDistroName();
    }

    private String getActiveSymlinkTargetSync() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c",
                    "echo 'readlink /data/.stowaway/active' | nc 127.0.0.1 " + BRIDGE_PORT});
            BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line = reader.readLine();
            p.waitFor();
            if (line != null && !line.isEmpty()) {
                String target = line.trim();
                if (target.contains("/")) {
                    target = target.substring(target.lastIndexOf('/') + 1);
                }
                return DistroManager.normalizeDistroName(target);
            }
        } catch (Exception ignored) {}
        return null;
    }

    private String detectRunningDistroViaMount() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c",
                    "echo 'MOUNT_START'; mount | grep /data/rootfs; echo 'LINK_START'; readlink /data/.stowaway/active; echo 'END'"});
            BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line;
            String mountInfo = null;
            String activeLink = null;
            boolean inMount = false, inLink = false;

            while ((line = reader.readLine()) != null) {
                if (line.equals("MOUNT_START")) { inMount = true; continue; }
                if (line.equals("LINK_START")) { inMount = false; inLink = true; continue; }
                if (line.equals("END")) break;
                if (inMount && line.contains("/data/rootfs")) mountInfo = line;
                if (inLink && !line.isEmpty()) activeLink = line;
            }
            p.waitFor();

            if (mountInfo != null && activeLink != null && !activeLink.isEmpty()) {
                String name = activeLink.trim();
                if (name.contains("/")) name = name.substring(name.lastIndexOf('/') + 1);
                return DistroManager.normalizeDistroName(name);
            }
        } catch (Exception ignored) {}
        return null;
    }

    private String detectRunningDistroName() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c",
                    "echo 'ls /data/local/tmp/nethunter-*.pid' | nc 127.0.0.1 " + BRIDGE_PORT});
            BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.contains("No such file") || line.contains("ls: ")) continue;
                String path = line.trim();
                String pid = readFileViaBridge(path);
                if (pid != null && !pid.trim().isEmpty()) {
                    pid = pid.split("\n")[0].trim();
                    if (existsViaBridge("/proc/" + pid)) {
                        String name = path.substring(path.lastIndexOf("-") + 1, path.lastIndexOf("."));
                        if ("input".equalsIgnoreCase(name)) continue;
                        return DistroManager.normalizeDistroName(name);
                    }
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private String getUptime() {
        if (currentDistro == null) return "0h 0m";
        return getUptimeForDistro(currentDistro.name);
    }

    private String getUptimeForDistro(String distroName) {
        try {
            String pidFile = "/data/local/tmp/nethunter-" + distroName + ".pid";
            String content = readFileViaBridge(pidFile);
            if (content == null || content.trim().isEmpty()) return "0h 0m";
            String pid = content.split("\n")[0].trim();

            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c",
                    "echo 'cat /proc/" + pid + "/stat | cut -d\" \" -f22' | nc 127.0.0.1 " + BRIDGE_PORT});
            BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String ticksStr = reader.readLine();
            p.waitFor();
            if (ticksStr == null || ticksStr.isEmpty()) return "0h 0m";

            Process pSys = Runtime.getRuntime().exec(new String[]{"sh", "-c", "cat /proc/uptime | cut -d\" \" -f1"});
            BufferedReader rSys = new BufferedReader(new InputStreamReader(pSys.getInputStream()));
            String sysUptimeStr = rSys.readLine();
            pSys.waitFor();
            if (sysUptimeStr == null) return "0h 0m";

            long startTicks = Long.parseLong(ticksStr.trim());
            double sysUptimeSec = Double.parseDouble(sysUptimeStr.trim());
            long processStartSec = startTicks / 100;
            long uptimeSec = (long)sysUptimeSec - processStartSec;

            if (uptimeSec < 0) return "0h 0m";

            long hours = uptimeSec / 3600;
            long mins = (uptimeSec % 3600) / 60;
            
            if (hours > 0) return hours + "h " + mins + "m";
            return mins + "m";
        } catch (Exception e) {
            return "0h 0m";
        }
    }

    private boolean isRootfsMounted() {
        try {
            Process p = Runtime.getRuntime().exec(
                    new String[]{"sh", "-c", "mount | grep /data/rootfs"});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line = r.readLine();
            p.waitFor();
            return line != null && !line.isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isNamespaceRunning() {
        if (currentDistro == null) return false;
        return isNamespaceRunningStatic(currentDistro.name);
    }

    public boolean isNamespaceRunningStatic(String distroName) {
        try {
            // 1. Get the claimed PID
            String pidFile = "/data/local/tmp/nethunter-" + distroName + ".pid";
            String content = readFileViaBridge(pidFile);
            if (content == null || content.trim().isEmpty()) return false;
            String pidStr = content.trim().split("\n")[0].trim();

            // 2. VERIFY TRUTH: Does this PID's root actually point to the distro folder?
            // This is the only way to be 100% sure without false positives.
            // We check if 'readlink /proc/[PID]/root' contains the distro name.
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c",
                    "echo 'readlink /proc/" + pidStr + "/root' | nc 127.0.0.1 " + BRIDGE_PORT});
            BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String actualRoot = reader.readLine();
            p.waitFor();

            if (actualRoot != null && !actualRoot.isEmpty()) {
                // The root will be something like "/data/.stowaway/manjaro"
                return actualRoot.contains("/" + distroName);
            }
        } catch (Exception e) {
            return false;
        }
        return false;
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

    public void refreshForDistro(DistroManager.DistroConfig distro, Callback callback) {
        new Thread(() -> {
            Status s = new Status();
            String chrootPath = distro.getAbsolutePath();

            s.distroName = distro.name;
            s.hybridOSMode = distroManager != null && distroManager.isHybridOSMode();
            s.chrootInstalled = isRootfsInstalled(chrootPath);
            s.isHaliumTarget = distro.isHalium();

            // Standardized RUNNING Detection (Exact match with Details Page)
            // Skip for Halium-tagged distros — they boot as switch_root targets,
            // never as live namespaces
            boolean runningViaNamespace = false;
            if (!s.isHaliumTarget) {
                String activeTarget = getActiveSymlinkTargetSync();
                boolean isRootfsMounted = isRootfsMounted();
                runningViaNamespace = isRootfsMounted && (activeTarget != null && activeTarget.equalsIgnoreCase(distro.path));
            }
            s.namespaceRunning = runningViaNamespace;

            if (!s.namespaceRunning && !s.isHaliumTarget) {
                // Process fallback
                s.namespaceRunning = isNamespaceRunningStatic(distro.name);
            }
            s.chrootMounted = s.namespaceRunning; // In HybridOS, running implies mounted

            s.bootMode = getProp("persist.debug.nethunter.boot_mode");
            if (s.bootMode.isEmpty()) s.bootMode = "android";
            s.chrootVersion = readChrootVersion(chrootPath);
            s.diskSpace = getDataFreeSpace();
            s.uptime = getUptimeForDistro(distro.name);

            handler.post(() -> {
                callback.onStatusReady(s);
            });
        }).start();
    }

    public static String getDataFreeSpaceStatic() {
        try {
            android.os.StatFs stat = new android.os.StatFs("/data");
            long free = stat.getAvailableBytes();
            if (free > 1_000_000_000L) {
                return String.format("%.1fGB", free / 1_000_000_000.0);
            } else {
                return String.format("%.0fMB", free / 1_000_000.0);
            }
        } catch (Exception e) {
            return "Unknown";
        }
    }

    public static int getDataUsagePercentStatic() {
        try {
            android.os.StatFs stat = new android.os.StatFs("/data");
            long total = stat.getTotalBytes();
            long available = stat.getAvailableBytes();
            if (total <= 0) return 0;
            return (int) (100 * (total - available) / total);
        } catch (Exception e) {
            return 0;
        }
    }

    public static class Partition {
        public String name;
        public String path;
        Partition(String n, String p) { name=n; path=p; }
    }

    public static List<Partition> getDynamicPartitions() {
        List<Partition> list = new ArrayList<>();
        list.add(new Partition("Data", "/data"));
        list.add(new Partition("System", "/system"));
        list.add(new Partition("SDCard", "/storage/emulated/0"));

        try {
            java.io.BufferedReader br = new java.io.BufferedReader(new java.io.FileReader("/proc/mounts"));
            String line;
            while ((line = br.readLine()) != null) {
                if (line.contains("/storage/") && !line.contains("/emulated") && !line.contains("/self/")) {
                    String[] parts = line.split(" ");
                    String path = parts[1];
                    String name = new File(path).getName();
                    list.add(new Partition("Ext: " + name, path));
                }
            }
            br.close();
        } catch (Exception e) {}
        return list;
    }

    public static int getUsagePercentForPath(String path) {
        try {
            android.os.StatFs stat = new android.os.StatFs(path);
            long total = stat.getTotalBytes();
            long available = stat.getAvailableBytes();
            if (total <= 0) return 0;
            return (int) (100 * (total - available) / total);
        } catch (Exception e) {
            return 0;
        }
    }

    public static int getRealCpuUsage() {
        try {
            java.io.RandomAccessFile reader = new java.io.RandomAccessFile("/proc/stat", "r");
            String load = reader.readLine();
            String[] toks = load.split(" +");
            long idle1 = Long.parseLong(toks[4]);
            long cpu1 = Long.parseLong(toks[1]) + Long.parseLong(toks[2]) + Long.parseLong(toks[3]) + Long.parseLong(toks[5]) + Long.parseLong(toks[6]) + Long.parseLong(toks[7]);
            try { Thread.sleep(360); } catch (Exception e) {}
            reader.seek(0);
            load = reader.readLine();
            reader.close();
            toks = load.split(" +");
            long idle2 = Long.parseLong(toks[4]);
            long cpu2 = Long.parseLong(toks[1]) + Long.parseLong(toks[2]) + Long.parseLong(toks[3]) + Long.parseLong(toks[5]) + Long.parseLong(toks[6]) + Long.parseLong(toks[7]);
            return (int) (100 * (cpu2 - cpu1) / ((cpu2 + idle2) - (cpu1 + idle1)));
        } catch (Exception e) {
            return 0;
        }
    }

    public static List<Integer> getPerCoreUsage() {
        List<Integer> usages = new ArrayList<>();
        try {
            java.io.RandomAccessFile reader = new java.io.RandomAccessFile("/proc/stat", "r");
            reader.readLine(); 
            String line;
            while ((line = reader.readLine()) != null && line.startsWith("cpu")) {
                String[] toks = line.split(" +");
                long idle = Long.parseLong(toks[4]);
                long total = 0;
                for (int i = 1; i < toks.length; i++) total += Long.parseLong(toks[i]);
                usages.add((int)(100 * (total - idle) / total) % 100);
            }
            reader.close();
        } catch (Exception e) {}
        return usages;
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

    private boolean isRootfsInstalled(String path) {
        try {
            String check = "{ [ -f " + path + "/bin/sh ] || [ -f " + path + "/usr/bin/env ]; } " +
                           "&& [ -d " + path + "/etc ] && echo ROOTFS_OK";
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c",
                    "echo '" + check + "' | nc 127.0.0.1 " + BRIDGE_PORT});
            BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String output = reader.readLine();
            p.waitFor();
            return output != null && output.trim().equals("ROOTFS_OK");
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
