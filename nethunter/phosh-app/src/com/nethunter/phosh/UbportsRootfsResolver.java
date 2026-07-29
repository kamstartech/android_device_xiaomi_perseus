package com.nethunter.phosh;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Resolves the current Ubuntu Touch rootfs download URL against UBports'
 * system-image OTA server. cdimage.ubuntu.com's old "daily/current/" alias
 * is dead — system-image.ubports.com has no equivalent stable alias, so the
 * real URL has to be looked up from a channel's index.json each time.
 *
 * Only the generic "rootfs" OTA part (order 0) is needed — this design
 * reuses perseus's own already-installed system.img instead of the
 * device-specific "device"/"boot" parts a real Halium port would also need.
 */
public class UbportsRootfsResolver {

    // Any android9plus/arm64 device channel works — the "rootfs" pool file
    // is confirmed byte-identical across devices building the same day.
    // "enchilada" (OnePlus 6) is used as reference.
    private static final String REFERENCE_CHANNEL_INDEX_URL =
        "https://system-image.ubports.com/20.04/arm64/android9plus/stable/enchilada/index.json";

    private static final String POOL_BASE_URL = "https://system-image.ubports.com";

    /**
     * Fetches the reference channel's index.json and returns the full
     * download URL for the latest rootfs tarball. Performs network I/O —
     * call off the main thread (SetupManager.deploy() already runs on a
     * background thread).
     */
    public static String resolveLatestRootfsUrl() throws Exception {
        String indexJson = fetchIndexJson(REFERENCE_CHANNEL_INDEX_URL);
        String path = parseLatestRootfsPath(indexJson);
        return POOL_BASE_URL + path;
    }

    private static String fetchIndexJson(String indexUrl) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(indexUrl).openConnection();
        connection.setConnectTimeout(30000);
        connection.setReadTimeout(30000);
        connection.connect();
        StringBuilder sb = new StringBuilder();
        try (InputStream in = connection.getInputStream();
             BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) sb.append(line);
        }
        return sb.toString();
    }

    /**
     * Pure parsing logic, no network I/O — unit-testable on its own.
     * Finds the LAST entry with type=="full" (images are listed oldest
     * first) and returns its order==0 file's "path" (the generic,
     * architecture-wide rootfs — not the "device" or "boot" parts).
     */
    static String parseLatestRootfsPath(String indexJson) throws Exception {
        JSONObject index = new JSONObject(indexJson);
        JSONArray images = index.getJSONArray("images");

        JSONObject lastFullImage = null;
        for (int i = 0; i < images.length(); i++) {
            JSONObject image = images.getJSONObject(i);
            if ("full".equals(image.optString("type"))) {
                lastFullImage = image;
            }
        }
        if (lastFullImage == null) {
            throw new IllegalStateException("No type=full image found in index.json");
        }

        JSONArray files = lastFullImage.getJSONArray("files");
        for (int i = 0; i < files.length(); i++) {
            JSONObject file = files.getJSONObject(i);
            if (file.optInt("order", -1) == 0) {
                return file.getString("path");
            }
        }
        throw new IllegalStateException("No order=0 file found in latest full image");
    }
}
