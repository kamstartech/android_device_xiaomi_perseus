package com.nethunter.phosh;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Binder;
import android.os.Build;
import android.os.IBinder;
import androidx.core.app.NotificationCompat;

public class DeploymentService extends Service {
    private static final String CHANNEL_ID = "deployment_channel";
    private static final String PREFS_NAME = "deployment_result";
    private static final String KEY_PENDING_COMPLETED = "completed";
    private static final String KEY_PENDING_SUCCESS = "success";
    private static final String KEY_PENDING_MSG = "message";
    private final IBinder binder = new LocalBinder();
    private SetupManager setupManager;
    private ServiceCallback callback;
    private boolean isRunning = false;

    // Cached state for replay on rebind (survives activity recreation)
    private String cachedMessage = "Preparing...";
    private int cachedPercent = 0;
    private String cachedSpeed = "";
    private String cachedEta = "";
    private String cachedSizeInfo = "";
    private boolean cachedCompleted = false;
    private boolean cachedSuccess = false;
    private String cachedCompletionMessage = "";

    public interface ServiceCallback {
        void onProgress(String message, int percent);
        void onExtendedProgress(String speed, String eta, String sizeInfo);
        void onComplete(boolean success, String message);
    }

    public class LocalBinder extends Binder {
        DeploymentService getService() { return DeploymentService.this; }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        setupManager = new SetupManager();
        setupManager.setContext(this);
    }

    public void startDeployment(String romId, String url, String format, String hash, DistroManager dm, String type) {
        if (isRunning) return;
        // Clear any stale completion result from a previous Service instance
        // that was destroyed. Without this, the old result survives on disk
        // (written by finalizeAction → apply()) and gets replayed by setCallback()
        // on the next deployment — showing "Installation Complete" before download starts.
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().clear().apply();
        isRunning = true;
        setupManager.setDistroManager(dm);
        setupManager.setCurrentDistro(romId);
        setupManager.setCurrentDistroType(type);
        startForeground(1, createNotification("Preparing Deployment...", 0));
        setupManager.deploy(url, format, hash, new SetupManager.ProgressCallback() {
            @Override public void onProgress(String m, int p) {
                cachedMessage = m; cachedPercent = p;
                updateNotification(m, p);
                if (callback != null) callback.onProgress(m, p);
            }
            @Override public void onExtendedProgress(String s, String e, String sz) {
                cachedSpeed = s; cachedEta = e; cachedSizeInfo = sz;
                if (callback != null) callback.onExtendedProgress(s, e, sz);
            }
            @Override public void onComplete(boolean s, String m) {
                cachedCompleted = true; cachedSuccess = s; cachedCompletionMessage = m;
                finalizeAction(s, m);
            }
        });
    }

    public void startRemoval(String romId, DistroManager dm) {
        if (isRunning) return;
        isRunning = true;
        setupManager.setDistroManager(dm);
        setupManager.setCurrentDistro(romId);
        startForeground(1, createNotification("Removing " + romId + "...", 30));
        setupManager.delete(new SetupManager.ProgressCallback() {
            @Override public void onProgress(String m, int p) {
                cachedMessage = m; cachedPercent = p;
                updateNotification(m, p);
                if (callback != null) callback.onProgress(m, p);
            }
            @Override public void onExtendedProgress(String s, String e, String sz) {
                cachedSpeed = s; cachedEta = e; cachedSizeInfo = sz;
                if (callback != null) callback.onExtendedProgress(s, e, sz);
            }
            @Override public void onComplete(boolean s, String m) {
                cachedCompleted = true; cachedSuccess = s; cachedCompletionMessage = m;
                finalizeAction(s, m);
            }
        });
    }

    public void startBackup(String romId, DistroManager dm) {
        if (isRunning) return;
        isRunning = true;
        setupManager.setDistroManager(dm);
        setupManager.setCurrentDistro(romId);
        startForeground(1, createNotification("Backing up " + romId + "...", 0));
        setupManager.backup(romId, new SetupManager.ProgressCallback() {
            @Override public void onProgress(String m, int p) {
                cachedMessage = m; cachedPercent = p;
                updateNotification(m, p);
                if (callback != null) callback.onProgress(m, p);
            }
            @Override public void onExtendedProgress(String s, String e, String sz) {
                cachedSpeed = s; cachedEta = e; cachedSizeInfo = sz;
                if (callback != null) callback.onExtendedProgress(s, e, sz);
            }
            @Override public void onComplete(boolean s, String m) {
                cachedCompleted = true; cachedSuccess = s; cachedCompletionMessage = m;
                finalizeAction(s, m);
            }
        });
    }

