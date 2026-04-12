package com.nethunter.phosh;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.ImageView;
import android.widget.Toast;
import android.net.Uri;

import java.util.List;

public class MainActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final DistroManager distroManager = new DistroManager();
    private final StatusManager statusManager = new StatusManager();
    private final SetupManager setupManager = new SetupManager();

    private LinearLayout distroListContainer;
    private LinearLayout emptyState;
    private LinearLayout skeletonContainer;
    private View mainContentScroll;
    private LinearLayout operationProgressCard;
    private TextView operationTitle;
    private ProgressBar operationProgress;
    private TextView operationProgressText;

    private View statusCpu, statusRam, statusDisk;

    private boolean isInitialized = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        checkStoragePermissions();
        bindViews();
        setupListeners();
        setupBottomNav();

        new Thread(() -> {
            ensureBridgeRunning();
            distroManager.setContext(this);
            distroManager.load();
            handler.post(() -> {
                statusManager.setDistroManager(distroManager);
                setupManager.setDistroManager(distroManager);
                setupManager.setContext(this);
                isInitialized = true;
                simulateLoad();
            });
        }).start();

        startSystemStatusMonitor();
    }

    private void checkStoragePermissions() {
        if (Build.VERSION.SDK_INT >= 30) {
            if (!Environment.isExternalStorageManager()) {
                try {
                    Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                    intent.addCategory("android.intent.category.DEFAULT");
                    intent.setData(Uri.parse(String.format("package:%s", getPackageName())));
                    startActivity(intent);
                } catch (Exception e) {
                    Intent intent = new Intent();
                    intent.setAction(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                    startActivity(intent);
                }
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        highlightNav(R.id.nav_dashboard);
        if (isInitialized) {
            new Thread(() -> {
                distroManager.load();
                handler.post(this::rebuildCards);
            }).start();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
    }

    private void simulateLoad() {
        if (skeletonContainer == null)
            return;
        skeletonContainer.setVisibility(View.VISIBLE);
        mainContentScroll.setVisibility(View.GONE);

        handler.postDelayed(() -> {
            rebuildCards();
            skeletonContainer.setVisibility(View.GONE);
            mainContentScroll.setVisibility(View.VISIBLE);
        }, 600);
    }

    private void ensureBridgeRunning() {
        try {
            Runtime.getRuntime().exec(new String[] { "setprop", "ctl.start", "nethunter-bridge" }).waitFor();
            Thread.sleep(200);
        } catch (Exception e) {
        }
    }

    private void bindViews() {
        distroListContainer = findViewById(R.id.distro_list_container);
        emptyState = findViewById(R.id.empty_state);
        skeletonContainer = findViewById(R.id.skeleton_container);
        mainContentScroll = findViewById(R.id.main_content_scroll);

        operationProgressCard = findViewById(R.id.operation_progress_card);
        operationTitle = findViewById(R.id.operation_title);
        operationProgress = findViewById(R.id.operation_progress);
        operationProgressText = findViewById(R.id.operation_progress_text);

        statusCpu = findViewById(R.id.status_cpu);
        statusRam = findViewById(R.id.status_ram);
        statusDisk = findViewById(R.id.status_disk);

        if (statusCpu != null) {
            setupStatusItem(statusCpu, "CPU");
            statusCpu.setOnClickListener(v -> launchMonitor("CPU"));
        }
        if (statusRam != null) {
            setupStatusItem(statusRam, "RAM");
            statusRam.setOnClickListener(v -> launchMonitor("RAM"));
        }
        if (statusDisk != null) {
            setupStatusItem(statusDisk, "DISK FREE");
            statusDisk.setOnClickListener(v -> launchMonitor("Disk"));
        }
    }

    private void launchMonitor(String type) {
        Intent intent = new Intent(this, SystemMonitorActivity.class);
        intent.putExtra("type", type);
        startActivity(intent);
    }

    private void setupStatusItem(View v, String label) {
        if (v == null)
            return;
        ((TextView) v.findViewById(R.id.tile_label)).setText(label);
    }

    private void setupListeners() {
        View btnAdd = findViewById(R.id.btn_add_distro);
        if (btnAdd != null)
            btnAdd.setOnClickListener(v -> navigateTo(RomExplorerActivity.class));

        View btnEmptyAdd = findViewById(R.id.btn_empty_add);
        if (btnEmptyAdd != null)
            btnEmptyAdd.setOnClickListener(v -> navigateTo(RomExplorerActivity.class));
    }

    private void setupBottomNav() {
        View navDash = findViewById(R.id.nav_dashboard);
        if (navDash != null)
            navDash.setOnClickListener(v -> {
            });

        View navExp = findViewById(R.id.nav_explorer);
        if (navExp != null)
            navExp.setOnClickListener(v -> {
                startActivity(new Intent(this, RomExplorerActivity.class));
                finish();
            });

        View navBack = findViewById(R.id.nav_backups);
        if (navBack != null)
            navBack.setOnClickListener(v -> {
                startActivity(new Intent(this, BackupActivity.class));
                finish();
            });
    }

    private void navigateTo(Class<?> cls) {
        Intent intent = new Intent(this, cls);
        intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        startActivity(intent);
    }

    private void highlightNav(int id) {
        int[] navIds = { R.id.nav_dashboard, R.id.nav_explorer, R.id.nav_backups, R.id.nav_config };
        for (int navId : navIds) {
            View v = findViewById(navId);
            if (v == null)
                continue;
            ImageView icon = (ImageView) ((LinearLayout) v).getChildAt(0);
            TextView text = (TextView) ((LinearLayout) v).getChildAt(1);
            if (navId == id) {
                icon.setAlpha(1.0f);
                icon.setColorFilter(getResources().getColor(R.color.primary));
                text.setTextColor(getResources().getColor(R.color.primary));
            } else {
                icon.setAlpha(0.6f);
                icon.setColorFilter(getResources().getColor(R.color.text_muted));
                text.setTextColor(getResources().getColor(R.color.text_muted));
            }
        }
    }

    private void startSystemStatusMonitor() {
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                updateSystemStatus();
                handler.postDelayed(this, 3000);
            }
        }, 1000);
    }

    private void updateSystemStatus() {
        new Thread(() -> {
            int cpu = StatusManager.getRealCpuUsage();
            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
            am.getMemoryInfo(mi);
            double available = mi.availMem / 1073741824.0;
            double total = mi.totalMem / 1073741824.0;
            double used = total - available;
            int ramPercent = (int) (100 * used / total);
            String diskSpace = StatusManager.getDataFreeSpaceStatic();
            int diskPercent = StatusManager.getDataUsagePercentStatic();
            handler.post(() -> {
                if (statusCpu != null)
                    updateStatusValue(statusCpu, cpu + "%", cpu);
                if (statusRam != null)
                    updateStatusValue(statusRam, String.format("%.1fGB", used), ramPercent);
                if (statusDisk != null)
                    updateStatusValue(statusDisk, diskSpace, diskPercent);
            });
        }).start();
    }

    private void updateStatusValue(View v, String value, int progress) {
        if (v == null)
            return;
        ((TextView) v.findViewById(R.id.tile_value)).setText(value);
        ((ProgressBar) v.findViewById(R.id.tile_progress)).setProgress(progress);
    }

    private void rebuildCards() {
        if (distroListContainer == null)
            return;
        distroListContainer.removeAllViews();
        List<DistroManager.DistroConfig> installed = distroManager.getInstalledDistros();

        if (installed.isEmpty()) {
            if (emptyState != null)
                emptyState.setVisibility(View.VISIBLE);
            distroListContainer.setVisibility(View.GONE);
        } else {
            if (emptyState != null)
                emptyState.setVisibility(View.GONE);
            distroListContainer.setVisibility(View.VISIBLE);
            for (DistroManager.DistroConfig distro : installed) {
                addDistroCard(distro);
            }
        }
    }

    private void addDistroCard(DistroManager.DistroConfig distro) {
        View card = LayoutInflater.from(this).inflate(R.layout.distro_card, distroListContainer, false);

        TextView nameView = card.findViewById(R.id.distro_name);
        TextView initialView = card.findViewById(R.id.distro_initial);
        ImageView logoView = card.findViewById(R.id.distro_logo);
        View statusIndicator = card.findViewById(R.id.status_indicator);
        TextView statusText = card.findViewById(R.id.distro_status);
        TextView uptimeView = card.findViewById(R.id.distro_uptime);
        TextView addressView = card.findViewById(R.id.distro_address);

        com.google.android.material.button.MaterialButton btnConnect = card.findViewById(R.id.btn_connect);
        ImageButton btnAction = card.findViewById(R.id.btn_action);
        View detailsBtn = card.findViewById(R.id.btn_distro_details);

        nameView.setText(distro.getFriendlyName());
        int logoRes = getLogoRes(distro.name);
        if (logoRes != 0) {
            logoView.setImageResource(logoRes);
            logoView.setVisibility(View.VISIBLE);
            initialView.setVisibility(View.GONE);
        } else {
            initialView.setText(distro.name.substring(0, 1).toUpperCase());
            logoView.setVisibility(View.GONE);
            initialView.setVisibility(View.VISIBLE);
        }

        // SET DEFAULT "STOPPED" STATE IMMEDIATELY
        statusIndicator.setBackgroundColor(getResources().getColor(R.color.amber));
        statusText.setText("STOPPED");
        btnConnect.setEnabled(false);
        btnConnect.setAlpha(0.4f);
        btnConnect.setText("Connect");
        btnAction.setImageResource(R.drawable.ic_play_arrow);
        btnAction.setColorFilter(null);
        addressView.setText("--------");
        uptimeView.setText("0h 0m");

        statusManager.refreshForDistro(distro, status -> {
            if (status.namespaceRunning) {
                statusIndicator.setBackgroundColor(getResources().getColor(R.color.green));
                statusText.setText("RUNNING");
                btnConnect.setEnabled(true);
                btnConnect.setAlpha(1.0f);
                btnAction.setImageResource(R.drawable.ic_stop);
                btnAction.setColorFilter(getResources().getColor(R.color.red));
                addressView.setText("127.0.0.1:22");
            } else {
                statusIndicator.setBackgroundColor(getResources().getColor(R.color.amber));
                statusText.setText("STOPPED");
                btnConnect.setEnabled(false);
                btnConnect.setAlpha(0.4f);
                btnAction.setImageResource(R.drawable.ic_play_arrow);
                btnAction.setColorFilter(null);
                addressView.setText("--------");
            }
            btnConnect.setText("Connect");
            uptimeView.setText(status.uptime != null ? status.uptime : "0h 0m");
        });

        btnAction.setOnClickListener(v -> {
            if (statusText.getText().toString().equals("RUNNING")) {
                stopDistroNamespace(distro, card);
            } else {
                // Safeguard: Check if another distro is already running
                new Thread(() -> {
                    String runningName = statusManager.getRunningDistroSync();
                    handler.post(() -> {
                        if (runningName != null && !runningName.equalsIgnoreCase(distro.name)) {
                            DialogHelper.showConfirmDialog(this,
                                    "Switch Distribution?",
                                    "The system '" + runningName + "' is currently active. Starting '" + distro.name
                                            + "' will automatically stop the current one. Continue?",
                                    "STOP & SWITCH",
                                    R.drawable.ic_stop,
                                    R.color.red,
                                    () -> startDistro(distro));
                        } else {
                            startDistro(distro);
                        }
                    });
                }).start();
            }
        });

        btnConnect.setOnClickListener(v -> launchDisplay());
        detailsBtn.setOnClickListener(v -> {
            Intent intent = new Intent(this, RomDetailsActivity.class);
            intent.putExtra("rom_id", distro.name); // Internal ID
            intent.putExtra("rom_name", distro.getFriendlyName()); // UI Name
            startActivity(intent);
        });

        distroListContainer.addView(card);
    }

    private int getLogoRes(String name) {
        if (name == null)
            return 0;
        String lower = name.toLowerCase();
        if (lower.contains("ubuntu"))
            return R.drawable.logo_ubuntu;
        if (lower.contains("pmos") || lower.contains("postmarket"))
            return R.drawable.logo_pmos;
        if (lower.contains("fedora"))
            return R.drawable.logo_fedora;
        if (lower.contains("kali"))
            return R.drawable.logo_kali;
        if (lower.contains("debian"))
            return R.drawable.logo_debian;
        if (lower.contains("mobian"))
            return R.drawable.logo_mobian;
        if (lower.contains("arch"))
            return R.drawable.logo_arch;
        if (lower.contains("manjaro"))
            return R.drawable.logo_manjaro;
        if (lower.contains("sailfish"))
            return R.drawable.logo_sailfish;
        return 0;
    }

    private void startDistro(DistroManager.DistroConfig distro) {
        Toast.makeText(this, "Starting " + distro.name + "...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            distroManager.setActiveDistro(distro.name);
            runCommand("echo 'nethunter-service --distro " + distro.name + " start' | nc 127.0.0.1 30000");
            runCommand("setprop ctl.start nethunter-initializer");
            for (int i = 0; i < 15; i++) {
                try {
                    Thread.sleep(2000);
                } catch (InterruptedException ignored) {
                }
                if (isNamespaceUp())
                    break;
            }
            handler.post(this::rebuildCards);
        }).start();
    }

    private void stopDistroNamespace(DistroManager.DistroConfig distro, View card) {
        TextView statusText = card.findViewById(R.id.distro_status);
        ImageButton btnAction = card.findViewById(R.id.btn_action);
        statusText.setText("STOPPING...");
        btnAction.setEnabled(false);
        new Thread(() -> {
            String distroFlag = " --distro " + distro.name;
            runCommand("echo 'nethunter-service" + distroFlag + " stop' | nc 127.0.0.1 30000");
            runCommand("setprop ctl.stop nethunter-bridge");
            runCommand("setprop ctl.stop nethunter-initializer");
            try {
                Thread.sleep(2000);
            } catch (InterruptedException ignored) {
            }
            handler.post(this::rebuildCards);
        }).start();
    }

    private void launchDisplay() {
        startActivity(new Intent(this, PhoshDisplayActivity.class));
    }

    private boolean isNamespaceUp() {
        String status = StatusManager.getProp("nethunter.status");
        return "Ready".equals(status);
    }

    private void runCommand(String cmd) {
        try {
            Runtime.getRuntime().exec(new String[] { "sh", "-c", cmd }).waitFor();
        } catch (Exception e) {
        }
    }
}
