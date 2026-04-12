package com.nethunter.phosh;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.button.MaterialButton;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class BackupActivity extends Activity {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final DistroManager distroManager = new DistroManager();
    private LinearLayout fileListContainer;
    private TextView currentPathText;
    private File currentDir;

    private DeploymentService deploymentService;
    private boolean isBound = false;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            deploymentService = ((DeploymentService.LocalBinder)service).getService();
            isBound = true;
            if (deploymentService.isRunning()) showProgressDialog("System Activity In Progress");
        }
        @Override
        public void onServiceDisconnected(ComponentName name) { isBound = false; }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_backup);

        fileListContainer = findViewById(R.id.file_list_container);
        currentPathText = findViewById(R.id.current_path_text);

        distroManager.setContext(this);
        distroManager.load();

        File sdcard = Environment.getExternalStorageDirectory();
        currentDir = new File(sdcard, "HybridOS/backups");
        if (!currentDir.exists()) currentDir.mkdirs();

        setupBottomNav();
        refreshFileList();

        Intent serviceIntent = new Intent(this, DeploymentService.class);
        startService(serviceIntent);
        bindService(serviceIntent, connection, BIND_AUTO_CREATE);

        String autoBackup = getIntent().getStringExtra("start_backup");
        if (autoBackup != null) handler.postDelayed(() -> performRealBackup(autoBackup), 800);

        findViewById(R.id.btn_create_backup).setOnClickListener(v -> showDistroSelectionDialog());
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (isBound) unbindService(connection);
    }

    @Override
    protected void onResume() {
        super.onResume();
        highlightNav(R.id.nav_backups);
        refreshFileList();
    }

    private void refreshFileList() {
        fileListContainer.removeAllViews();
        currentPathText.setText(currentDir.getAbsolutePath());

        File[] files = currentDir.listFiles();
        if (files == null || files.length == 0) {
            TextView empty = new TextView(this);
            empty.setText("No backups found.");
            empty.setTextColor(getResources().getColor(R.color.text_muted));
            empty.setPadding(32, 32, 32, 32);
            empty.setGravity(android.view.Gravity.CENTER);
            fileListContainer.addView(empty);
            return;
        }

        SimpleDateFormat sdf = new SimpleDateFormat("MMM dd, yyyy", Locale.getDefault());
        for (File f : files) {
            View itemView = LayoutInflater.from(this).inflate(R.layout.backup_item, fileListContainer, false);
            TextView nameText = itemView.findViewById(R.id.file_name);
            TextView detailsText = itemView.findViewById(R.id.file_details);
            ImageView iconImg = itemView.findViewById(R.id.file_icon);
            ImageButton menuBtn = itemView.findViewById(R.id.btn_file_menu);

            nameText.setText(f.getName());
            detailsText.setText(formatSize(f.length()) + " • " + sdf.format(new Date(f.lastModified())));

            if (f.isDirectory()) {
                iconImg.setImageResource(R.drawable.ic_folder);
                menuBtn.setVisibility(View.GONE);
                itemView.setOnClickListener(v -> { currentDir = f; refreshFileList(); });
            } else {
                iconImg.setImageResource(R.drawable.ic_file_archive);
                menuBtn.setVisibility(View.VISIBLE);
                menuBtn.setOnClickListener(v -> showThemedBackupOptionsDialog(f));
                itemView.setOnClickListener(null); // Folders navigate, archives use menu
            }
            fileListContainer.addView(itemView);
        }
    }

    private void showThemedBackupOptionsDialog(File file) {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_backup_options, null);
        ((TextView)dialogView.findViewById(R.id.dialog_file_name)).setText(file.getName());

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        dialogView.findViewById(R.id.btn_option_restore).setOnClickListener(v -> {
            dialog.dismiss();
            confirmRestore(file);
        });

        dialogView.findViewById(R.id.btn_option_delete).setOnClickListener(v -> {
            dialog.dismiss();
            confirmDelete(file);
        });

        dialogView.findViewById(R.id.btn_option_cancel).setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    private void confirmRestore(File file) {
        String distroName = file.getName().split("_")[0];
        DialogHelper.showConfirmDialog(this,
                "Restore " + distroName,
                "This will OVERWRITE the current distribution with the backup data. Existing files will be lost.",
                "RESTORE SYSTEM",
                R.drawable.ic_explore,
                R.color.primary,
                () -> {
                    showProgressDialog("Restoring " + distroName);
                    deploymentService.startRestoration(file.getAbsolutePath(), distroName, distroManager);
                });
    }

    private void confirmDelete(File file) {
        DialogHelper.showConfirmDialog(this,
                "Delete Backup",
                "Are you sure you want to permanently remove this archive? This action cannot be undone.",
                "DELETE ARCHIVE",
                android.R.drawable.ic_menu_delete,
                R.color.red,
                () -> {
                    if (file.delete()) {
                        Toast.makeText(this, "Backup deleted", Toast.LENGTH_SHORT).show();
                        refreshFileList();
                    }
                });
    }

    private void showDistroSelectionDialog() {
        List<DistroManager.DistroConfig> installed = distroManager.getInstalledDistros();
        if (installed.isEmpty()) {
            Toast.makeText(this, "No installed distributions to backup.", Toast.LENGTH_SHORT).show();
            return;
        }
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_distro_selection, null);
        LinearLayout listContainer = dialogView.findViewById(R.id.dialog_list_container);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(dialogView).create();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);

        for (DistroManager.DistroConfig d : installed) {
            View itemView = LayoutInflater.from(this).inflate(R.layout.dialog_distro_item, listContainer, false);
            ((TextView)itemView.findViewById(R.id.distro_name)).setText(d.getFriendlyName());
            int resId = getLogoRes(d.name);
            if (resId != 0) ((ImageView)itemView.findViewById(R.id.distro_logo)).setImageResource(resId);
            itemView.setOnClickListener(v -> { dialog.dismiss(); performRealBackup(d.name); });
            listContainer.addView(itemView);
        }
        dialogView.findViewById(R.id.btn_dialog_cancel).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private void performRealBackup(String id) {
        if (isBound && deploymentService != null) {
            showProgressDialog("Backing up " + id);
            deploymentService.startBackup(id, distroManager);
        }
    }

    private void showProgressDialog(String title) {
        View progressView = LayoutInflater.from(this).inflate(R.layout.dialog_distro_selection, null);
        ((TextView)progressView.findViewById(R.id.dialog_title)).setText(title);
        LinearLayout listContainer = progressView.findViewById(R.id.dialog_list_container);
        listContainer.removeAllViews();
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 24));
        pb.setIndeterminate(true);
        pb.setProgressTintList(android.content.res.ColorStateList.valueOf(getResources().getColor(R.color.primary)));
        listContainer.addView(pb);
        TextView status = new TextView(this);
        status.setText("Processing in background...");
        status.setTextColor(getResources().getColor(R.color.text_muted));
        status.setPadding(0, 16, 0, 0);
        status.setSingleLine(true);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        listContainer.addView(status);

        AlertDialog pd = new AlertDialog.Builder(this).setView(progressView).setCancelable(false).create();
        if (pd.getWindow() != null) pd.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        progressView.findViewById(R.id.btn_dialog_cancel).setVisibility(View.GONE);
        pd.show();

        deploymentService.setCallback(new DeploymentService.ServiceCallback() {
            @Override
            public void onProgress(String m, int p) {
                handler.post(() -> {
                    status.setText(m);
                    if (p > 0) { pb.setIndeterminate(false); pb.setProgress(p); }
                });
            }
            @Override public void onExtendedProgress(String s, String e, String sz) {}
            @Override
            public void onComplete(boolean s, String m) {
                handler.post(() -> { pd.dismiss(); Toast.makeText(BackupActivity.this, m, Toast.LENGTH_LONG).show(); refreshFileList(); });
            }
        });
    }

    private int getLogoRes(String name) {
        if (name == null) return 0;
        String lower = name.toLowerCase();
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

    private String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        int exp = (int) (Math.log(bytes) / Math.log(1024));
        return String.format("%.1f %sB", bytes / Math.pow(1024, exp), "KMGTPE".charAt(exp - 1));
    }

    private void setupBottomNav() {
        findViewById(R.id.nav_dashboard).setOnClickListener(v -> navigateTo(MainActivity.class));
        findViewById(R.id.nav_explorer).setOnClickListener(v -> navigateTo(RomExplorerActivity.class));
    }

    private void navigateTo(Class<?> cls) {
        Intent intent = new Intent(this, cls);
        intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        startActivity(intent);
    }

    private void highlightNav(int id) {
        int[] navIds = {R.id.nav_dashboard, R.id.nav_explorer, R.id.nav_backups, R.id.nav_config};
        for (int navId : navIds) {
            View v = findViewById(navId);
            if (v == null) continue;
            ImageView icon = (ImageView) ((LinearLayout)v).getChildAt(0);
            TextView text = (TextView) ((LinearLayout)v).getChildAt(1);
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

    @Override
    public void onBackPressed() {
        File sdcard = Environment.getExternalStorageDirectory();
        if (!currentDir.equals(new File(sdcard, "HybridOS/backups"))) {
            currentDir = currentDir.getParentFile();
            refreshFileList();
        } else {
            super.onBackPressed();
        }
    }
}
