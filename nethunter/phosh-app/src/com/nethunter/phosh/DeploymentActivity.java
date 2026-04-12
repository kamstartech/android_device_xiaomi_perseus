package com.nethunter.phosh;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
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
    private ProgressBar progressBar;
    private LinearLayout layoutProgress, layoutSuccess;
    
    private String romId, romName;
    private String downloadUrl, archiveFormat, expectedHash;
    private int metadataSizeMb = 0;

    private DeploymentService deploymentService;
    private boolean isBound = false;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            deploymentService = ((DeploymentService.LocalBinder)service).getService();
            isBound = true;
            setupServiceCallback();
            
            if (!deploymentService.isRunning()) {
                if (verifyAndLoadMetadata()) {
                    statusDetail.setText("0.0 MB / " + metadataSizeMb + " MB");
                    startDeployment();
                } else {
                    statusDetail.setText("CRITICAL: Distribution metadata missing.");
                }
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
        // Load distro registry off main thread to avoid ANR from bridge I/O
        new Thread(() -> {
            distroManager.load();
        }).start();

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
            deploymentService.startDeployment(romId, downloadUrl, archiveFormat, expectedHash, distroManager);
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
                    updateTitleByPercent(percent);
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
                    if (success) {
                        updateStepState(R.id.step_patch, false, true, "100%");
                        layoutProgress.setVisibility(View.GONE);
                        layoutSuccess.setVisibility(View.VISIBLE);
                        title.setText("Installation Complete");
                    } else {
                        Toast.makeText(DeploymentActivity.this, "Error: " + message, Toast.LENGTH_LONG).show();
                        finish();
                    }
                });
            }
        });
    }

    private void updateTitleByPercent(int percent) {
        if (percent < 40) title.setText("Downloading " + romName + "...");
        else if (percent < 45) title.setText("Verifying Integrity...");
        else if (percent < 75) title.setText("Extracting " + romName + "...");
        else if (percent < 90) title.setText("Optimizing " + romName + "...");
        else title.setText("Finalizing " + romName + "...");
    }

    private void updateVisualSteps(int percent, String message) {
        if (percent > 0 && percent < 40) {
            int stepP = (percent * 100) / 40;
            updateStepState(R.id.step_download, true, false, stepP + "%");
        } else if (percent >= 40 && percent < 45) {
            updateStepState(R.id.step_download, false, true, "100%");
            // Verification step is implicit in this model
        } else if (percent >= 45 && percent < 75) {
            updateStepState(R.id.step_download, false, true, "100%");
            int stepP = ((percent - 45) * 100) / 30;
            updateStepState(R.id.step_extract, true, false, stepP + "%");
        } else if (percent >= 75 && percent < 90) {
            updateStepState(R.id.step_extract, false, true, "100%");
            int stepP = ((percent - 75) * 100) / 15;
            updateStepState(R.id.step_patch, true, false, stepP + "%");
        } else if (percent >= 90) {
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
        
        findViewById(R.id.btn_finish_dashboard).setOnClickListener(v -> {
            Intent intent = new Intent(this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            startActivity(intent);
            finish();
        });

        findViewById(R.id.btn_boot).setOnClickListener(v -> {
            Toast.makeText(this, "Booting " + romName + "...", Toast.LENGTH_SHORT).show();
            Intent intent = new Intent(this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            startActivity(intent);
            finish();
        });
    }

    private void initSteps() {
        setStepLabel(R.id.step_download, "Download system archive");
        setStepLabel(R.id.step_extract, "Extracting distribution");
        setStepLabel(R.id.step_patch, "Hardware optimization");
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
