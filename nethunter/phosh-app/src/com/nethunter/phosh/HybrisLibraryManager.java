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
     * Inject libraries into a LOCAL directory (full app control).
     * @param localRootPath Path where the distro is currently extracted in app cache.
     */
    public boolean injectToLocal(String localRootPath, SetupManager.ProgressCallback callback) {
        try {
            progress(callback, "Injecting Hybris libraries locally...");
            
            String libDir = "/usr/lib"; // Default for most ARM64 distros
            if (new File(localRootPath + "/usr/lib64").exists()) {
                libDir = "/usr/lib64";
            }

            File destDir = new File(localRootPath + libDir);
            File hybrisDir = new File(destDir, "libhybris/linker");
            hybrisDir.mkdirs();

            // 1. Extract from assets directly to the local rootfs
            extractAssetDir(ASSETS_BASE + "/lib", destDir);

            // 2. Create symlinks locally
            createLocalSymlinks(localRootPath, libDir);

            // 3. Configure ld.so locally
            File confDir = new File(localRootPath + "/etc/ld.so.conf.d");
            confDir.mkdirs();
            File confFile = new File(confDir, "hybris.conf");
            FileOutputStream fos = new FileOutputStream(confFile);
            fos.write((libDir + "\n" + libDir + "/libhybris\n").getBytes());
            fos.close();

            progress(callback, "Hybris injection complete.");
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Local injection failed", e);
            return false;
        }
    }

    private void extractAssetDir(String assetPath, File destDir) throws IOException {
        AssetManager am = context.getAssets();
        String[] children = am.list(assetPath);
        if (children == null || children.length == 0) return;

        for (String child : children) {
            String childAssetPath = assetPath + "/" + child;
            File destFile = new File(destDir, child);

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

    private void createLocalSymlinks(String root, String libDirSubPath) throws IOException {
        AssetManager am = context.getAssets();
        String manifestPath = ASSETS_BASE + "/manifest.txt";
        File libDir = new File(root + libDirSubPath);

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(am.open(manifestPath)))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;

                String[] parts = line.split("\\s*->\\s*");
                if (parts.length < 2) continue;

                String target = parts[0].trim();
                for (int i = 1; i < parts.length; i++) {
                    String link = parts[i].trim();
                    // We use shell to create symlinks because Java File API is limited for symlinks on older Android
                    Runtime.getRuntime().exec(new String[]{"sh", "-c", "ln -sf " + target + " " + new File(libDir, link).getAbsolutePath()}).waitFor();
                }
            }
        } catch (Exception ignored) {}
    }

    private void progress(SetupManager.ProgressCallback cb, String msg) {
        if (cb != null) cb.onProgress(msg, -1);
        Log.d(TAG, msg);
    }
}
