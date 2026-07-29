package com.nethunter.phosh;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public class DeploymentActivity extends Activity {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final DistroManager distroManager = new DistroManager();
    
    private TextView title, statusDetail, percentText, speedText, etaText;
    private TextView successMessage, failureMessage;
    private ProgressBar progressBar;
    private LinearLayout layoutProgress, layoutSuccess, layoutFailure;
    private Button btnRetry;
    
    private String romId, romName;
    private String downloadUrl, archiveFormat, expectedHash;
    private String distroType = "chroot";
    private int metadataSizeMb = 0;

    private DeploymentService deploymentService;
    private boolean isBound = false;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            deploymentService = ((DeploymentService.LocalBinder)service).getService();
            isBound = true;

            if (!deploymentService.isRunning()) {
                // Not currently mid-deployment -- any cached completion/progress
                // on the Service belongs to a PREVIOUS (possibly different)
                // distro's already-finished attempt. Clear it BEFORE
                // registering our callback, or setupServiceCallback() ->
                // setCallback() immediately replays that stale state and this
                // screen jumps straight to "Installation Successful" without
                // ever showing real progress for THIS deployment.
                deploymentService.clearCachedState();
                setupServiceCallback();
                if (verifyAndLoadMetadata()) {
                    statusDetail.setText("0.0 MB / " + metadataSizeMb + " MB");
                    startDeployment();
                } else {
                    statusDetail.setText("CRITICAL: Distribution metadata missing.");
                }
            } else {
                // Reattaching to a deployment already in progress (e.g. screen
                // rotation) -- DO replay so the user sees where it stands.
                setupServiceCallback();
            }
        }
        @Override public void onServiceDisconnected(ComponentName name) { isBound = false; }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_deployment);

        romId = getIntent().getStringExtra("rom_id");
        romName = getIntent().getStringExtra("rom_name");
        if (romId == null) romId = "kali";
        
        bindViews();
        initSteps();
        
        distroManager.setContext(this);
        distroManager.load();

        Intent serviceIntent = new Intent(this, DeploymentService.class);
        startService(serviceIntent);
        bindService(serviceIntent, connection, Context.BIND_AUTO_CREATE);
    }

    private boolean verifyAndLoadMetadata() {
        try {
            InputStream is = getResources().openRawResource(R.raw.distros);
            byte[] buffer = new byte[is.available()];
            is.read(buffer);
            is.close();
            JSONArray array = new JSONArray(new String(buffer, StandardCharsets.UTF_8));
            
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.getJSONObject(i);
                if (obj.getString("id").equalsIgnoreCase(romId)) {
                    this.downloadUrl = obj.optString("url");
                    this.archiveFormat = obj.optString("archive_format");
                    this.metadataSizeMb = obj.optInt("size_mb", 0);
                    this.expectedHash = obj.optString("sha256");
                    this.romName = obj.optString("name");
                    this.distroType = obj.optString("type", "chroot");
                    return (downloadUrl != null && !downloadUrl.isEmpty());
                }
                if (obj.has("variants")) {
                    JSONArray variants = obj.getJSONArray("variants");
                    for (int j = 0; j < variants.length(); j++) {
                        JSONObject v = variants.getJSONObject(j);
                        if (v.getString("id").equalsIgnoreCase(romId)) {
                            this.downloadUrl = v.optString("url");
                            this.archiveFormat = v.optString("format");
                            this.metadataSizeMb = v.optInt("size_mb", 0);
                            this.expectedHash = v.optString("sha256");
                            this.romName = v.optString("name");
                            this.distroType = v.optString("type", obj.optString("type", "chroot"));
                            return (downloadUrl != null && !downloadUrl.isEmpty());
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e("Deployment", "Metadata parse error", e);
        }
        return false;
    }

    private void startDeployment() {
        if (!isNetworkAvailable()) {
            statusDetail.setText("Waiting for network connection...");
            handler.postDelayed(this::startDeployment, 3000);
            return;
        }
        if (isBound && deploymentService != null) {
            deploymentService.startDeployment(romId, downloadUrl, archiveFormat, expectedHash, distroManager, distroType);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (isBound) unbindService(connection);
    }

    private void setupServiceCallback() {
        deploymentService.setCallback(new DeploymentService.ServiceCallback() {
            @Override
            public void onProgress(String message, int percent) {
                handler.post(() -> {
                    progressBar.setProgress(percent);
                    percentText.setText(percent + "%");
                    title.setText(message);
                    updateVisualSteps(percent, message);
                });
            }
            @Override
            public void onExtendedProgress(String speed, String eta, String sizeInfo) {
                handler.post(() -> {
                    if (speedText != null) speedText.setText(speed);
                    if (etaText != null) etaText.setText(eta);
                    if (statusDetail != null) statusDetail.setText(sizeInfo);
                });
            }
            @Override
            public void onComplete(boolean success, String message) {
                handler.post(() -> {
                    updateStepState(R.id.step_patch, false, true, "100%");
                    layoutProgress.setVisibility(View.GONE);
                    if (success) {
                        layoutSuccess.setVisibility(View.VISIBLE);
                        successMessage.setText(message);
                        // Request battery optimization exemption (API 23+)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            Intent batteryIntent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                            batteryIntent.setData(android.net.Uri.parse("package:" + getPackageName()));
                            try {
                                startActivity(batteryIntent);
                            } catch (Exception ignored) {
                                // Some devices/ROMs block this intent silently
                            }
                        }
                    } else {
                        layoutFailure.setVisibility(View.VISIBLE);
                        failureMessage.setText(message);
                    }
                });
            }
        });
    }

    private void updateVisualSteps(int percent, String message) {
        if (percent > 0 && percent < 40) {
            int stepP = (percent * 100) / 40;
            updateStepState(R.id.step_download, true, false, stepP + "%");
        } else if (percent >= 40 && percent < 43) {
            updateStepState(R.id.step_download, false, true, "100%");
        } else if (percent >= 43 && percent < 68) {
            updateStepState(R.id.step_download, false, true, "100%");
            int stepP = ((percent - 43) * 100) / 25;
            updateStepState(R.id.step_extract, true, false, stepP + "%");
        } else if (percent >= 68 && percent < 88) {
            updateStepState(R.id.step_extract, false, true, "100%");
            int stepP = ((percent - 68) * 100) / 20;
            updateStepState(R.id.step_patch, true, false, stepP + "%");
        } else if (percent >= 88) {
            updateStepState(R.id.step_patch, false, true, "100%");
        }
    }

    private void bindViews() {
        title = findViewById(R.id.deploy_title);
        statusDetail = findViewById(R.id.deploy_status_detail);
        percentText = findViewById(R.id.deploy_overall_percent);
        progressBar = findViewById(R.id.deploy_main_progress);
        speedText = findViewById(R.id.deploy_io_speed);
        etaText = findViewById(R.id.deploy_time_remaining);
        layoutProgress = findViewById(R.id.layout_progress);
        layoutSuccess = findViewById(R.id.layout_success);
        layoutFailure = findViewById(R.id.layout_failure);
        successMessage = findViewById(R.id.success_message);
        failureMessage = findViewById(R.id.failure_message);
        btnRetry = findViewById(R.id.btn_retry);
        
        findViewById(R.id.btn_boot).setOnClickListener(v -> {
            DistroManager.DistroConfig dcCheck = distroManager.getDistro(romId);
            if (dcCheck != null && dcCheck.isHalium()) {
                DialogHelper.showConfirmDialog(
                    this,
                    "Boot into " + dcCheck.getFriendlyName() + "?",
                    "The device will restart directly into " + dcCheck.getFriendlyName() + ". Android will not be running until you reboot back.",
                    "REBOOT NOW",
                    R.drawable.ic_play_arrow,
                    R.color.red,
                    () -> {
                        // Stopping services before the actual reboot takes
                        // several seconds -- a Toast alone disappears well
                        // before that ends, leaving the screen looking frozen
                        // right when the user most wants confirmation
                        // something is happening.
                        DialogHelper.showBlockingProgressDialog(this, "Rebooting into " + dcCheck.getFriendlyName() + "...");
                        new Thread(() -> runCommand("echo 'reboot hybridos," + dcCheck.name + "' | nc 127.0.0.1 30000")).start();
                    }
                );
                return;
            }
            Toast.makeText(this, "Starting " + romName + "...", Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                DistroManager.DistroConfig dc = distroManager.getDistro(romId);
                if (dc != null) {
                    distroManager.setActiveDistro(dc.name);
                    runCommand("echo 'nethunter-service --distro " + dc.name + " start' | nc 127.0.0.1 30000");
                    runCommand("setprop ctl.start nethunter-initializer");
                } else {
                    // Fallback: start by name even without config object
                    runCommand("echo 'nethunter-service --distro " + romId + " start' | nc 127.0.0.1 30000");
                    runCommand("setprop ctl.start nethunter-initializer");
                }
                try { Thread.sleep(2000); } catch (InterruptedException ignored) {}
                handler.post(() -> {
                    startActivity(new Intent(this, PhoshDisplayActivity.class));
                    finish();
                });
            }).start();
        });

        findViewById(R.id.btn_finish_dashboard).setOnClickListener(v -> {
            Intent intent = new Intent(this, MainActivity.class);
            // REORDER_TO_FRONT alone leaves this (finished) Activity and
            // whatever Activity launched it (e.g. RomDetailsActivity, showing
            // whatever state it was in before this deployment) still on the
            // back stack underneath -- pressing system-back from MainActivity
            // would walk straight into a stale screen. CLEAR_TOP removes
            // everything above the existing MainActivity instance instead.
            intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(intent);
            finish();
        });

        btnRetry.setOnClickListener(v -> {
            // Reset UI to initial state
            layoutFailure.setVisibility(View.GONE);
            layoutProgress.setVisibility(View.VISIBLE);
            progressBar.setProgress(0);
            percentText.setText("0%");
            statusDetail.setText("-- MB / -- MB");
            speedText.setText("0.0 MB/s");
            etaText.setText("ETA: --:--");
            title.setText("System Deployment");
            // Reset step indicators to pending
            updateStepState(R.id.step_download, false, false, "0%");
            updateStepState(R.id.step_extract, false, false, "0%");
            updateStepState(R.id.step_patch, false, false, "0%");
            // Re-read metadata and start fresh
            if (verifyAndLoadMetadata()) {
                startDeployment();
            }
        });

        findViewById(R.id.btn_fail_dashboard).setOnClickListener(v -> {
            Intent intent = new Intent(this, MainActivity.class);
            // REORDER_TO_FRONT alone leaves this (finished) Activity and
            // whatever Activity launched it (e.g. RomDetailsActivity, showing
            // whatever state it was in before this deployment) still on the
            // back stack underneath -- pressing system-back from MainActivity
            // would walk straight into a stale screen. CLEAR_TOP removes
            // everything above the existing MainActivity instance instead.
            intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(intent);
            finish();
        });
    }

    private void runCommand(String cmd) {
        try { Runtime.getRuntime().exec(new String[]{"sh", "-c", cmd}).waitFor(); } catch (Exception ignored) {}
    }

    private void initSteps() {
        setStepLabel(R.id.step_download, "Download system archive");
        setStepLabel(R.id.step_extract, "Extracting distribution");
        setStepLabel(R.id.step_patch, "Post-deploy setup");
        View lastStep = findViewById(R.id.step_patch);
        if (lastStep != null) lastStep.findViewById(R.id.step_line).setVisibility(View.GONE);
    }

    private void setStepLabel(int id, String label) {
        View v = findViewById(id);
        if (v != null) ((TextView)v.findViewById(R.id.step_text)).setText(label);
    }

    private void updateStepState(int stepId, boolean isActive, boolean isDone, String percentage) {
        View step = findViewById(stepId);
        if (step == null) return;
        View circle = step.findViewById(R.id.step_circle);
        TextView text = step.findViewById(R.id.step_text);
        View line = step.findViewById(R.id.step_line);
        TextView percent = step.findViewById(R.id.step_percentage);
        
        if (isDone) {
            circle.setBackgroundResource(R.drawable.step_circle_done);
            text.setTextColor(getResources().getColor(R.color.text_primary));
            text.setAlpha(1.0f);
            percent.setVisibility(View.VISIBLE);
            percent.setText(percentage);
            percent.setTextColor(getResources().getColor(R.color.text_muted));
            if (line != null) { line.setBackgroundColor(getResources().getColor(R.color.primary)); line.setAlpha(1.0f); }
        } else if (isActive) {
            circle.setBackgroundResource(R.drawable.step_circle_active);
            text.setTextColor(getResources().getColor(R.color.primary));
            text.setAlpha(1.0f);
            percent.setVisibility(View.VISIBLE);
            percent.setText(percentage);
            percent.setTextColor(getResources().getColor(R.color.primary));
            if (line != null) { line.setBackgroundColor(getResources().getColor(R.color.divider)); line.setAlpha(0.3f); }
        } else {
            circle.setBackgroundResource(R.drawable.step_circle_pending);
            text.setTextColor(getResources().getColor(R.color.text_muted));
            text.setAlpha(0.5f);
            percent.setVisibility(View.INVISIBLE);
            if (line != null) { line.setBackgroundColor(getResources().getColor(R.color.divider)); line.setAlpha(0.3f); }
        }
    }

    private boolean isNetworkAvailable() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkInfo activeNetwork = cm.getActiveNetworkInfo();
        return activeNetwork != null && activeNetwork.isConnectedOrConnecting();
    }
}
