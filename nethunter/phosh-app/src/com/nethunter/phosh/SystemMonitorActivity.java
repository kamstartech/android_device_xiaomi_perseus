package com.nethunter.phosh;

import android.app.Activity;
import android.app.ActivityManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class SystemMonitorActivity extends Activity {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    
    private TextView title;
    private LinearLayout coresContainer;
    private LinearLayout processListContainer;
    private LinearLayout telemetryContainer;
    private LinearLayout diskContainer;
    private GridLayout diskChartsGrid;
    private LiveGraphView liveGraph;
    private String monitorType;

    private final List<TextView> coreValueViews = new ArrayList<>();
    private final List<PieChartView> pieCharts = new ArrayList<>();
    private List<StatusManager.Partition> activePartitions = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_system_monitor);

        monitorType = getIntent().getStringExtra("type");
        if (monitorType == null) monitorType = "CPU";

        bindViews();
        configureUiForType();
        startLiveUpdates();
    }

    private void bindViews() {
        title = findViewById(R.id.monitor_title);
        coresContainer = findViewById(R.id.cores_container);
        processListContainer = findViewById(R.id.process_list_container);
        telemetryContainer = findViewById(R.id.telemetry_container);
        diskContainer = findViewById(R.id.disk_container);
        diskChartsGrid = findViewById(R.id.disk_charts_grid);
        liveGraph = findViewById(R.id.live_graph);

        title.setText(monitorType + " Monitor");
        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
    }

    private void configureUiForType() {
        coresContainer.removeAllViews();
        coreValueViews.clear();
        pieCharts.clear();

        if ("Disk".equalsIgnoreCase(monitorType)) {
            telemetryContainer.setVisibility(View.GONE);
            diskContainer.setVisibility(View.VISIBLE);
            setupDiskView();
        } else {
            telemetryContainer.setVisibility(View.VISIBLE);
            diskContainer.setVisibility(View.GONE);
            if ("CPU".equalsIgnoreCase(monitorType)) setupCpuView();
            else setupRamView();
        }
    }

    private void setupCpuView() {
        for (int row = 0; row < 2; row++) {
            LinearLayout rowLayout = new LinearLayout(this);
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 4; col++) {
                int coreIdx = (row * 4) + col;
                View coreView = LayoutInflater.from(this).inflate(R.layout.monitor_core_item, rowLayout, false);
                ((TextView)coreView.findViewById(R.id.core_label)).setText("CORE " + coreIdx);
                coreValueViews.add(coreView.findViewById(R.id.core_value));
                rowLayout.addView(coreView);
            }
            coresContainer.addView(rowLayout);
        }
    }

    private void setupRamView() {
        String[] details = {"Total RAM", "Used RAM", "Threshold", "Available"};
        LinearLayout rowLayout = new LinearLayout(this);
        rowLayout.setOrientation(LinearLayout.HORIZONTAL);
        for (String d : details) {
            View itemView = LayoutInflater.from(this).inflate(R.layout.monitor_core_item, rowLayout, false);
            ((TextView)itemView.findViewById(R.id.core_label)).setText(d);
            coreValueViews.add(itemView.findViewById(R.id.core_value));
            rowLayout.addView(itemView);
        }
        coresContainer.addView(rowLayout);
    }

    private void setupDiskView() {
        diskChartsGrid.removeAllViews();
        pieCharts.clear();
        activePartitions = StatusManager.getDynamicPartitions();
        
        for (StatusManager.Partition p : activePartitions) {
            PieChartView chart = new PieChartView(this, null);
            GridLayout.LayoutParams params = new GridLayout.LayoutParams();
            params.width = GridLayout.LayoutParams.MATCH_PARENT;
            params.height = 500; // DP height for large charts
            params.columnSpec = GridLayout.spec(0, 1, 1f);
            params.rowSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            chart.setLayoutParams(params);
            
            pieCharts.add(chart);
            diskChartsGrid.addView(chart);
        }
    }

    private void startLiveUpdates() {
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                updateTelemetry();
                handler.postDelayed(this, 2000);
            }
        }, 100);
    }

    private void updateTelemetry() {
        new Thread(() -> {
            float graphPoint = 0;
            if ("CPU".equalsIgnoreCase(monitorType)) {
                graphPoint = StatusManager.getRealCpuUsage();
                List<Integer> usages = StatusManager.getPerCoreUsage();
                handler.post(() -> {
                    for (int i = 0; i < coreValueViews.size() && i < usages.size(); i++) {
                        coreValueViews.get(i).setText(usages.get(i) + "%");
                    }
                });
            } else if ("RAM".equalsIgnoreCase(monitorType)) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mi);
                double total = mi.totalMem / 1073741824.0;
                double used = (mi.totalMem - mi.availMem) / 1073741824.0;
                graphPoint = (float) (100 * (used / total));
                handler.post(() -> {
                    if (coreValueViews.size() >= 4) {
                        coreValueViews.get(0).setText(String.format("%.2fGB", total));
                        coreValueViews.get(1).setText(String.format("%.2fGB", used));
                        coreValueViews.get(2).setText(String.format("%.2fMB", mi.threshold / 1048576.0));
                        coreValueViews.get(3).setText(String.format("%.2fGB", mi.availMem / 1073741824.0));
                    }
                });
            } else if ("Disk".equalsIgnoreCase(monitorType)) {
                // If partition count changed, re-setup the grid
                List<StatusManager.Partition> latest = StatusManager.getDynamicPartitions();
                if (latest.size() != activePartitions.size()) {
                    activePartitions = latest;
                    handler.post(this::setupDiskView);
                }

                graphPoint = StatusManager.getDataUsagePercentStatic();
                handler.post(() -> {
                    for (int i = 0; i < pieCharts.size() && i < activePartitions.size(); i++) {
                        StatusManager.Partition p = activePartitions.get(i);
                        int usage = StatusManager.getUsagePercentForPath(p.path);
                        pieCharts.get(i).setData(usage, p.name);
                    }
                });
            }
            final float finalPoint = graphPoint;
            if (!"Disk".equalsIgnoreCase(monitorType)) {
                updateProcesses();
                handler.post(() -> {
                    if (liveGraph != null) liveGraph.setRealDataPoint(finalPoint);
                });
            }
        }).start();
    }

    private void updateProcesses() {
        List<ProcessInfo> procs = new ArrayList<>();
        try {
            String sortKey = "RAM".equalsIgnoreCase(monitorType) ? "-RSS" : "-CPU";
            String command = "ps -A -o PID,CPU,RSS,NAME --sort " + sortKey;
            java.lang.Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c", "echo '" + command + "' | nc 127.0.0.1 30000"});
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()));
            r.readLine();
            int count = 0;
            String line;
            while ((line = r.readLine()) != null && count < 15) {
                String[] parts = line.trim().split("\\s+", 4);
                if (parts.length >= 4) {
                    String usage = "RAM".equalsIgnoreCase(monitorType) ? String.format("%.1f MB", Long.parseLong(parts[2]) / 1024.0) : parts[1] + "%";
                    procs.add(new ProcessInfo(parts[3], parts[0], usage));
                    count++;
                }
            }
            r.close();
        } catch (Exception e) {}

        handler.post(() -> {
            if (processListContainer == null) return;
            processListContainer.removeAllViews();
            for (ProcessInfo proc : procs) {
                View item = LayoutInflater.from(this).inflate(R.layout.monitor_process_item, processListContainer, false);
                ((TextView)item.findViewById(R.id.process_name)).setText(proc.name);
                ((TextView)item.findViewById(R.id.process_pid)).setText("PID: " + proc.pid);
                ((TextView)item.findViewById(R.id.process_usage)).setText(proc.usage);
                processListContainer.addView(item);
            }
        });
    }

    private static class ProcessInfo {
        String name, pid, usage;
        ProcessInfo(String n, String p, String u) { name=n; pid=p; usage=u; }
    }
}
