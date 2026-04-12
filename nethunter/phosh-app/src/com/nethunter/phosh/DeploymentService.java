package com.nethunter.phosh;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.net.wifi.WifiManager;
import android.os.Binder;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;
import androidx.core.app.NotificationCompat;

public class DeploymentService extends Service {
    private static final String CHANNEL_ID = "deployment_channel";
    private final IBinder binder = new LocalBinder();
    private SetupManager setupManager;
    private ServiceCallback callback;
    private boolean isRunning = false;
    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;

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
        Log.i("phosh", "DeploymentService onCreate");
        super.onCreate();
        createNotificationChannel();
        setupManager = new SetupManager();
        setupManager.setContext(this);
        
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "phosh:DeploymentWakeLock");
        
        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "phosh:DeploymentWifiLock");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.i("phosh", "DeploymentService onStartCommand");
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        Log.i("phosh", "DeploymentService onDestroy");
        if (wakeLock.isHeld()) wakeLock.release();
        if (wifiLock.isHeld()) wifiLock.release();
        super.onDestroy();
    }

    public void startDeployment(String romId, String url, String format, String hash, DistroManager dm) {
        Log.i("phosh", "startDeployment: " + romId);
        if (isRunning) return;
        isRunning = true;
        setupManager.setDistroManager(dm);
        setupManager.setCurrentDistro(romId);
        if (!wakeLock.isHeld()) wakeLock.acquire(30 * 60 * 1000L); // 30 min max
        if (!wifiLock.isHeld()) wifiLock.acquire();
        startForeground(1, createNotification("Preparing Deployment...", 0));
        setupManager.deploy(url, format, hash, new SetupManager.ProgressCallback() {
            @Override public void onProgress(String m, int p) { updateNotification(m, p); if (callback != null) callback.onProgress(m, p); }
            @Override public void onExtendedProgress(String s, String e, String sz) { if (callback != null) callback.onExtendedProgress(s, e, sz); }
            @Override public void onComplete(boolean s, String m) { finalizeAction(s, m); }
        });
    }

    public void startRemoval(String romId, DistroManager dm) {
        Log.i("phosh", "startRemoval: " + romId);
        if (isRunning) return;
        isRunning = true;
        setupManager.setDistroManager(dm);
        setupManager.setCurrentDistro(romId);
        if (!wakeLock.isHeld()) wakeLock.acquire(30 * 60 * 1000L); // 30 min max
        if (!wifiLock.isHeld()) wifiLock.acquire();
        startForeground(1, createNotification("Removing " + romId + "...", 30));
        setupManager.delete(new SetupManager.ProgressCallback() {
            @Override public void onProgress(String m, int p) { updateNotification(m, p); if (callback != null) callback.onProgress(m, p); }
            @Override public void onComplete(boolean s, String m) { finalizeAction(s, m); }
        });
    }

    public void startBackup(String romId, DistroManager dm) {
        Log.i("phosh", "startBackup: " + romId);
        if (isRunning) return;
        isRunning = true;
        setupManager.setDistroManager(dm);
        setupManager.setCurrentDistro(romId);
        if (!wakeLock.isHeld()) wakeLock.acquire(30 * 60 * 1000L); // 30 min max
        if (!wifiLock.isHeld()) wifiLock.acquire();
        startForeground(1, createNotification("Backing up " + romId + "...", 0));
        setupManager.backup(romId, new SetupManager.ProgressCallback() {
            @Override public void onProgress(String m, int p) { updateNotification(m, p); if (callback != null) callback.onProgress(m, p); }
            @Override public void onExtendedProgress(String s, String e, String sz) { if (callback != null) callback.onExtendedProgress(s, e, sz); }
            @Override public void onComplete(boolean s, String m) { finalizeAction(s, m); }
        });
    }

    public void startRestoration(String backupPath, String romId, DistroManager dm) {
        Log.i("phosh", "startRestoration: " + romId);
        if (isRunning) return;
        isRunning = true;
        setupManager.setDistroManager(dm);
        setupManager.setCurrentDistro(romId);
        if (!wakeLock.isHeld()) wakeLock.acquire(30 * 60 * 1000L); // 30 min max
        if (!wifiLock.isHeld()) wifiLock.acquire();
        startForeground(1, createNotification("Restoring " + romId + "...", 0));
        setupManager.restore(backupPath, romId, new SetupManager.ProgressCallback() {
            @Override public void onProgress(String m, int p) { updateNotification(m, p); if (callback != null) callback.onProgress(m, p); }
            @Override public void onExtendedProgress(String s, String e, String sz) { if (callback != null) callback.onExtendedProgress(s, e, sz); }
            @Override public void onComplete(boolean s, String m) { finalizeAction(s, m); }
        });
    }

    private void finalizeAction(boolean success, String message) {
        Log.i("phosh", "finalizeAction: success=" + success + ", message=" + message);
        isRunning = false;
        if (wakeLock.isHeld()) wakeLock.release();
        if (wifiLock.isHeld()) wifiLock.release();
        if (callback != null) callback.onComplete(success, message);
        stopForeground(true);
        stopSelf();
    }

    public void setCallback(ServiceCallback cb) { this.callback = cb; }
    public boolean isRunning() { return isRunning; }
    @Override public IBinder onBind(Intent intent) { return binder; }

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
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setOngoing(true).build();
    }

    private void updateNotification(String text, int progress) {
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(1, createNotification(text, progress));
    }
}
