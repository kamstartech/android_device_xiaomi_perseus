package com.nethunter.phosh;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.List;

public class MainActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final DistroManager distroManager = new DistroManager();
    private final StatusManager statusManager = new StatusManager();
    private final SetupManager setupManager = new SetupManager();

    private LinearLayout distroListContainer;
    private LinearLayout emptyState;
    private LinearLayout operationProgressCard;
    private TextView operationTitle;
    private ProgressBar operationProgress;
    private TextView operationProgressText;
    private TextView globalDiskSpace;

    private boolean isOperationRunning = false;

    private static final String HYBRIDOS_BASE = "/data/.stowaway";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        bindViews();
        setupListeners();

        // Ensure bridge is running, then load distros
        ensureBridgeRunning();
        distroManager.load();
        statusManager.setDistroManager(distroManager);
        setupManager.setDistroManager(distroManager);
        setupManager.setContext(this);

        rebuildCards();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ensureBridgeRunning();
        distroManager.load();
        rebuildCards();
    }

    /** Check if the nethunter-bridge is reachable */
    private void ensureBridgeRunning() {
        try {
            // Test if bridge is already listening by sending a quick probe
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c",
                    "echo 'echo BRIDGE_OK' | nc -w 2 127.0.0.1 30000"});
            BufferedReader r = new java.io.BufferedReader(
                    new java.io.InputStreamReader(p.getInputStream()));
            String line = r.readLine();
            p.waitFor();
            if (line != null && line.contains("BRIDGE_OK")) return;

            // Bridge not responding — try starting via init property (best effort)
            Runtime.getRuntime().exec(new String[]{"setprop", "ctl.start", "nethunter-bridge"}).waitFor();
            Thread.sleep(1000);
        } catch (Exception e) { /* best effort */ }
    }

    private void bindViews() {
        distroListContainer = findViewById(R.id.distro_list_container);
        emptyState = findViewById(R.id.empty_state);
        operationProgressCard = findViewById(R.id.operation_progress_card);
        operationTitle = findViewById(R.id.operation_title);
        operationProgress = findViewById(R.id.operation_progress);
        operationProgressText = findViewById(R.id.operation_progress_text);
        globalDiskSpace = findViewById(R.id.global_disk_space);
    }

    private void setupListeners() {
        findViewById(R.id.btn_add_distro).setOnClickListener(v -> showAddDistroDialog());
        findViewById(R.id.btn_empty_add).setOnClickListener(v -> showAddDistroDialog());
    }

    // ═══════════════════════════════════════════
    // Card-based UI
    // ═══════════════════════════════════════════

    private void rebuildCards() {
        distroListContainer.removeAllViews();
        List<DistroManager.DistroConfig> installed = distroManager.getInstalledDistros();

        if (installed.isEmpty()) {
            emptyState.setVisibility(View.VISIBLE);
            distroListContainer.setVisibility(View.GONE);
        } else {
            emptyState.setVisibility(View.GONE);
            distroListContainer.setVisibility(View.VISIBLE);
            for (DistroManager.DistroConfig distro : installed) {
                addDistroCard(distro);
            }
        }

        refreshGlobalDiskSpace();
    }

    private void addDistroCard(DistroManager.DistroConfig distro) {
        View card = LayoutInflater.from(this).inflate(R.layout.distro_card, distroListContainer, false);

        TextView nameView = card.findViewById(R.id.card_distro_name);
        TextView statusIndicator = card.findViewById(R.id.card_status_indicator);
        TextView versionView = card.findViewById(R.id.card_version);
        TextView modeBadge = card.findViewById(R.id.card_mode_badge);
        TextView diskUsage = card.findViewById(R.id.card_disk_usage);
        Button btnStart = card.findViewById(R.id.card_btn_start);
        Button btnStop = card.findViewById(R.id.card_btn_stop);
        Button btnLaunch = card.findViewById(R.id.card_btn_launch);
        ImageButton overflowBtn = card.findViewById(R.id.card_overflow_btn);

        nameView.setText(distro.name);

        // Mode badge
        if (distro.isOfficialMode()) {
            modeBadge.setText("Official");
            modeBadge.setTextColor(0xFF4CAF50);
        } else {
            modeBadge.setText("HybridOS");
            modeBadge.setTextColor(0xFF2196F3);
        }

        // Fetch per-distro status asynchronously
        statusManager.refreshForDistro(distro, status -> {
            // Status indicator
            if (status.namespaceRunning) {
                statusIndicator.setText(R.string.namespace_running);
                statusIndicator.setTextColor(0xFF4CAF50);
            } else {
                statusIndicator.setText(R.string.namespace_stopped);
                statusIndicator.setTextColor(0xFFFF5722);
            }

            // Version
            if (!status.chrootVersion.isEmpty()) {
                versionView.setText(status.chrootVersion);
            } else {
                versionView.setText(R.string.status_unknown);
            }

            // Disk usage
            diskUsage.setText(status.diskSpace);

            // Button states
            updateCardButtons(btnStart, btnStop, btnLaunch,
                    status.namespaceRunning, status.chrootInstalled);
        });

        // Action buttons
        btnStart.setOnClickListener(v -> startDistroNamespace(distro, card));
        btnStop.setOnClickListener(v -> stopDistroNamespace(distro, card));
        btnLaunch.setOnClickListener(v -> launchDisplay());

        // Overflow menu
        overflowBtn.setOnClickListener(v -> showOverflowMenu(v, distro));

        distroListContainer.addView(card);
    }

    private void updateCardButtons(Button start, Button stop, Button launch,
                                    boolean running, boolean installed) {
        if (running) {
            start.setEnabled(false);
            stop.setEnabled(true);
            launch.setEnabled(true);
        } else {
            start.setEnabled(installed);
            stop.setEnabled(false);
            launch.setEnabled(false);
        }
    }

    private void refreshGlobalDiskSpace() {
        new Thread(() -> {
            String space = StatusManager.getDataFreeSpaceStatic();
            handler.post(() -> globalDiskSpace.setText("💾 " + space));
        }).start();
    }

    // ═══════════════════════════════════════════
    // Overflow Menu (per-card)
    // ═══════════════════════════════════════════

    private void showOverflowMenu(View anchor, DistroManager.DistroConfig distro) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenu().add(0, 1, 0, R.string.menu_reinject_hybris);
        popup.getMenu().add(0, 2, 1, R.string.menu_delete_chroot);

        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1:
                    confirmReinjectHybris(distro);
                    return true;
                case 2:
                    confirmDeleteChroot(distro);
                    return true;
            }
            return false;
        });
        popup.show();
    }

    private void confirmReinjectHybris(DistroManager.DistroConfig distro) {
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.reinject_hybris_title)
                .setMessage(String.format(getString(R.string.reinject_hybris_message), distro.name))
                .setPositiveButton(R.string.force_reinject, (d, w) -> forceReinjectHybris(distro))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void forceReinjectHybris(DistroManager.DistroConfig distro) {
        isOperationRunning = true;
        showOperationProgress(String.format(getString(R.string.operation_hybris), distro.name));

        HybrisLibraryManager hybrisManager = new HybrisLibraryManager(this);
        new Thread(() -> {
            boolean success = hybrisManager.forceInjectLibraries(
                    distro.getAbsolutePath(), new SetupManager.ProgressCallback() {
                        @Override
                        public void onProgress(String message, int percent) {
                            handler.post(() -> {
                                operationProgressText.setText(message);
                                if (percent >= 0) {
                                    operationProgress.setIndeterminate(false);
                                    operationProgress.setProgress(percent);
                                }
                            });
                        }

                        @Override
                        public void onComplete(boolean ok, String message) {
                            // handled below
                        }
                    });
            handler.post(() -> {
                isOperationRunning = false;
                hideOperationProgress();
                rebuildCards();
            });
        }).start();
    }

    private void confirmDeleteChroot(DistroManager.DistroConfig distro) {
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.setup_delete)
                .setMessage(String.format(getString(R.string.delete_distro_message), distro.name))
                .setPositiveButton(R.string.delete, (d, w) -> deleteChroot(distro))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void deleteChroot(DistroManager.DistroConfig distro) {
        isOperationRunning = true;
        showOperationProgress(String.format(getString(R.string.operation_deleting), distro.name));

        setupManager.setCurrentDistro(distro.name);
        setupManager.delete(new SetupManager.ProgressCallback() {
            @Override
            public void onProgress(String message, int percent) {
                operationProgressText.setText(message);
            }

            @Override
            public void onComplete(boolean success, String message) {
                isOperationRunning = false;
                operationProgressText.setText(message);
                hideOperationProgress();
                distroManager.load();
                rebuildCards();
            }
        });
    }

    // ═══════════════════════════════════════════
    // Add Distro Dialog
    // ═══════════════════════════════════════════

    private void showAddDistroDialog() {
        List<DistroManager.DistroConfig> all = distroManager.getAllDistros();
        List<DistroManager.DistroConfig> installed = distroManager.getInstalledDistros();

        // Filter to only uninstalled distros
        java.util.List<DistroManager.DistroConfig> available = new java.util.ArrayList<>();
        for (DistroManager.DistroConfig d : all) {
            if (!"installed".equals(d.status)) {
                available.add(d);
            }
        }

        if (available.isEmpty()) {
            new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle(R.string.add_distro_title)
                    .setMessage("All available distributions are already installed.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }

        // Build list items
        String[] names = new String[available.size()];
        for (int i = 0; i < available.size(); i++) {
            DistroManager.DistroConfig d = available.get(i);
            String label = d.name + "  (" + d.archiveFormat + ")";
            names[i] = label;
        }

        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.add_distro_title)
                .setItems(names, (dialog, which) -> {
                    DistroManager.DistroConfig selected = available.get(which);
                    startDistroSetup(selected);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void startDistroSetup(DistroManager.DistroConfig distro) {
        setupManager.setCurrentDistro(distro.name);
        distroManager.setActiveDistro(distro.name);

        // If distro has an official path, ask user where to install
        if (distro.hasOfficialPath()) {
            new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle("Install Location")
                    .setMessage("Where should " + distro.name + " be installed?\n\n"
                            + "• Official: " + distro.officialPath + "\n"
                            + "• HybridOS: " + HYBRIDOS_BASE + "/" + distro.path)
                    .setPositiveButton("HybridOS", (d, w) -> {
                        distroManager.setDistroMode(distro.name, "hybridos");
                        showTypeSelectionAndDownload(distro);
                    })
                    .setNegativeButton("Official", (d, w) -> {
                        distroManager.setDistroMode(distro.name, "official");
                        showTypeSelectionAndDownload(distro);
                    })
                    .show();
        } else {
            showTypeSelectionAndDownload(distro);
        }
    }

    private void showTypeSelectionAndDownload(DistroManager.DistroConfig distro) {
        String[] types = {"Minimal (~300MB)", "Nano (~800MB)", "Full (~2.5GB)"};
        final String[] typeValues = {"minimal", "nano", "full"};

        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(getString(R.string.setup_select_type))
                .setItems(types, (dialog, which) -> {
                    doStartDownload(distro, typeValues[which]);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void doStartDownload(DistroManager.DistroConfig distro, String type) {
        isOperationRunning = true;
        showOperationProgress(String.format(getString(R.string.operation_installing), distro.name));

        setupManager.download(type, new SetupManager.ProgressCallback() {
            @Override
            public void onProgress(String message, int percent) {
                operationProgressText.setText(message);
                if (percent >= 0) {
                    operationProgress.setIndeterminate(false);
                    operationProgress.setProgress(percent);
                }
            }

            @Override
            public void onComplete(boolean success, String message) {
                operationProgressText.setText(message);
                if (success) {
                    // Archive downloaded, now install
                    startInstall(distro);
                } else {
                    isOperationRunning = false;
                    hideOperationProgress();
                }
            }
        });
    }

    private void startInstall(DistroManager.DistroConfig distro) {
        operationTitle.setText(String.format(getString(R.string.operation_installing), distro.name));
        operationProgress.setIndeterminate(true);

        setupManager.install(new SetupManager.ProgressCallback() {
            @Override
            public void onProgress(String message, int percent) {
                operationProgressText.setText(message);
            }

            @Override
            public void onComplete(boolean success, String message) {
                isOperationRunning = false;
                operationProgressText.setText(message);
                hideOperationProgress();
                distroManager.load();
                rebuildCards();
            }
        });
    }

    // ═══════════════════════════════════════════
    // Per-Distro Namespace Controls
    // ═══════════════════════════════════════════

    private void startDistroNamespace(DistroManager.DistroConfig distro, View card) {
        TextView statusIndicator = card.findViewById(R.id.card_status_indicator);
        Button btnStart = card.findViewById(R.id.card_btn_start);

        statusIndicator.setText(R.string.namespace_starting);
        statusIndicator.setTextColor(0xFFFFC107);
        btnStart.setEnabled(false);

        distroManager.setActiveDistro(distro.name);

        new Thread(() -> {
            ensureBridgeRunning();
            String distroFlag = " --distro " + distro.name;
            runCommand("echo 'nethunter-service" + distroFlag + " start' | nc -w 30 127.0.0.1 30000");

            for (int i = 0; i < 15; i++) {
                try { Thread.sleep(2000); } catch (InterruptedException ignored) {}
                if (isNamespaceUp()) break;
            }
            handler.post(this::rebuildCards);
        }).start();
    }

    private void stopDistroNamespace(DistroManager.DistroConfig distro, View card) {
        TextView statusIndicator = card.findViewById(R.id.card_status_indicator);
        Button btnStop = card.findViewById(R.id.card_btn_stop);

        statusIndicator.setText(R.string.namespace_stopping);
        statusIndicator.setTextColor(0xFFFFC107);
        btnStop.setEnabled(false);

        new Thread(() -> {
            String distroFlag = " --distro " + distro.name;
            runCommand("echo 'nethunter-service" + distroFlag + " stop' | nc -w 30 127.0.0.1 30000");
            try { Thread.sleep(2000); } catch (InterruptedException ignored) {}
            handler.post(this::rebuildCards);
        }).start();
    }

    private void launchDisplay() {
        startActivity(new Intent(this, PhoshDisplayActivity.class));
    }

    // ═══════════════════════════════════════════
    // Progress UI Helpers
    // ═══════════════════════════════════════════

    private void showOperationProgress(String title) {
        operationProgressCard.setVisibility(View.VISIBLE);
        operationTitle.setText(title);
        operationProgress.setIndeterminate(true);
        operationProgressText.setText("");
    }

    private void hideOperationProgress() {
        operationProgressCard.setVisibility(View.GONE);
    }

    // ═══════════════════════════════════════════
    // Utilities
    // ═══════════════════════════════════════════

    private boolean isNamespaceUp() {
        String status = StatusManager.getProp("nethunter.status");
        return "Ready".equals(status);
    }

    private void runCommand(String cmd) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c", cmd});
            p.waitFor();
        } catch (Exception e) { /* ignore */ }
    }
}
