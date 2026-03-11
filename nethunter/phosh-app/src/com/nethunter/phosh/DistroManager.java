package com.nethunter.phosh;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Manages the distros.conf registry at /data/.stowaway/distros.conf.
 * The phosh-app is the single source of truth for this file — it creates,
 * updates, and populates it. Shell scripts only read from it.
 *
 * Two modes:
 * - HybridOS mode: distros.conf exists → multi-distro support
 * - Official NetHunter mode: no distros.conf → standard Kali paths
 */
public class DistroManager {
    private static final String HYBRIDOS_BASE = "/data/.stowaway";
    private static final String DISTROS_CONF = HYBRIDOS_BASE + "/distros.conf";
    private static final String OFFICIAL_NH_BASE = "/data/local/nhsystem";
    private static final String BRIDGE_PORT = "30000";

    private final Map<String, DistroConfig> distros = new LinkedHashMap<>();
    private String activeDistro = "kali";
    private boolean hybridOSMode = false;

    /** Distro configuration model */
    public static class DistroConfig {
        public String name;
        public String type;           // "directory" or "image"
        public String path;           // relative to /data/.stowaway/ (hybridos mode)
        public String arch = "arm64";
        public String shell = "/bin/bash";
        public String init = "/usr/local/sbin/nethunter-init";
        public String hostname;
        public String status = "available"; // available | installed | downloading
        public String url;
        public String archiveFormat = "tar.xz";
        public String mode = "hybridos";    // "official" or "hybridos" (per-distro)
        public String officialPath = "";    // absolute official path (empty = hybridos-only)

        /** Get absolute path to rootfs based on install mode */
        public String getAbsolutePath() {
            if ("official".equals(mode) && !officialPath.isEmpty()) {
                return officialPath;
            }
            return HYBRIDOS_BASE + "/" + path;
        }

        /** Check if this distro has an official location option */
        public boolean hasOfficialPath() {
            return officialPath != null && !officialPath.isEmpty();
        }

        /** Check if installed at the official location */
        public boolean isOfficialMode() {
            return "official".equals(mode);
        }

        /** Get the PID file path for this distro */
        public String getPidFile() {
            return "/data/local/tmp/nethunter-" + name + ".pid";
        }

        /** Get the archive file path for this distro */
        public String getArchivePath() {
            return "/data/local/nh_install/" + name + "-rootfs." + archiveFormat;
        }

        /** Format as INI section */
        public String toIniSection() {
            StringBuilder sb = new StringBuilder();
            sb.append("[").append(name).append("]\n");
            sb.append("type=").append(type).append("\n");
            sb.append("path=").append(path).append("\n");
            sb.append("arch=").append(arch).append("\n");
            sb.append("shell=").append(shell).append("\n");
            sb.append("init=").append(init).append("\n");
            sb.append("hostname=").append(hostname).append("\n");
            sb.append("status=").append(status).append("\n");
            if (url != null && !url.isEmpty()) {
                sb.append("url=").append(url).append("\n");
            }
            sb.append("archive_format=").append(archiveFormat).append("\n");
            sb.append("mode=").append(mode).append("\n");
            if (officialPath != null && !officialPath.isEmpty()) {
                sb.append("official_path=").append(officialPath).append("\n");
            }
            return sb.toString();
        }
    }

    /** Load distros from distros.conf, or create default if missing */
    public void load() {
        distros.clear();

        // Read distros.conf via bridge (root) since SELinux blocks direct file access
        String confContent = readFileViaBridge(DISTROS_CONF);

        if (confContent != null && !confContent.isEmpty()) {
            hybridOSMode = true;
            parseConfFromString(confContent);
            detectActive();
        } else {
            hybridOSMode = false;
            // Official NH mode — synthesize a single Kali entry
            DistroConfig kali = new DistroConfig();
            kali.name = "kali";
            kali.type = "directory";
            kali.path = "kali-arm64";
            kali.hostname = "kali";
            kali.status = "installed";
            kali.url = "https://kali.download/nethunter-images/current/rootfs";
            distros.put("kali", kali);
            activeDistro = "kali";
        }
    }

