package com.nethunter.phosh;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.CheckBox;
import android.widget.Toast;

import com.google.android.material.button.MaterialButton;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.view.animation.LinearInterpolator;

public class RomDetailsActivity extends Activity {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final DistroManager distroManager = new DistroManager();
    private final StatusManager statusManager = new StatusManager();
    
    private String romId;
    private String romName;
    private JSONObject fullRomData;
    private DistroManager.DistroConfig config;

    private DeploymentService deploymentService;
    private boolean isBound = false;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            DeploymentService.LocalBinder binder = (DeploymentService.LocalBinder) service;
            deploymentService = binder.getService();
            deploymentService.setCallback(new DeploymentService.ServiceCallback() {
                @Override
                public void onProgress(String message, int percent) {}
                @Override
                public void onExtendedProgress(String speed, String eta, String sizeInfo) {}
                @Override
                public void onComplete(boolean success, String message) {
                    handler.post(() -> {
                        if (success) {
                            Toast.makeText(RomDetailsActivity.this, message, Toast.LENGTH_SHORT).show();
                            // Reload distro state and refresh UI
                            new Thread(() -> {
                                distroManager.load();
                                handler.post(() -> {
                                    config = distroManager.getDistro(romId);
                                    setupDetails();
                                });
                            }).start();
                        } else {
                            Toast.makeText(RomDetailsActivity.this, "Error: " + message, Toast.LENGTH_LONG).show();
                        }
                    });
                }
            });
            isBound = true;
        }
        @Override
        public void onServiceDisconnected(ComponentName name) {
            isBound = false;
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_rom_details);

        romId = getIntent().getStringExtra("rom_id");
        romName = getIntent().getStringExtra("rom_name");

        distroManager.setContext(this);

        setupInitialState();

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());

        Intent serviceIntent = new Intent(this, DeploymentService.class);
        bindService(serviceIntent, connection, Context.BIND_AUTO_CREATE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Re-fetch on every return to this screen, not just on first creation --
        // otherwise installing/deleting this distro from DeploymentActivity and
        // coming back (e.g. via the system back button) shows a config/status
        // frozen at whatever it was when this Activity was first created.
        // Deliberately does NOT call setupInitialState() first: that would flash
        // the skeleton loaders on every trivial resume (app-switch, notification
        // shade) even when nothing changed. The current view stays as-is until
        // setupDetails() swaps in fresh data.
        refreshDistroData();
    }

    private void refreshDistroData() {
        // Load distro registry off main thread to avoid ANR from bridge I/O
        new Thread(() -> {
            distroManager.load();
            handler.post(() -> {
                statusManager.setDistroManager(distroManager);
                config = distroManager.getDistro(romId);
                setupDetails();
            });
        }).start();
    }

    private void setupInitialState() {
        ((TextView)findViewById(R.id.monitor_title)).setText(romName);
        ((TextView)findViewById(R.id.detail_name)).setText(romName);
        
        // Show Skeletons
        View techSkel = findViewById(R.id.tech_grid_skeleton);
        View changeSkel = findViewById(R.id.changelog_skeleton);
        View varSkel = findViewById(R.id.variants_skeleton);
        
        techSkel.setVisibility(View.VISIBLE);
        changeSkel.setVisibility(View.VISIBLE);
        varSkel.setVisibility(View.VISIBLE);
        
        startPulseAnimation(techSkel);
        startPulseAnimation(changeSkel);
        startPulseAnimation(varSkel);
        
        // Hide Actuals
        findViewById(R.id.tech_grid_actual).setVisibility(View.GONE);
        findViewById(R.id.card_changelog_container).setVisibility(View.GONE);
        findViewById(R.id.variants_container).setVisibility(View.GONE);
        findViewById(R.id.card_package_details_container).setVisibility(View.GONE);
        findViewById(R.id.btn_deploy).setVisibility(View.GONE);
    }

    private void startPulseAnimation(View v) {
        if (v == null) return;
        AlphaAnimation pulse = new AlphaAnimation(0.3f, 0.7f);
        pulse.setDuration(1000);
        pulse.setInterpolator(new LinearInterpolator());
        pulse.setRepeatCount(Animation.INFINITE);
        pulse.setRepeatMode(Animation.REVERSE);
        v.startAnimation(pulse);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (isBound) unbindService(connection);
    }

    private void setupDetails() {
        int logoRes = getLogoRes(romId);
        ImageView logo = findViewById(R.id.detail_logo);
        TextView initial = findViewById(R.id.detail_initial);
        if (logoRes != 0) {
            logo.setImageResource(logoRes);
            logo.setVisibility(View.VISIBLE);
            initial.setVisibility(View.GONE);
        } else {
            initial.setText(romName != null ? romName.substring(0, 1).toUpperCase() : "?");
            logo.setVisibility(View.GONE);
            initial.setVisibility(View.VISIBLE);
        }

        new Thread(() -> {
            String base = "Linux";
            String kernel = "Namespace";
            String arch = "AArch64";
            String format = "tar.xz";
            String changelog = "• Optimized HybridOS Namespace Support\n• Injected LibHybris compatibility layer\n• Resolved GLES3 hardware acceleration\n• Automated deployment via kexec";
            
            List<VariantInfo> variantsToQuery = new ArrayList<>();
            
            try {
                InputStream is = getResources().openRawResource(R.raw.distros);
                JSONArray array = new JSONArray(new String(readStream(is), StandardCharsets.UTF_8));
                boolean found = false;
                for (int i = 0; i < array.length(); i++) {
                    JSONObject obj = array.getJSONObject(i);
                    if (obj.getString("id").equalsIgnoreCase(romId)) {
                        fullRomData = obj;
                        if (obj.has("variants")) {
                            // Multiple variants can be genuinely different operating
                            // systems (Ubuntu Desktop vs. Ubuntu Touch) -- the
                            // entry-level tagline/kernel aren't reliably true for
                            // all of them, so omit rather than show a guess. Each
                            // variant's own accurate info is shown per-row instead
                            // (see renderPackageDetails()).
                            base = null;
                            kernel = null;
                            JSONArray vars = obj.getJSONArray("variants");
                            for (int j = 0; j < vars.length(); j++) {
                                JSONObject v = vars.getJSONObject(j);
                                variantsToQuery.add(new VariantInfo(
                                        v.getString("id"),
                                        v.getString("name"),
                                        v.getString("url"),
                                        v.getString("format"),
                                        v.optString("target_distro", obj.getString("id")),
                                        v.optInt("size_mb", 0),
                                        v.optString("tagline", null)));
                            }
                        } else {
                            base = obj.optString("tagline", null);
                            if (base != null) base = base.replace("Base: ", "");
                            kernel = obj.optString("kernel", null);
                            variantsToQuery.add(new VariantInfo(
                                    obj.getString("id"),
                                    obj.getString("name"),
                                    obj.getString("url"),
                                    obj.getString("archive_format"),
                                    obj.optString("target_distro", obj.getString("id")),
                                    obj.optInt("size_mb", 0),
                                    obj.optString("tagline", null)));
                        }
                        found = true;
                        break;
                    }
                    if (obj.has("variants")) {
                        JSONArray vars = obj.getJSONArray("variants");
                        for (int j = 0; j < vars.length(); j++) {
                            JSONObject v = vars.getJSONObject(j);
                            if (v.getString("id").equalsIgnoreCase(romId)) {
                                fullRomData = obj;
                                // Prefer the variant's own tagline (accurate for
                                // this specific OS) over the parent's, which may
                                // only be true for a different variant.
                                base = v.optString("tagline", obj.optString("tagline", null));
                                if (base != null) base = base.replace("Base: ", "");
                                kernel = obj.optString("kernel", null);
                                variantsToQuery.add(new VariantInfo(
                                        v.getString("id"),
                                        v.getString("name"),
                                        v.getString("url"),
                                        v.getString("format"),
                                        v.optString("target_distro", obj.getString("id")),
                                        v.optInt("size_mb", 0),
                                        v.optString("tagline", null)));
                                found = true;
                                break;
                            }
                        }
                    }
                    if (found) break;
                }

                for (VariantInfo vi : variantsToQuery) {
                    if (vi.url.startsWith("urlresolver:")) {
                        // Not a real URL -- resolved dynamically at deploy time
                        // (see SetupManager.deploy()/UbportsRootfsResolver). A
                        // HEAD request against it always throws, which used to
                        // mark it OFFLINE and unclickable. Use the size_mb
                        // already declared in distros.json instead of probing.
                        vi.isAvailable = true;
                        vi.size = vi.staticSizeMb > 0 ? (vi.staticSizeMb + " MB") : "Resolved at install";
                        // No HEAD request means no real Last-Modified date -- say
                        // so rather than leaving the "Checking..." placeholder
                        // shown forever.
                        vi.date = "Determined at install time";
                        continue;
                    }
                    try {
                        HttpURLConnection conn = (HttpURLConnection) new URL(vi.url).openConnection();
                        conn.setRequestMethod("HEAD");
                        conn.setConnectTimeout(3000);
                        conn.connect();
                        long len = conn.getContentLength();
                        long date = conn.getLastModified();
                        if (len > 0) vi.size = String.format(Locale.getDefault(), "%.1f MB", len / (1024.0 * 1024.0));
                        if (date > 0) vi.date = new SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(new Date(date));
                        vi.isAvailable = (conn.getResponseCode() == 200);
                        conn.disconnect();
                    } catch (Exception e) { vi.isAvailable = false; }
                }
            } catch (Exception ignored) {}

            boolean isInstalled = false;
            boolean isRunning = false;

            if (config != null) {
                arch = config.arch != null ? config.arch : arch;
                format = config.archiveFormat != null ? config.archiveFormat : format;
                if ("installed".equals(config.status)) {
                    isInstalled = true;
                    String activeTarget = getActiveSymlinkTargetSync();
                    boolean isMounted = isRootfsMountedSync();
                    isRunning = isMounted && (activeTarget != null && activeTarget.equalsIgnoreCase(config.path));
                    if (!isRunning) isRunning = statusManager.isNamespaceRunningStatic(config.name);

                    String osRelease = distroManager.readDistroFile(config.name, "/etc/os-release");
                    if (osRelease != null) {
                        for (String line : osRelease.split("\n")) {
                            if (line.startsWith("PRETTY_NAME=")) { base = line.split("=")[1].replace("\"", ""); break; }
                        }
                    }
                    String procVer = distroManager.readDistroFile(config.name, "/proc/version");
                    if (procVer != null) {
                        String[] parts = procVer.split(" ");
                        if (parts.length > 2) kernel = parts[2];
                    }
                }
            }

            final String finalBase = base;
            final String finalKernel = kernel;
            final String finalArch = arch;
            final String finalChangelog = changelog;
            final List<VariantInfo> finalVariants = variantsToQuery;
            final boolean finalInstalled = isInstalled;
            final boolean finalRunning = isRunning;

            handler.post(() -> {
                findViewById(R.id.tech_grid_skeleton).clearAnimation();
                findViewById(R.id.tech_grid_skeleton).setVisibility(View.GONE);
                findViewById(R.id.tech_grid_actual).setVisibility(View.VISIBLE);
                
                setupTechItem(R.id.tech_base, "BASE", finalBase);
                setupTechItem(R.id.tech_kernel, "KERNEL", finalKernel);
                setupTechItem(R.id.tech_ui, "DE/UI", "Phosh");

                setupChangelogCard(finalChangelog);
                renderPackageDetails(finalVariants, finalArch);
                
                MaterialButton mainBtn = findViewById(R.id.btn_deploy);
                mainBtn.setVisibility(View.VISIBLE);

                if (finalInstalled) {
                    View chrootBtn = findViewById(R.id.btn_action_chroot);
                    View deleteBtn = findViewById(R.id.btn_action_delete);
                    View backupBtn = findViewById(R.id.btn_action_backup);

                    if (finalRunning) {
                        mainBtn.setText("CONNECT");
                        mainBtn.setOnClickListener(v -> launchDisplay());
                        findViewById(R.id.btn_action_stop).setVisibility(View.VISIBLE);
                        chrootBtn.setEnabled(true);
                        chrootBtn.setAlpha(1.0f);
                        
                        // Disable Delete/Backup while running
                        deleteBtn.setEnabled(false);
                        deleteBtn.setAlpha(0.4f);
                        backupBtn.setEnabled(false);
                        backupBtn.setAlpha(0.4f);
                    } else {
                        mainBtn.setText(config.isHalium() ? "BOOT" : "START");
                        mainBtn.setOnClickListener(v -> {
                            if (config.isHalium()) {
                                bootIntoHalium(config);
                                return;
                            }
                            new Thread(() -> {
                                String runningName = statusManager.getRunningDistroSync();
                                handler.post(() -> {
                                    if (runningName != null && !runningName.equalsIgnoreCase(config.name)) {
                                        DialogHelper.showConfirmDialog(this, "Switch Distribution?", "The system '" + runningName + "' is currently active. Starting '" + config.name + "' will automatically stop the current one. Continue?", "STOP & SWITCH", R.drawable.ic_stop, R.color.red, () -> startDistro(config));
                                    } else startDistro(config);
                                });
                            }).start();
                        });
                        findViewById(R.id.btn_action_stop).setVisibility(View.GONE);
                        chrootBtn.setEnabled(false);
                        chrootBtn.setAlpha(0.4f);

                        // Enable Delete/Backup while stopped
                        deleteBtn.setEnabled(true);
                        deleteBtn.setAlpha(1.0f);
                        backupBtn.setEnabled(true);
                        backupBtn.setAlpha(1.0f);
                    }
                    findViewById(R.id.layout_system_actions).setVisibility(View.VISIBLE);
                    setupActionListeners(config);
                } else {
                    mainBtn.setText("DEPLOY SYSTEM");
                    mainBtn.setOnClickListener(v -> handleDeployClick());
                }
            });
        }).start();
    }

    private String getActiveSymlinkTargetSync() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c", "echo 'readlink /data/.stowaway/active' | nc 127.0.0.1 30000"});
            BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line = reader.readLine();
            p.waitFor();
            if (line != null && !line.isEmpty()) {
                String target = line.trim();
                return target.contains("/") ? target.substring(target.lastIndexOf('/') + 1) : target;
            }
        } catch (Exception ignored) {}
        return null;
    }

    private boolean isRootfsMountedSync() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c", "mount | grep /data/rootfs"});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line = r.readLine();
            p.waitFor();
            return line != null && !line.isEmpty();
        } catch (Exception e) { return false; }
    }

    private void renderPackageDetails(List<VariantInfo> variants, String arch) {
        LinearLayout variantsContainer = findViewById(R.id.variants_container);
        View variantsSkeleton = findViewById(R.id.variants_skeleton);
        View legacyCardContainer = findViewById(R.id.card_package_details_container);
        variantsSkeleton.clearAnimation();
        variantsContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);

        if (config != null && "installed".equals(config.status)) {
            variantsSkeleton.setVisibility(View.GONE);
            variantsContainer.setVisibility(View.VISIBLE);
            legacyCardContainer.setVisibility(View.GONE);
            TextView sectionHeader = new TextView(this);
            sectionHeader.setText("SYSTEM INFORMATION");
            sectionHeader.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f);
            sectionHeader.setLetterSpacing(0.1f);
            sectionHeader.setTextColor(getResources().getColor(R.color.text_muted));
            sectionHeader.setPadding(8, 32, 0, 16);
            variantsContainer.addView(sectionHeader);
            View card = inflater.inflate(R.layout.comp_glass_card, variantsContainer, false);
            ((TextView)card.findViewById(R.id.card_header_title)).setText("ACTIVE RUNTIME");
            LinearLayout wrapper = card.findViewById(R.id.card_content_wrapper);
            wrapper.removeAllViews();
            setupRow(inflater, wrapper, "Root FS", "/data/rootfs");
            addDivider(wrapper);
            setupRow(inflater, wrapper, "Source Path", config.getAbsolutePath());
            addDivider(wrapper);
            String activeTarget = getActiveSymlinkTargetSync();
            boolean isMounted = isRootfsMountedSync();
            String status = (isMounted && activeTarget != null && activeTarget.equalsIgnoreCase(config.path)) ? "ACTIVE" : "INACTIVE";
            setupRow(inflater, wrapper, "Mount Status", status);
            addDivider(wrapper);
            setupCheckboxRow(inflater, wrapper, "Auto-boot at startup", config.autoBoot, isChecked -> {
                distroManager.setAutoBoot(config.name, isChecked);
                Toast.makeText(this, "Auto-boot " + (isChecked ? "enabled" : "disabled") + " for " + config.name, Toast.LENGTH_SHORT).show();
            });
            variantsContainer.addView(card);
            return;
        }

        if (variants.isEmpty()) {
            variantsSkeleton.setVisibility(View.GONE);
            variantsContainer.setVisibility(View.GONE);
            legacyCardContainer.setVisibility(View.VISIBLE);
            return;
        }

        variantsSkeleton.setVisibility(View.GONE);
        variantsContainer.setVisibility(View.VISIBLE);
        legacyCardContainer.setVisibility(View.GONE);
        TextView sectionHeader = new TextView(this);
        sectionHeader.setText("AVAILABLE VARIANTS");
        sectionHeader.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f);
        sectionHeader.setLetterSpacing(0.1f);
        sectionHeader.setTextColor(getResources().getColor(R.color.text_muted));
        sectionHeader.setPadding(8, 32, 0, 16);
        variantsContainer.addView(sectionHeader);
        for (VariantInfo vi : variants) {
            View card = inflater.inflate(R.layout.comp_glass_card, variantsContainer, false);
            ((TextView)card.findViewById(R.id.card_header_title)).setText(vi.name.toUpperCase());
            LinearLayout wrapper = card.findViewById(R.id.card_content_wrapper);
            wrapper.removeAllViews();
            if (vi.tagline != null && !vi.tagline.isEmpty()) {
                View taglineRow = inflater.inflate(R.layout.detail_row_item, wrapper, false);
                ((TextView)taglineRow.findViewById(R.id.row_label)).setText("Base");
                ((TextView)taglineRow.findViewById(R.id.row_value)).setText(vi.tagline);
                wrapper.addView(taglineRow);
                addDivider(wrapper);
            }
            View vRow = inflater.inflate(R.layout.detail_row_item, wrapper, false);
            TextView label = vRow.findViewById(R.id.row_label);
            TextView val = vRow.findViewById(R.id.row_value);
            label.setText("Package Status");
            val.setText(vi.isAvailable ? (vi.size + " • " + vi.format.toUpperCase()) : "OFFLINE");
            if (!vi.isAvailable) { val.setTextColor(getResources().getColor(R.color.red)); wrapper.setAlpha(0.6f); }
            else { wrapper.setOnClickListener(v -> launchDeployment(vi.id, vi.name, vi.targetDistro)); wrapper.setFocusable(true); wrapper.setClickable(true); }
            wrapper.addView(vRow);
            if (vi.isAvailable) {
                addDivider(wrapper);
                View buildRow = inflater.inflate(R.layout.detail_row_item, wrapper, false);
                ((TextView)buildRow.findViewById(R.id.row_label)).setText("Remote Build");
                ((TextView)buildRow.findViewById(R.id.row_value)).setText(vi.date);
                wrapper.addView(buildRow);
                addDivider(wrapper);
                View archRow = inflater.inflate(R.layout.detail_row_item, wrapper, false);
                ((TextView)archRow.findViewById(R.id.row_label)).setText("Architecture");
                ((TextView)archRow.findViewById(R.id.row_value)).setText(arch.toUpperCase());
                wrapper.addView(archRow);
                TextView hint = new TextView(this);
                hint.setText("Tap card to begin deployment");
                hint.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11f);
                hint.setTextColor(getResources().getColor(R.color.primary));
                hint.setGravity(android.view.Gravity.CENTER);
                hint.setPadding(0, 24, 0, 8);
                wrapper.addView(hint);
            }
            variantsContainer.addView(card);
        }
    }

    private void setupCheckboxRow(LayoutInflater inflater, LinearLayout wrapper, String label, boolean checked, OnCheckedChangeListener listener) {
        View row = inflater.inflate(R.layout.detail_row_item, wrapper, false);
        ((TextView)row.findViewById(R.id.row_label)).setText(label);
        
        // Hide standard value text, add CheckBox
        row.findViewById(R.id.row_value).setVisibility(View.GONE);
        CheckBox cb = new CheckBox(this);
        cb.setChecked(checked);
        cb.setOnCheckedChangeListener((buttonView, isChecked) -> listener.onCheckedChanged(isChecked));
        
        // Style it to match the right-aligned value
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cb.setLayoutParams(lp);
        ((LinearLayout)row).addView(cb);
        
        wrapper.addView(row);
    }

    private interface OnCheckedChangeListener {
        void onCheckedChanged(boolean isChecked);
    }

    private void setupRow(LayoutInflater inflater, LinearLayout wrapper, String label, String value) {
        View row = inflater.inflate(R.layout.detail_row_item, wrapper, false);
        ((TextView)row.findViewById(R.id.row_label)).setText(label);
        ((TextView)row.findViewById(R.id.row_value)).setText(value);
        wrapper.addView(row);
    }

    private byte[] readStream(InputStream is) throws Exception {
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int r;
        while ((r = is.read(buf)) != -1) bo.write(buf, 0, r);
        return bo.toByteArray();
    }

    private void handleDeployClick() {
        if (fullRomData != null && fullRomData.has("variants")) showThemedVariantDialog();
        else launchDeployment(romId, romName, fullRomData != null ? fullRomData.optString("target_distro", romId) : romId);
    }

    private void showThemedVariantDialog() {
        try {
            JSONArray variants = fullRomData.getJSONArray("variants");
            LayoutInflater inflater = LayoutInflater.from(this);
            View dialogView = inflater.inflate(R.layout.dialog_variants_container, null);
            LinearLayout list = dialogView.findViewById(R.id.variants_list);
            AlertDialog dialog = new AlertDialog.Builder(this).setView(dialogView).create();
            if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            for (int i = 0; i < variants.length(); i++) {
                JSONObject v = variants.getJSONObject(i);
                View item = inflater.inflate(R.layout.dialog_variant_item, list, false);
                ((TextView)item.findViewById(R.id.variant_name)).setText(v.getString("name"));
                ((TextView)item.findViewById(R.id.variant_description)).setText(v.optString("id").contains("touch") ? "Mobile-Optimized / Halium" : "Desktop Environment / ARM64");
                final String vid = v.getString("id");
                final String vname = v.getString("name");
                final String targetDistro = v.optString("target_distro", romId);
                item.setOnClickListener(view -> { dialog.dismiss(); launchDeployment(vid, vname, targetDistro); });
                list.addView(item);
            }
            dialogView.findViewById(R.id.btn_close_dialog).setOnClickListener(v -> dialog.dismiss());
            dialog.show();
        } catch (Exception e) {}
    }

    private void launchDeployment(String id, String name, String targetDistro) {
        Intent intent = new Intent(this, DeploymentActivity.class);
        intent.putExtra("rom_id", id);
        intent.putExtra("rom_name", name);
        intent.putExtra("target_distro", targetDistro);
        startActivity(intent);
    }

    private void setupChangelogCard(String changelog) {
        View skeleton = findViewById(R.id.changelog_skeleton);
        skeleton.clearAnimation();
        skeleton.setVisibility(View.GONE);
        View container = findViewById(R.id.card_changelog_container);
        container.setVisibility(View.VISIBLE);
        View card = findViewById(R.id.card_changelog);
        ((TextView)card.findViewById(R.id.card_header_title)).setText("Changelog");
        LinearLayout wrapper = card.findViewById(R.id.card_content_wrapper);
        wrapper.removeAllViews();
        TextView tv = new TextView(this);
        tv.setText(changelog);
        tv.setTextColor(getResources().getColor(R.color.text_secondary));
        tv.setTextSize(13f);
        tv.setLineSpacing(6f, 1.2f);
        wrapper.addView(tv);
    }

    private void addDivider(LinearLayout wrapper) {
        View div = new View(this);
        div.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
        div.setBackgroundColor(getResources().getColor(R.color.divider));
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams)div.getLayoutParams();
        lp.setMargins(0, 16, 0, 16);
        wrapper.addView(div);
    }

    private void startDistro(DistroManager.DistroConfig distro) {
        Toast.makeText(this, "Starting " + distro.name + "...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            distroManager.setActiveDistro(distro.name);
            runCommand("echo 'nethunter-service --distro " + distro.name + " start' | nc 127.0.0.1 30000");
            runCommand("setprop ctl.start nethunter-initializer");
            try { Thread.sleep(2000); } catch (Exception ignored) {}
            handler.post(this::setupDetails);
        }).start();
    }

    private void bootIntoHalium(DistroManager.DistroConfig distro) {
        DialogHelper.showConfirmDialog(
            this,
            "Boot into " + distro.getFriendlyName() + "?",
            "The device will restart directly into " + distro.getFriendlyName() + ". Android will not be running until you reboot back.",
            "REBOOT NOW",
            R.drawable.ic_play_arrow,
            R.color.red,
            () -> {
                // Stopping services before the actual reboot takes several
                // seconds -- a Toast alone disappears well before that ends,
                // leaving the screen looking frozen right when the user most
                // wants confirmation something is happening.
                DialogHelper.showBlockingProgressDialog(this, "Rebooting into " + distro.getFriendlyName() + "...");
                new Thread(() -> runCommand("echo 'reboot hybridos," + distro.name + "' | nc 127.0.0.1 30000")).start();
            }
        );
    }

    private void stopDistro(DistroManager.DistroConfig distro) {
        Toast.makeText(this, "Stopping " + distro.name + "...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            runCommand("echo 'nethunter-service --distro " + distro.name + " stop' | nc 127.0.0.1 30000");
            try { Thread.sleep(2000); } catch (Exception ignored) {}
            handler.post(this::setupDetails);
        }).start();
    }

    private void setupActionListeners(DistroManager.DistroConfig config) {
        findViewById(R.id.btn_action_stop).setOnClickListener(v -> stopDistro(config));
        findViewById(R.id.btn_action_delete).setOnClickListener(v -> {
            DialogHelper.showConfirmDialog(this, "Delete " + config.getFriendlyName(), "This will completely remove the distribution and all data inside it. This action cannot be undone.", "DELETE SYSTEM", android.R.drawable.ic_menu_delete, R.color.red, () -> {
                if (isBound && deploymentService != null) {
                    if (deploymentService.isRunning()) {
                        Toast.makeText(this, "Another operation is in progress, please wait", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    deploymentService.startRemoval(config.name, distroManager);
                    Toast.makeText(this, "Removal started...", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, "Service not ready, please try again", Toast.LENGTH_SHORT).show();
                }
            });
        });
        findViewById(R.id.btn_action_backup).setOnClickListener(v -> {
            Intent intent = new Intent(this, BackupActivity.class);
            intent.putExtra("start_backup", config.name);
            startActivity(intent);
        });
        findViewById(R.id.btn_action_chroot).setOnClickListener(v -> launchChrootTerminal(config.name));
    }

    private void launchChrootTerminal(String distroName) {
        Intent intent = new Intent(this, TerminalActivity.class);
        intent.putExtra("distro_name", distroName);
        startActivity(intent);
    }

    private void setupTechItem(int id, String label, String value) {
        View v = findViewById(id);
        if (v == null) return;
        if (value == null || value.isEmpty()) {
            // Genuinely don't know this yet (e.g. a multi-variant entry like
            // Ubuntu, where Desktop and Touch have different bases and neither
            // is safe to assume) -- hide the tile rather than show a guess.
            v.setVisibility(View.GONE);
            return;
        }
        v.setVisibility(View.VISIBLE);
        ((TextView)v.findViewById(R.id.tile_label)).setText(label);
        ((TextView)v.findViewById(R.id.tile_value)).setText(value);
        v.findViewById(R.id.tile_progress).setVisibility(View.GONE);
    }

    private void launchDisplay() { startActivity(new Intent(this, PhoshDisplayActivity.class)); }

    private void runCommand(String cmd) {
        try { Runtime.getRuntime().exec(new String[]{"sh", "-c", cmd}).waitFor(); } catch (Exception ignored) {}
    }

    private int getLogoRes(String id) {
        if (id == null) return 0;
        String lower = id.toLowerCase();
        if (lower.contains("ubuntu")) return R.drawable.logo_ubuntu;
        if (lower.contains("pmos") || lower.contains("postmarket")) return R.drawable.logo_pmos;
        if (lower.contains("fedora")) return R.drawable.logo_fedora;
        if (lower.contains("kali")) return R.drawable.logo_kali;
        if (lower.contains("debian")) return R.drawable.logo_debian;
        if (lower.contains("mobian")) return R.drawable.logo_mobian;
        if (lower.contains("arch")) return R.drawable.logo_arch;
        if (lower.contains("manjaro")) return R.drawable.logo_manjaro;
        if (lower.contains("sailfish")) return R.drawable.logo_sailfish;
        return 0;
    }

    private static class VariantInfo {
        String id, name, url, format, targetDistro, tagline, size="Checking...", date="Checking...";
        int staticSizeMb;
        boolean isAvailable = true;
        VariantInfo(String id, String n, String u, String f, String targetDistro, int staticSizeMb, String tagline) {
            this.id = id;
            name = n;
            url = u;
            format = f;
            this.targetDistro = targetDistro;
            this.staticSizeMb = staticSizeMb;
            this.tagline = tagline;
        }
    }
}
