package com.nethunter.phosh;

import android.content.Context;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Manages the distros.conf registry with robust local caching and integrity verification.
 */
public class DistroManager {
    private static final String HYBRIDOS_BASE = "/data/.stowaway";
    private static final String DISTROS_CONF_SYSTEM = HYBRIDOS_BASE + "/distros.conf";
    private static final String BRIDGE_PORT = "30000";

    private final Map<String, DistroConfig> distros = new LinkedHashMap<>();
    private String activeDistro = "kali";
    private boolean hybridOSMode = false;
    private Context context;

    public void setContext(Context context) {
        this.context = context;
    }

    public static String normalizeDistroName(String name) {
        if (name == null) return null;
        switch (name.toLowerCase()) {
            case "kali-pro":
            case "kali_native":
            case "kali-native":
                return "kali";
            default:
                return name.toLowerCase();
        }
    }

    /** Distro configuration model */
    public static class DistroConfig {
        public String name;           // ID
        public String displayName;    // Real name
        public String type = "chroot";
        public String path;
        public String arch = "arm64";
        public String shell = "/bin/bash";
        public String init = "/usr/local/sbin/nethunter-init";
        public String hostname;
        public String status = "available";
        public String url;
        public String archiveFormat = "tar.xz";
        public String mode = "hybridos";
        public String officialPath = "";
        public boolean autoBoot = false;

        public String getFriendlyName() {
            return (displayName != null && !displayName.isEmpty()) ? displayName : name;
        }

        public String getAbsolutePath() {
            if ("official".equals(mode) && !officialPath.isEmpty()) return officialPath;
            return HYBRIDOS_BASE + "/" + path;
        }

        public boolean hasOfficialPath() {
            return officialPath != null && !officialPath.isEmpty();
        }

        public boolean isOfficialMode() {
            return "official".equals(mode);
        }

        /** True for distros booted via trampoline's type=halium switch_root
         *  path (Ubuntu Touch today) rather than run as a live Android-hosted
         *  namespace. */
        public boolean isHalium() {
            return "halium".equals(type);
        }

        public String getPidFile() {
            return "/data/local/tmp/nethunter-" + name + ".pid";
        }

        public String getArchivePath() {
            return "/data/local/nh_install/" + name + "-rootfs." + archiveFormat;
        }

        public String toIniSection() {
            StringBuilder sb = new StringBuilder();
            sb.append("[").append(name).append("]\n");
            sb.append("name=").append(getFriendlyName()).append("\n");
            sb.append("type=").append(type).append("\n");
            sb.append("path=").append(path != null ? path : name).append("\n");
            sb.append("arch=").append(arch).append("\n");
            sb.append("shell=").append(shell).append("\n");
            sb.append("init=").append(init).append("\n");
            sb.append("hostname=").append(hostname != null ? hostname : name).append("\n");
            sb.append("status=").append(status).append("\n");
            if (url != null && !url.isEmpty()) sb.append("url=").append(url).append("\n");
            sb.append("archive_format=").append(archiveFormat).append("\n");
            sb.append("mode=").append(mode).append("\n");
            if (officialPath != null && !officialPath.isEmpty()) sb.append("official_path=").append(officialPath).append("\n");
            sb.append("auto_boot=").append(autoBoot).append("\n");
            return sb.toString();
        }
    }

    public void load() {
        distros.clear();
        String systemContent = syncFromSystem();
        if (systemContent != null && !systemContent.isEmpty()) {
            hybridOSMode = true;
            parseConfFromString(systemContent);
            verifyIntegrity();
            detectActive();
        } else {
            // No distros.conf reachable (e.g. bridge not up yet, or a genuinely
            // fresh/broken install) -- fall back to a synthetic Kali entry
            // rather than leaving distros empty and activeDistro dangling.
            hybridOSMode = false;
            DistroConfig kali = new DistroConfig();
            kali.name = "kali";
            kali.displayName = "Kali NetHunter";
            kali.type = "chroot";
            kali.path = "kali";
            kali.status = "installed";
            distros.put("kali", kali);
            activeDistro = "kali";
        }
    }

    private String syncFromSystem() {
        String content = readFileViaBridge(DISTROS_CONF_SYSTEM);
        if (content != null && context != null) {
            try {
                File localFile = new File(context.getFilesDir(), "distros.conf.local");
                FileOutputStream fos = new FileOutputStream(localFile);
                fos.write(content.getBytes());
                fos.close();
            } catch (Exception ignored) {}
        }
        return content;
    }

    private void verifyIntegrity() {
        boolean changed = false;
        for (DistroConfig d : distros.values()) {
            if ("installed".equals(d.status)) {
                if (!existsViaBridge(d.getAbsolutePath())) {
                    d.status = "available";
                    changed = true;
                }
            } else if ("available".equals(d.status) && d.path != null && !d.path.isEmpty()) {
                if (existsViaBridge(d.getAbsolutePath())) {
                    d.status = "installed";
                    changed = true;
                }
            }
        }
        if (changed) saveConf();
    }

    public List<DistroConfig> getInstalledDistros() {
        List<DistroConfig> result = new ArrayList<>();
        for (DistroConfig d : distros.values()) {
            if ("installed".equals(d.status)) result.add(d);
        }
        return result;
    }

    public DistroConfig getDistro(String name) {
        if (name == null) return null;
        return distros.get(normalizeDistroName(name));
    }

    public DistroConfig getActiveDistro() {
        DistroConfig d = distros.get(activeDistro);
        return d != null ? d : (distros.isEmpty() ? null : distros.values().iterator().next());
    }

    public boolean isHybridOSMode() {
        return hybridOSMode;
    }

    public void updateDistroStatus(String name, String status) {
        updateDistroStatus(name, status, null);
    }