    /** Initialize HybridOS mode — create distros.conf with default distro catalog */
    public boolean initializeHybridOS() {
        try {
            // Create directory via bridge (needs root)
            runBridgeCommand("mkdir -p " + HYBRIDOS_BASE);

            // Build default config
            List<DistroConfig> defaults = getDefaultDistros();

            // Check which ones are already installed via bridge (SELinux blocks direct access)
            for (DistroConfig d : defaults) {
                if (existsViaBridge(d.getAbsolutePath())) {
                    d.status = "installed";
                }
                // Also check the alternate path if distro has an official location
                if (!"installed".equals(d.status) && d.hasOfficialPath()) {
                    if (existsViaBridge(d.officialPath)) {
                        d.status = "installed";
                        d.mode = "official";
                    }
                    if (existsViaBridge(HYBRIDOS_BASE + "/" + d.path)) {
                        d.status = "installed";
                        d.mode = "hybridos";
                    }
                }
            }

            // Write config via bridge
            StringBuilder conf = new StringBuilder();
            conf.append("# HybridOS Distro Registry\n");
            conf.append("# Managed by phosh-app — do not edit manually\n\n");
            for (DistroConfig d : defaults) {
                conf.append(d.toIniSection()).append("\n");
            }

            // Write via bridge for root access
            String escaped = conf.toString().replace("'", "'\\''");
            runBridgeCommand("echo '" + escaped + "' > " + DISTROS_CONF);

            hybridOSMode = true;
            load();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Get all configured distros */
    public List<DistroConfig> getAllDistros() {
        return new ArrayList<>(distros.values());
    }

    /** Get only installed distros */
    public List<DistroConfig> getInstalledDistros() {
        List<DistroConfig> result = new ArrayList<>();
        for (DistroConfig d : distros.values()) {
            if ("installed".equals(d.status)) {
                result.add(d);
            }
        }
        return result;
    }

    /** Get a specific distro by name */
    public DistroConfig getDistro(String name) {
        return distros.get(name);
    }

    /** Get the active distro config */
    public DistroConfig getActiveDistro() {
        DistroConfig active = distros.get(activeDistro);
        if (active == null && !distros.isEmpty()) {
            active = distros.values().iterator().next();
        }
        return active;
    }

    /** Get active distro name */
    public String getActiveDistroName() {
        return activeDistro;
    }

    /** Set the active distro (updates symlink) */
    public void setActiveDistro(String name) {
        if (!distros.containsKey(name)) return;
        activeDistro = name;
        DistroConfig d = distros.get(name);
        runBridgeCommand("ln -sfn " + d.path + " " + HYBRIDOS_BASE + "/active");
    }

    /** Update a distro's status in distros.conf */
    public void updateDistroStatus(String name, String newStatus) {
        DistroConfig d = distros.get(name);
        if (d == null) return;
        d.status = newStatus;
        saveConf();
    }

    /** Check if we're in HybridOS mode (distros.conf exists) */
    public boolean isHybridOSMode() {
        return hybridOSMode;
    }

    /** Set a distro's install mode (official or hybridos) — used at install time */
    public void setDistroMode(String name, String mode) {
        DistroConfig d = distros.get(name);
        if (d == null) return;
        if ("official".equals(mode) && d.hasOfficialPath()) {
            d.mode = "official";
        } else {
            d.mode = "hybridos";
        }
        saveConf();
    }

    /** Get distro names as string array (for Spinner adapter) */
    public String[] getDistroNames() {
        return distros.keySet().toArray(new String[0]);
    }

    /** Get display names (name + mode + status) for Spinner */
    public String[] getDistroDisplayNames() {
        List<String> names = new ArrayList<>();
        for (DistroConfig d : distros.values()) {
            String label = d.name;
            if (d.isOfficialMode()) {
                label += " [Official]";
            }
            if ("installed".equals(d.status)) {
                label += " ✓";
            }
            if (d.name.equals(activeDistro)) {
                label += " ★";
            }
            names.add(label);
        }
        return names.toArray(new String[0]);
    }

    // ═══════════════════════════════════════════
    // Private helpers
    // ═══════════════════════════════════════════

    private void parseConfFromString(String content) {
        try {
            String[] lines = content.split("\n");
            DistroConfig current = null;

            for (String line : lines) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;

                if (line.startsWith("[") && line.endsWith("]")) {
                    current = new DistroConfig();
                    current.name = line.substring(1, line.length() - 1);
                    distros.put(current.name, current);
                } else if (current != null && line.contains("=")) {
                    int eq = line.indexOf('=');
                    String key = line.substring(0, eq).trim();
                    String value = line.substring(eq + 1).trim();
                    applyConfigValue(current, key, value);
                }
            }
        } catch (Exception e) {
            // Fall through — distros map may be partial
        }
    }

    private void applyConfigValue(DistroConfig d, String key, String value) {
        switch (key) {
            case "type": d.type = value; break;
            case "path": d.path = value; break;
            case "arch": d.arch = value; break;
            case "shell": d.shell = value; break;
            case "init": d.init = value; break;
            case "hostname": d.hostname = value; break;
            case "status": d.status = value; break;
            case "url": d.url = value; break;
            case "archive_format": d.archiveFormat = value; break;
            case "mode": d.mode = value; break;
            case "official_path": d.officialPath = value; break;
        }
    }

    private void detectActive() {
        // Check the active symlink via bridge
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c",
                    "echo 'readlink " + HYBRIDOS_BASE + "/active' | nc 127.0.0.1 " + BRIDGE_PORT});
            BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String target = reader.readLine();
            p.waitFor();
            if (target != null && !target.trim().isEmpty() && !target.contains("No such file")) {
                String name = target.trim().replaceAll("-arm64$", "").replaceAll("-armhf$", "");
                if (distros.containsKey(name)) {
                    activeDistro = name;
                    return;
                }
            }
        } catch (Exception e) { /* fall through */ }

        // Fallback: first installed distro
        for (DistroConfig d : distros.values()) {
            if ("installed".equals(d.status)) {
                activeDistro = d.name;
                return;
            }
        }

        // Default
        if (!distros.isEmpty()) {
            activeDistro = distros.keySet().iterator().next();
        }
    }

    private void saveConf() {
        try {
            StringBuilder conf = new StringBuilder();
            conf.append("# HybridOS Distro Registry\n");
            conf.append("# Managed by phosh-app — do not edit manually\n\n");
            for (DistroConfig d : distros.values()) {
                conf.append(d.toIniSection()).append("\n");
            }

            String escaped = conf.toString().replace("'", "'\\''");
            runBridgeCommand("echo '" + escaped + "' > " + DISTROS_CONF);
        } catch (Exception e) {
            // Best effort
        }
    }

    private void runBridgeCommand(String cmd) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c",
                    "echo '" + cmd + "' | nc 127.0.0.1 " + BRIDGE_PORT});
            p.waitFor();
        } catch (Exception e) { /* ignore */ }
    }

    /** Read a file via the bridge (root access bypasses SELinux) */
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
            // If file doesn't exist, cat will output an error — detect that
            if (result.contains("No such file") || result.contains("can't open")) {
                return null;
            }
            return result;
        } catch (Exception e) {
            return null;
        }
    }

    /** Check if a path exists via bridge (root access) */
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

    /** Default distro catalog — Category A (tarball) + Category B (image) */
    private List<DistroConfig> getDefaultDistros() {
        List<DistroConfig> list = new ArrayList<>();

        // Distros with official Android locations (default to hybridos, user chooses at install)
        list.add(makeDistro("kali", "directory", "kali-arm64", "kali",
                "https://kali.download/nethunter-images/current/rootfs", "tar.xz",
                "hybridos", "/data/local/nhsystem/kali-arm64"));
        list.add(makeDistro("sailfish", "directory", "sailfishos-arm64", "sailfishos",
                "local", "tar.bz2",
                "hybridos", "/data/.stowaway/sailfishos-arm64"));

        // Pure HybridOS distros (no official Android location)
        list.add(makeDistro("arch", "directory", "arch-arm64", "archlinux",
                "http://os.archlinuxarm.org/os/ArchLinuxARM-aarch64-latest.tar.gz", "tar.gz",
                "hybridos", ""));
        list.add(makeDistro("alpine", "directory", "alpine-arm64", "alpine",
                "https://dl-cdn.alpinelinux.org/alpine/latest-stable/releases/aarch64/alpine-minirootfs-3.21.3-aarch64.tar.gz", "tar.gz",
                "hybridos", ""));
        list.add(makeDistro("debian", "directory", "debian-arm64", "debian",
                "https://deb.debian.org/debian", "debootstrap",
                "hybridos", ""));
        list.add(makeDistro("ubuntu", "directory", "ubuntu-arm64", "ubuntu",
                "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04-base-arm64.tar.gz", "tar.gz",
                "hybridos", ""));
        list.add(makeDistro("fedora", "directory", "fedora-arm64", "fedora",
                "https://dl.fedoraproject.org/pub/fedora/linux/releases/41/Container/aarch64/images/", "tar.xz",
                "hybridos", ""));
        list.add(makeDistro("manjaro", "directory", "manjaro-arm64", "manjaro",
                "https://github.com/manjaro-arm/rootfs/releases", "tar.gz",
                "hybridos", ""));
        list.add(makeDistro("opensuse", "directory", "opensuse-arm64", "opensuse",
                "https://download.opensuse.org/ports/aarch64/tumbleweed/appliances/", "tar.xz",
                "hybridos", ""));
        list.add(makeDistro("void", "directory", "void-arm64", "void",
                "https://repo-default.voidlinux.org/live/current/", "tar.xz",
                "hybridos", ""));
        list.add(makeDistro("gentoo", "directory", "gentoo-arm64", "gentoo",
                "https://distfiles.gentoo.org/releases/arm64/autobuilds/", "tar.xz",
                "hybridos", ""));
        list.add(makeDistro("nixos", "directory", "nixos-arm64", "nixos",
                "local", "tar.xz",
                "hybridos", ""));

        // Category B — Halium-based (official at /data/.stowaways/{name}, default hybridos)
        list.add(makeDistro("ubuntu-touch", "image", "ubuntu-touch.img", "ubuntu-touch",
                "local", "img",
                "hybridos", "/data/.stowaways/ubuntu-touch"));
        list.add(makeDistro("droidian", "image", "droidian.img", "droidian",
                "https://github.com/droidian/rootfs-templates/releases", "img",
                "hybridos", "/data/.stowaways/droidian"));
        list.add(makeDistro("mobian", "image", "mobian.img", "mobian",
                "https://images.mobian.org/", "img",
                "hybridos", "/data/.stowaways/mobian"));

        return list;
    }

    private DistroConfig makeDistro(String name, String type, String path,
                                     String hostname, String url, String archiveFormat,
                                     String mode, String officialPath) {
        DistroConfig d = new DistroConfig();
        d.name = name;
        d.type = type;
        d.path = path;
        d.hostname = hostname;
        d.url = url;
        d.archiveFormat = archiveFormat;
        d.mode = mode;
        d.officialPath = officialPath;
        d.status = "available";

        // Alpine uses /bin/sh, not /bin/bash
        if ("alpine".equals(name)) {
            d.shell = "/bin/sh";
        }
        // Halium and SailfishOS use /sbin/init
        if ("sailfish".equals(name) || "ubuntu-touch".equals(name)
                || "droidian".equals(name) || "mobian".equals(name)) {
            d.init = "/sbin/init";
        }

        return d;
    }
}
