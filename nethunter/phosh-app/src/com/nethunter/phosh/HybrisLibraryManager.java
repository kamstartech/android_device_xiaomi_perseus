package com.nethunter.phosh;

import android.content.Context;
import android.content.res.AssetManager;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;

/**
 * Manages bundled libhybris Linux-side libraries.
 * Extracts them from APK assets and injects into the chroot's lib directory.
 * Auto-detects whether the chroot uses /usr/lib64 (e.g. SailfishOS) or /usr/lib.
 * Skips injection if the chroot already has its own hybris libraries.
 */
public class HybrisLibraryManager {
    private static final String TAG = "HybrisLibMgr";
    private static final String BRIDGE_PORT = "30000";
    private static final String ASSETS_BASE = "hybris-libs";

    private final Context context;

    public HybrisLibraryManager(Context context) {
        this.context = context;
    }

    /**
     * Detect the correct lib directory for a chroot.
     * SailfishOS and other 64-bit-only distros use /usr/lib64.
     */
    private String detectLibDir(String chrootPath) {
        if (existsViaBridge(chrootPath + "/usr/lib64")) {
            return "/usr/lib64";
        }
        return "/usr/lib";
    }

    /**
     * Inject hybris libraries into the specified chroot path.
     * Extracts from assets to a temp dir, then copies via bridge.
     *
     * @param chrootPath Absolute path to chroot root (e.g. /data/.stowaway/kali)
     * @param callback   Progress callback (nullable)
     * @return true if injection succeeded
     */
    public boolean injectLibraries(String chrootPath, SetupManager.ProgressCallback callback) {
        String libDir = detectLibDir(chrootPath);
        File tempDir = new File(context.getCacheDir(), "hybris-extract");
        try {
            // Check if this chroot already has its own hybris (e.g. SailfishOS)
            if (hasOwnHybris(chrootPath, libDir)) {
                progress(callback, "Chroot has its own hybris libraries — skipping injection");
                Log.i(TAG, "Skipping injection: chroot already has hybris in " + libDir);
                return true;
            }

            progress(callback, "Extracting hybris libraries…");

            // Clean and create temp dir
            deleteRecursive(tempDir);
            tempDir.mkdirs();

            // Extract all .so files from assets
            extractAssetDir(ASSETS_BASE + "/lib", tempDir);

            // Create destination dirs in chroot via bridge
            String destDir = chrootPath + libDir;
            bridgeExec("mkdir -p " + destDir + "/libhybris/linker");

            // Copy files into chroot
            progress(callback, "Installing hybris libraries into " + libDir + "…");
            copyTreeToChroot(tempDir, destDir);

            // Create symlinks from manifest
            progress(callback, "Creating library symlinks…");
            createSymlinks(chrootPath);

            // Configure ld.so
            progress(callback, "Configuring dynamic linker…");
            configureLdConfig(chrootPath);

            progress(callback, "Hybris libraries installed successfully");
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Failed to inject hybris libraries", e);
            progress(callback, "Hybris library injection failed: " + e.getMessage());
            return false;
        } finally {
            deleteRecursive(tempDir);
        }
    }

    /**
     * Check if hybris libraries are already installed in the chroot.
     */
    public boolean isInstalled(String chrootPath) {
        String libDir = detectLibDir(chrootPath);
        return existsViaBridge(chrootPath + libDir + "/libhybris-common.so");
    }

    /**
     * Force-inject hybris libraries, bypassing the hasOwnHybris check.
     * Used when the user explicitly wants to overwrite existing hybris files.
     */
    public boolean forceInjectLibraries(String chrootPath, SetupManager.ProgressCallback callback) {
        String libDir = detectLibDir(chrootPath);
        File tempDir = new File(context.getCacheDir(), "hybris-extract");
        try {
            progress(callback, "Force re-injecting hybris libraries…");

            deleteRecursive(tempDir);
            tempDir.mkdirs();

            extractAssetDir(ASSETS_BASE + "/lib", tempDir);

            String destDir = chrootPath + libDir;
            bridgeExec("mkdir -p " + destDir + "/libhybris/linker");

            progress(callback, "Installing hybris libraries into " + libDir + "…");
            copyTreeToChroot(tempDir, destDir);

            progress(callback, "Creating library symlinks…");
            createSymlinks(chrootPath);

            progress(callback, "Configuring dynamic linker…");
            configureLdConfig(chrootPath);

            progress(callback, "Hybris libraries force-injected successfully");
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Failed to force-inject hybris libraries", e);
            progress(callback, "Hybris force-injection failed: " + e.getMessage());
            return false;
        } finally {
            deleteRecursive(tempDir);
        }
    }