    /**
     * @param type Distro "type" value from distros.json (e.g. "halium"), applied
     *             to distros.conf's type= field. Null/empty leaves an existing
     *             entry's type untouched, and a freshly-created entry defaults
     *             to "directory" (distros.conf's own convention — NOT
     *             DistroConfig's "chroot" class default, which trampoline's
     *             INI parser doesn't recognize as a valid type).
     */
    public void updateDistroStatus(String name, String status, String type) {
        String key = normalizeDistroName(name);
        DistroConfig d = getDistro(key);
        if (d == null) {
            d = new DistroConfig();
            d.name = key;
            d.path = key;
            d.type = (type != null && !type.isEmpty()) ? type : "directory";
            distros.put(key, d);
        } else if (type != null && !type.isEmpty()) {
            d.type = type;
        }
        d.status = status;
        saveConf();
    }

    public void setAutoBoot(String name, boolean enabled) {
        name = normalizeDistroName(name);
        if (enabled) {
            // Disable for all others
            for (DistroConfig d : distros.values()) {
                d.autoBoot = false;
            }
        }
        DistroConfig target = getDistro(name);
        if (target != null) {
            target.autoBoot = enabled;
        }
        saveConf();
    }

    public void setActiveDistro(String name) {
        name = normalizeDistroName(name);
        if (!distros.containsKey(name)) return;
        activeDistro = name;
        DistroConfig d = distros.get(name);
        runBridgeCommand("ln -sfn " + d.path + " " + HYBRIDOS_BASE + "/active");
    }

    public String readDistroFile(String distroName, String internalPath) {
        DistroConfig d = getDistro(distroName);
        if (d == null) return null;
        return readFileViaBridge(d.getAbsolutePath() + internalPath);
    }

    private void parseConfFromString(String content) {
        try {
            String[] lines = content.split("\n");
            DistroConfig current = null;
            for (String line : lines) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                if (line.startsWith("[") && line.endsWith("]")) {
                    current = new DistroConfig();
                    current.name = normalizeDistroName(line.substring(1, line.length() - 1));
                    distros.put(current.name, current);
                } else if (current != null && line.contains("=")) {
                    int eq = line.indexOf('=');
                    applyConfigValue(current, line.substring(0, eq).trim(), line.substring(eq + 1).trim());
                }
            }
        } catch (Exception ignored) {}
    }

    private void applyConfigValue(DistroConfig d, String key, String value) {
        switch (key) {
            case "name": d.displayName = value; break;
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
            case "auto_boot": d.autoBoot = "true".equalsIgnoreCase(value); break;
        }
    }

    private void detectActive() {
        try {
            // Read actual target of the symlink
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c",
                    "echo 'readlink " + HYBRIDOS_BASE + "/active' | nc 127.0.0.1 " + BRIDGE_PORT});
            BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String target = reader.readLine();
            p.waitFor();
            if (target != null && !target.contains("No such file") && !target.isEmpty()) {
                // target will be like "manjaro" or "/data/.stowaway/manjaro"
                String name = target.trim();
                if (name.contains("/")) {
                    name = name.substring(name.lastIndexOf('/') + 1);
                }
                name = normalizeDistroName(name);
                if (distros.containsKey(name)) {
                    activeDistro = name;
                    return;
                }
            }
        } catch (Exception ignored) {}
        // Fallback: use first installed distro
        for (DistroConfig d : distros.values()) {
            if ("installed".equals(d.status)) { activeDistro = d.name; return; }
        }
    }

    public void saveConf() {
        StringBuilder sb = new StringBuilder();
        sb.append("# HybridOS Distro Registry\n");
        for (DistroConfig d : distros.values()) sb.append(d.toIniSection()).append("\n");
        String fullContent = sb.toString();

        if (context == null) return;

        try {
            // 1. Write to a LOCAL file first
            File localFile = new File(context.getFilesDir(), "distros.conf.local");
            FileOutputStream fos = new FileOutputStream(localFile);
            fos.write(fullContent.getBytes());
            fos.close();

            // 2. Use the bridge to CAT this local file into the system path
            // This is MUCH more robust than echoing a long string
            String localPath = localFile.getAbsolutePath();
            runBridgeCommand("cat " + localPath + " > " + DISTROS_CONF_SYSTEM);

        } catch (Exception ignored) {}
    }

    private void runBridgeCommand(String cmd) {
        try {
            Runtime.getRuntime().exec(new String[]{"sh", "-c", "echo '" + cmd + "' | nc 127.0.0.1 " + BRIDGE_PORT}).waitFor();
        } catch (Exception ignored) {}
    }

    private String readFileViaBridge(String path) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c", "echo 'cat " + path + "' | nc 127.0.0.1 " + BRIDGE_PORT});
            BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) sb.append(line).append("\n");
            p.waitFor();
            String result = sb.toString().trim();
            if (result.contains("No such file") || result.contains("can't open") || result.isEmpty()) return null;
            return result;
        } catch (Exception e) { return null; }
    }

    private boolean existsViaBridge(String path) {
        try {
            // Check for real rootfs markers — look for /etc/os-release which is standard.
            // Also check for standard shell paths to be extra sure.
            String check = "{ [ -f " + path + "/etc/os-release ] || [ -f " + path + "/bin/sh ] || [ -f " + path + "/usr/bin/sh ]; } " +
                           "&& echo ROOTFS_OK";
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c",
                    "echo '" + check + "' | nc 127.0.0.1 " + BRIDGE_PORT});
            BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String output = reader.readLine();
            p.waitFor();
            return output != null && output.trim().equals("ROOTFS_OK");
        } catch (Exception e) { return false; }
    }
}
