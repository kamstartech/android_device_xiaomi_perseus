package com.nethunter.phosh;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.util.Log;
import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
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

    public void setDistroManager(DistroManager dm) {
        this.distroManager = dm;
    }

    public void setContext(Context context) {
        this.context = context;
    }

    public void setCurrentDistro(String id) {
        this.currentDistro = id;
    }

    public interface ProgressCallback {
        void onProgress(String message, int percent);

        void onComplete(boolean success, String message);

        default void onExtendedProgress(String speed, String eta, String sizeInfo) {
        }
    }

    private String getAppInternalTempDir() {
        if (context == null)
            return "/data/local/tmp";
        File extDir = context.getExternalFilesDir(null);
        if (extDir == null)
            return "/data/local/tmp";
        File deployDir = new File(extDir, "nh_deploy");
        if (!deployDir.exists())
            deployDir.mkdirs();
        return deployDir.getAbsolutePath();
    }

    public void deploy(String downloadUrl, String format, String expectedHash, ProgressCallback callback) {
        new Thread(() -> {
            try {
                String tempDir = getAppInternalTempDir();
                String archiveDest = tempDir + "/" + currentDistro + "-rootfs." + format;
                String extractPath = tempDir + "/extracted_" + currentDistro;

                runCommand("rm -rf " + archiveDest);
                runCommand("rm -rf " + extractPath);

                // 1. Download
                handler.post(() -> {
                    callback.onProgress("Connecting to server...", 0);
                    callback.onExtendedProgress("0.0 MB/s", "ETA: --:--", "Starting stream...");
                });

                URL url = new URL(downloadUrl);
                HttpURLConnection connection = (HttpURLConnection) url.openConnection();
                connection.setInstanceFollowRedirects(true);
                connection.setConnectTimeout(30000);
                connection.setReadTimeout(300000); // 5 min — large rootfs on slow networks
                connection.connect();

                int status = connection.getResponseCode();
                if (status >= 300 && status < 400) {
                    String newUrl = connection.getHeaderField("Location");
                    connection = (HttpURLConnection) new URL(newUrl).openConnection();
                    connection.setConnectTimeout(30000);
                    connection.setReadTimeout(300000);
                    connection.connect();
                }

                final int fileLength = connection.getContentLength();
                InputStream input = new BufferedInputStream(connection.getInputStream());
                FileOutputStream output = new FileOutputStream(archiveDest);

                byte[] data = new byte[1024 * 64]; // Increased buffer for speed
                long total = 0;
                int count;
                long startTime = System.currentTimeMillis();
                long lastUpdateTime = startTime;

                while ((count = input.read(data)) != -1) {
                    total += count;
                    long now = System.currentTimeMillis();

                    // Force UI update every 400ms or if first byte received
                    if (now - lastUpdateTime > 400 || total == count) {
                        lastUpdateTime = now;
                        final long currentTotal = total;
                        final long duration = now - startTime;

                        double speedMbps = duration > 0 ? (double) currentTotal / duration * 1000 / (1024 * 1024) : 0;
                        final String speedStr = String.format("%.1f MB/s", speedMbps);

                        if (fileLength > 0) {
                            final int percent = (int) (currentTotal * 40 / fileLength);
                            final int downloadPercent = (int) ((currentTotal * 100) / fileLength);

                            String eta = "--:--";
                            if (speedMbps > 0) {
                                long remainingBytes = fileLength - currentTotal;
                                long remainingMs = (long) (remainingBytes / ((double) currentTotal / duration));
                                eta = String.format("%02d:%02d", (remainingMs / 60000), (remainingMs / 1000) % 60);
                            }

                            final String etaStr = "ETA: " + eta;
                            final String sizeStr = String.format("%.1f MB / %.1f MB", currentTotal / (1024.0 * 1024.0),
                                    fileLength / (1024.0 * 1024.0));

                            handler.post(() -> {
                                callback.onProgress("Downloading: " + downloadPercent + "%", percent);
                                callback.onExtendedProgress(speedStr, etaStr, sizeStr);
                            });
                        } else {
                            // UNKNOWN LENGTH FALLBACK
                            final String sizeStr = String.format("%.1f MB Downloaded",
                                    currentTotal / (1024.0 * 1024.0));
                            handler.post(() -> {
                                callback.onProgress("Downloading...", -1);
                                callback.onExtendedProgress(speedStr, "ETA: --:--", sizeStr);
                            });
                        }
                    }
                    output.write(data, 0, count);
                }
                output.close();
                input.close();
                Log.i("phosh", "Download finished. Archive size: " + total);

                handler.post(() -> callback.onProgress("Installing distribution...", 45));
                String bridgeSafeArchive = getBridgeSafePath(archiveDest);
                String systemPath = "/data/.stowaway/" + currentDistro;
                
                Log.i("phosh", "Starting system installer for: " + currentDistro);
                Log.i("phosh", "Archive: " + bridgeSafeArchive);
                
                // Call nethunter-installer (wrapper for nethunter-chroot-install)
                // Pass args as separate positionals so parse_distro_flag can work:
                //   nethunter-installer --distro <name> -c restore <archive> <path>
                String installCmd = "/system/bin/nethunter-installer --distro " + currentDistro + " -c restore " + bridgeSafeArchive + " " + systemPath;
                
                Log.i("phosh", "Sending installCmd to bridge: " + installCmd);
                
                // Omit -w flag entirely so nc stays open until the server closes the
                // connection. xz decompression of a 1-3 GB rootfs on a phone CPU
                // takes 10-30 min; any finite timeout risks killing mid-extraction.
                String bridgeCmd = "echo '" + installCmd.replace("'", "'\\''") + "' | nc 127.0.0.1 30000";
                Process p = Runtime.getRuntime().exec(new String[] { "sh", "-c", bridgeCmd });
                
                // Drain stderr on a separate thread to avoid deadlock when the
                // OS stdout buffer fills while stderr is also being written.
                Thread errThread = new Thread(() -> {
                    try {
                        BufferedReader errReader = new BufferedReader(new InputStreamReader(p.getErrorStream()));
                        String eLine;
                        while ((eLine = errReader.readLine()) != null) {
                            Log.e("phosh", "Installer Error: " + eLine);
                        }
                    } catch (Exception ignored) {}
                });
                errThread.setDaemon(true);
                errThread.start();

                BufferedReader stdOut = new BufferedReader(new InputStreamReader(p.getInputStream()));
                
                String line;
                while ((line = stdOut.readLine()) != null) {
                    final String logLine = line;
                    Log.i("phosh", "Installer: " + logLine);
                    handler.post(() -> {
                        callback.onProgress(logLine, 45);
                    });
                }

                int exitCode = p.waitFor();
                errThread.join(5000);
                Log.i("phosh", "Installer process exit code: " + exitCode);

                if (exitCode != 0) {
                    handler.post(() -> callback.onComplete(false, "Installer failed with code " + exitCode));
                    return;
                }

                // Verify that rootfs was actually extracted — nc always returns 0
                // regardless of server-side success, so we must check the result.
                handler.post(() -> callback.onProgress("Verifying installation...", 85));
                String verifyCmd = "echo '{ [ -f " + systemPath + "/bin/sh ] || [ -f " + systemPath + "/usr/bin/env ]; } && [ -d " + systemPath + "/etc ] && echo INSTALL_OK' | nc 127.0.0.1 30000";
                Process vp = Runtime.getRuntime().exec(new String[] { "sh", "-c", verifyCmd });
                BufferedReader vr = new BufferedReader(new InputStreamReader(vp.getInputStream()));
                String verifyLine = vr.readLine();
                vp.waitFor();
                boolean installOk = verifyLine != null && verifyLine.trim().equals("INSTALL_OK");
                Log.i("phosh", "Post-install verification: " + (installOk ? "PASS" : "FAIL (rootfs missing)"));

                if (!installOk) {
                    handler.post(() -> callback.onComplete(false, "Installation failed: rootfs extraction incomplete. Check device storage."));
                    return;
                }

                // 3. Finalize
                handler.post(() -> callback.onProgress("Finalizing...", 90));
                distroManager.updateDistroStatus(currentDistro, "installed");
                runCommand("rm -rf " + archiveDest);
                handler.post(() -> callback.onComplete(true, "Deployment Successful!"));
            } catch (Exception e) {
                Log.e("phosh", "deploy() Exception: ", e);
                handler.post(() -> callback.onComplete(false, "Error: " + e.getMessage()));
            }
        }).start();
    }

    public void backup(String distroName, ProgressCallback callback) {
        new Thread(() -> {
            try {
                String basePath = "/data/.stowaway/" + distroName;
                handler.post(() -> callback.onProgress("Getting mount points...", 2));
                List<String> mounts = new ArrayList<>();
                try {
                    Process p = Runtime.getRuntime().exec(new String[] { "sh", "-c",
                            "echo 'grep \"" + basePath + "\" /proc/mounts | cut -d\" \" -f2' | nc -w 30 127.0.0.1 30000" });
                    BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()));
                    String m;
                    while ((m = reader.readLine()) != null) {
                        if (!m.trim().isEmpty())
                            mounts.add(m.trim());
                    }
                    p.waitFor();
                } catch (Exception e) {
                }

                if (!mounts.isEmpty()) {
                    Collections.sort(mounts, Collections.reverseOrder());
                    handler.post(() -> callback.onProgress("Unmounting partitions...", 4));
                    for (String mount : mounts)
                        runBridgeCommand("umount -l " + mount);
                }

                handler.post(() -> callback.onProgress("Scanning system...", 10));
                String countCmd = "find " + basePath + " | wc -l";
                Process pCount = Runtime.getRuntime()
                        .exec(new String[] { "sh", "-c", "echo '" + countCmd + "' | nc -w 30 127.0.0.1 30000" });
                BufferedReader rCount = new BufferedReader(new InputStreamReader(pCount.getInputStream()));
                String countStr = rCount.readLine();
                final int totalFiles = (countStr != null && !countStr.trim().isEmpty())
                        ? Integer.parseInt(countStr.trim())
                        : 10000;
                pCount.waitFor();

                String date = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
                String backupName = distroName + "_" + date + ".tar.gz";
                String backupPath = "/storage/emulated/0/HybridOS/backups/" + backupName;

                handler.post(() -> callback.onProgress("Compressing...", 15));
                String bridgeSafeBackup = getBridgeSafePath(backupPath);
                String backupCmd = "tar -cvpzf " + bridgeSafeBackup + " -C /data/.stowaway " + distroName;
                Process pBackup = Runtime.getRuntime()
                        .exec(new String[] { "sh", "-c", "echo '" + backupCmd + "' | nc -w 30 127.0.0.1 30000" });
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
                if (pBackup.waitFor() == 0)
                    handler.post(() -> callback.onComplete(true, "Backup Successful!"));
                else
                    handler.post(() -> callback.onComplete(false, "Backup failed."));
            } catch (Exception e) {
                Log.e("phosh", "backup() Exception: ", e);
                handler.post(() -> callback.onComplete(false, "Error: " + e.getMessage()));
            }
        }).start();
    }

    public void restore(String backupPath, String distroName, ProgressCallback callback) {
        new Thread(() -> {
            try {
                handler.post(() -> callback.onProgress("Preparing restoration...", 10));
                String systemPath = "/data/.stowaway/" + distroName;
                runBridgeCommand("rm -rf " + systemPath);
                runBridgeCommand("mkdir -p " + systemPath);
                handler.post(() -> callback.onProgress("Extracting archive...", 20));
                String bridgeSafeRestore = getBridgeSafePath(backupPath);
                String restoreCmd = "tar -xvpzf " + bridgeSafeRestore + " -C /data/.stowaway";
                Process p = Runtime.getRuntime()
                        .exec(new String[] { "sh", "-c", "echo '" + restoreCmd + "' | nc -w 30 127.0.0.1 30000" });
                BufferedReader stdOut = new BufferedReader(new InputStreamReader(p.getInputStream()));
                String line;
                int fileCount = 0;
                while ((line = stdOut.readLine()) != null) {
                    fileCount++;
                    if (fileCount % 200 == 0) {
                        final String currentFile = line;
                        final int currentCount = fileCount;
                        handler.post(() -> {
                            callback.onProgress("Restoring: " + currentFile, 20 + Math.min(79, currentCount / 1000));
                            callback.onExtendedProgress("RESTORING", "Fidelity: High", "Files: " + currentCount);
                        });
                    }
                }
                if (p.waitFor() == 0) {
                    distroManager.updateDistroStatus(distroName, "installed");
                    handler.post(() -> callback.onComplete(true, "Restoration complete"));
                } else
                    handler.post(() -> callback.onComplete(false, "Restoration failed."));
            } catch (Exception e) {
                Log.e("phosh", "restore() Exception: ", e);
                handler.post(() -> callback.onComplete(false, "Error: " + e.getMessage()));
            }
        }).start();
    }

    public void delete(ProgressCallback callback) {
        new Thread(() -> {
            String path = "/data/.stowaway/" + currentDistro;

            // Step 1: Stop namespace if running (prevents rm-rf failures from bind mounts)
            handler.post(() -> callback.onProgress("Stopping namespace...", 10));
            runBridgeCommand("nethunter-service --distro " + currentDistro + " stop 2>/dev/null");

            // Step 2: Clean any stale mounts
            handler.post(() -> callback.onProgress("Cleaning mount points...", 20));
            runBridgeCommand("umount -l /data/rootfs 2>/dev/null; "
                    + "umount -l " + path + "/proc 2>/dev/null; "
                    + "umount -l " + path + "/sys 2>/dev/null; "
                    + "umount -l " + path + "/dev 2>/dev/null; "
                    + "umount -l " + path + "/system 2>/dev/null; "
                    + "umount -l " + path + "/vendor 2>/dev/null");

            // Step 3: Remove the rootfs directory via nohup so it survives nc disconnect
            handler.post(() -> callback.onProgress("Removing distribution files...", 40));
            runBridgeCommand("nohup rm -rf " + path + " >/dev/null 2>&1 &");

            // Step 4: Poll for deletion completion (up to 120 seconds for large rootfs)
            boolean deleted = false;
            for (int i = 0; i < 24; i++) {
                try { Thread.sleep(5000); } catch (Exception ignored) {}
                int pct = 40 + Math.min(40, (i + 1) * 2);
                final int fpct = pct;
                handler.post(() -> callback.onProgress("Removing files...", fpct));
                if (!checkPathExistsViaBridge(path)) {
                    deleted = true;
                    break;
                }
            }

            if (deleted) {
                handler.post(() -> callback.onProgress("Updating registry...", 90));
                distroManager.updateDistroStatus(currentDistro, "available");
                handler.post(() -> callback.onComplete(true, "Distribution removed successfully."));
            } else {
                handler.post(() -> callback.onComplete(false,
                        "Removal is still in progress. Please check again shortly."));
            }
        }).start();
    }

    private boolean checkPathExistsViaBridge(String path) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c",
                    "echo '[ -d " + path + " ] && echo EXISTS || echo GONE' | nc -w 10 127.0.0.1 30000"});
            BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line = reader.readLine();
            p.waitFor();
            return line != null && line.trim().equals("EXISTS");
        } catch (Exception e) {
            Log.e("phosh", "checkPathExistsViaBridge error: " + e.getMessage());
            return false;
        }
    }

    private boolean runCommand(String cmd) {
        try {
            Process p = Runtime.getRuntime().exec(new String[] { "sh", "-c", cmd });
            return p.waitFor() == 0;
        } catch (Exception e) {
            Log.e("phosh", "runCommand Exception: " + e.getMessage());
            return false;
        }
    }

    private boolean runBridgeCommand(String cmd) {
        Log.i("phosh", "runBridgeCommand: " + cmd);
        try {
            Process p = Runtime.getRuntime()
                    .exec(new String[] { "sh", "-c", "echo '" + cmd.replace("'", "'\\''") + "' | nc -w 30 127.0.0.1 30000" });
            int exitCode = p.waitFor();
            if (exitCode != 0) {
                Log.e("phosh", "runBridgeCommand failed with exit code " + exitCode + ": " + cmd);
            }
            return exitCode == 0;
        } catch (Exception e) {
            Log.e("phosh", "runBridgeCommand Exception: " + e.getMessage());
            return false;
        }
    }

    private String getBridgeSafePath(String path) {
        if (path == null)
            return null;
        String res = path;
        if (res.startsWith("/storage/emulated/0")) {
            res = res.replace("/storage/emulated/0", "/data/media/0");
        }
        if (res.startsWith("/data/user/0")) {
            res = res.replace("/data/user/0", "/data/data");
        }
        return res;
    }
}