    public void startRestoration(String backupPath, String romId, DistroManager dm) {
        if (isRunning) return;
        isRunning = true;
        setupManager.setDistroManager(dm);
        setupManager.setCurrentDistro(romId);
        startForeground(1, createNotification("Restoring " + romId + "...", 0));
        setupManager.restore(backupPath, romId, new SetupManager.ProgressCallback() {
            @Override public void onProgress(String m, int p) {
                cachedMessage = m; cachedPercent = p;
                updateNotification(m, p);
                if (callback != null) callback.onProgress(m, p);
            }
            @Override public void onExtendedProgress(String s, String e, String sz) {
                cachedSpeed = s; cachedEta = e; cachedSizeInfo = sz;
                if (callback != null) callback.onExtendedProgress(s, e, sz);
            }
            @Override public void onComplete(boolean s, String m) {
                cachedCompleted = true; cachedSuccess = s; cachedCompletionMessage = m;
                finalizeAction(s, m);
            }
        });
    }

    private void finalizeAction(boolean success, String message) {
        isRunning = false;
        cachedCompleted = true;
        cachedSuccess = success;
        cachedCompletionMessage = message;
        // Persist to SharedPreferences so result survives stopSelf/destruction
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PENDING_COMPLETED, true)
            .putBoolean(KEY_PENDING_SUCCESS, success)
            .putString(KEY_PENDING_MSG, message)
            .apply();
        if (callback != null) callback.onComplete(success, message);
        stopForeground(true);
        stopSelf();
    }

    public void setCallback(ServiceCallback cb) {
        this.callback = cb;
        // Replay cached state to new callback (survives activity recreation and stopSelf)
        if (cb != null) {
            // NOTE: We intentionally do NOT read SharedPreferences here. A previous
            // service instance's finalizeAction() writes KEY_PENDING_COMPLETED to
            // survive process death, but that same stale pref gets replayed on the
            // NEXT deployment's setCallback() call — which fires BEFORE the new
            // startDeployment() runs in onServiceConnected(). The result is an
            // immediate "Installation Complete" screen before any download starts.
            // We rely on the in-memory cachedCompleted flag instead, which resets
            // with each new Service instance.
            if (cachedCompleted) {
                cb.onComplete(cachedSuccess, cachedCompletionMessage);
            } else if (cachedPercent > 0) {
                cb.onProgress(cachedMessage, cachedPercent);
                if (!cachedSpeed.isEmpty() || !cachedSizeInfo.isEmpty()) {
                    cb.onExtendedProgress(cachedSpeed, cachedEta, cachedSizeInfo);
                }
            }
        }
    }
    public boolean isRunning() { return isRunning; }
    @Override public IBinder onBind(Intent intent) { return binder; }

    /**
     * Clears cached progress/completion state from a PAST, finished deployment.
     * DeploymentService is a bound+started Service that can easily outlive a
     * single DeploymentActivity instance (survives until unbound AND
     * stopSelf() both apply, with async teardown timing) -- so a second
     * deployment attempt (e.g. installing Ubuntu Touch right after a finished
     * Ubuntu Desktop install) can reconnect to the SAME instance, still
     * holding cachedCompleted=true from the first attempt. setCallback()
     * replays that immediately, before the new deployment's startDeployment()
     * ever runs, showing "Installation Successful" instantly instead of real
     * progress. Call this before registering a callback for a genuinely new
     * deployment (i.e. when isRunning() is false) -- NOT when reattaching to
     * one already in progress, where the cached state is legitimately current
     * and should be replayed.
     */
    public void clearCachedState() {
        cachedMessage = "Preparing...";
        cachedPercent = 0;
        cachedSpeed = "";
        cachedEta = "";
        cachedSizeInfo = "";
        cachedCompleted = false;
        cachedSuccess = false;
        cachedCompletionMessage = "";
    }

    public boolean runBridgeCommand(String cmd) {
        return setupManager != null && setupManager.runBridgeCommand(cmd);
    }

    public String getRunningStateJson() {
        return "{\"running\":" + isRunning + ",\"message\":\"" + cachedMessage.replace("\"", "\\\"")
            + "\",\"percent\":" + cachedPercent + ",\"completed\":" + cachedCompleted
            + ",\"success\":" + cachedSuccess + "}";
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "System Activity", NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
    }

    private Notification createNotification(String text, int progress) {
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("HybridOS Manager")
                .setContentText(text)
                .setSmallIcon(R.drawable.ic_explore)
                .setProgress(100, progress, progress <= 0)
                .setOngoing(true).build();
    }

    private void updateNotification(String text, int progress) {
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(1, createNotification(text, progress));
    }
}