    /**
     * Check if the chroot ships its own hybris libraries (e.g. SailfishOS).
     * We detect this by looking for versioned hybris libs that differ from ours.
     */
    private boolean hasOwnHybris(String chrootPath, String libDir) {
        return existsViaBridge(chrootPath + libDir + "/libhybris-common.so.1.0.0")
                && existsViaBridge(chrootPath + libDir + "/libhybris/eglplatform_hwcomposer.so");
    }

    private void extractAssetDir(String assetPath, File destDir) throws IOException {
        AssetManager am = context.getAssets();
        String[] children = am.list(assetPath);
        if (children == null || children.length == 0) return;

        for (String child : children) {
            String childAssetPath = assetPath + "/" + child;
            File destFile = new File(destDir, child);

            // Try listing — if it has children, it's a directory
            String[] grandchildren = am.list(childAssetPath);
            if (grandchildren != null && grandchildren.length > 0) {
                destFile.mkdirs();
                extractAssetDir(childAssetPath, destFile);
            } else {
                extractAssetFile(am, childAssetPath, destFile);
            }
        }
    }

    private void extractAssetFile(AssetManager am, String assetPath, File dest) throws IOException {
        try (InputStream in = am.open(assetPath);
             FileOutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) > 0) {
                out.write(buf, 0, len);
            }
        }
    }

    private void copyTreeToChroot(File srcDir, String chrootDestDir) throws IOException {
        File[] files = srcDir.listFiles();
        if (files == null) return;

        for (File f : files) {
            String destPath = chrootDestDir + "/" + f.getName();
            if (f.isDirectory()) {
                bridgeExec("mkdir -p " + destPath);
                copyTreeToChroot(f, destPath);
            } else {
                // Copy via cat through bridge (file is on Android filesystem)
                bridgeExec("cp " + f.getAbsolutePath() + " " + destPath);
                bridgeExec("chmod 644 " + destPath);
            }
        }
    }

    private void createSymlinks(String chrootPath) throws IOException {
        AssetManager am = context.getAssets();
        String manifestPath = ASSETS_BASE + "/manifest.txt";

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(am.open(manifestPath)))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;

                // Parse: versioned.so -> link1 -> link2
                String[] parts = line.split("\\s*->\\s*");
                if (parts.length < 2) continue;

                String versionedName = parts[0].trim();
                String libDir = chrootPath + detectLibDir(chrootPath);

                for (int i = 1; i < parts.length; i++) {
                    String linkName = parts[i].trim();
                    // Create relative symlink: linkName -> versionedName
                    bridgeExec("ln -sf " + versionedName + " " + libDir + "/" + linkName);
                }
            }
        }
    }

    private void configureLdConfig(String chrootPath) throws IOException {
        String libDir = detectLibDir(chrootPath);
        String confFile = chrootPath + "/etc/ld.so.conf.d/hybris.conf";
        bridgeExec("mkdir -p " + chrootPath + "/etc/ld.so.conf.d");
        bridgeExec("echo '" + libDir + "' > " + confFile);
        bridgeExec("echo '" + libDir + "/libhybris' >> " + confFile);
        bridgeExec("chroot " + chrootPath + " /sbin/ldconfig 2>/dev/null || true");
    }

    private void bridgeExec(String command) throws IOException {
        String cmd = "echo '" + command + "' | nc 127.0.0.1 " + BRIDGE_PORT;
        Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c", cmd});
        try {
            p.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Bridge command interrupted", e);
        }
    }

    private void deleteRecursive(File file) {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursive(child);
                }
            }
        }
        file.delete();
    }

    private void progress(SetupManager.ProgressCallback cb, String msg) {
        if (cb != null) {
            cb.onProgress("[hybris] " + msg, -1);
        }
        Log.d(TAG, msg);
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
}
