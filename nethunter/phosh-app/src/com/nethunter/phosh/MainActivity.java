package com.nethunter.phosh;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStreamReader;

public class MainActivity extends Activity {
    private TextView statusText;
    private Button startBtn;
    private Button stopBtn;
    private Button launchBtn;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean namespaceRunning = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        statusText = findViewById(R.id.status_text);
        startBtn = findViewById(R.id.btn_start);
        stopBtn = findViewById(R.id.btn_stop);
        launchBtn = findViewById(R.id.btn_launch);

        startBtn.setOnClickListener(v -> startNamespace());
        stopBtn.setOnClickListener(v -> stopNamespace());
        launchBtn.setOnClickListener(v -> launchDisplay());

        refreshStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    private void refreshStatus() {
        new Thread(() -> {
            boolean running = isNamespaceRunning();
            handler.post(() -> {
                namespaceRunning = running;
                if (running) {
                    statusText.setText("● Namespace running");
                    statusText.setTextColor(0xFF4CAF50);
                    startBtn.setEnabled(false);
                    stopBtn.setEnabled(true);
                    launchBtn.setEnabled(true);
                } else {
                    statusText.setText("○ Namespace stopped");
                    statusText.setTextColor(0xFFFF5722);
                    startBtn.setEnabled(true);
                    stopBtn.setEnabled(false);
                    launchBtn.setEnabled(false);
                }
            });
        }).start();
    }

    private boolean isNamespaceRunning() {
        try {
            Process p = Runtime.getRuntime().exec(
                new String[]{"getprop", "nethunter.status"});
            BufferedReader reader = new BufferedReader(
                new InputStreamReader(p.getInputStream()));
            String line = reader.readLine();
            p.waitFor();
            return line != null && line.trim().equals("Ready");
        } catch (Exception e) {
            return false;
        }
    }

    private void startNamespace() {
        statusText.setText("⏳ Starting namespace...");
        statusText.setTextColor(0xFFFFC107);
        startBtn.setEnabled(false);

        new Thread(() -> {
            runCommand("setprop ctl.start nethunter-initializer");
            // Wait for services to come up
            for (int i = 0; i < 15; i++) {
                try { Thread.sleep(2000); } catch (InterruptedException ignored) {}
                if (isNamespaceRunning()) break;
            }
            handler.post(this::refreshStatus);
        }).start();
    }

    private void stopNamespace() {
        statusText.setText("⏳ Stopping namespace...");
        statusText.setTextColor(0xFFFFC107);
        stopBtn.setEnabled(false);

        new Thread(() -> {
            runCommand("setprop ctl.stop nethunter-bridge");
            try { Thread.sleep(1000); } catch (InterruptedException ignored) {}
            handler.post(this::refreshStatus);
        }).start();
    }

    private void launchDisplay() {
        Intent intent = new Intent(this, PhoshDisplayActivity.class);
        startActivity(intent);
    }

    private void runCommand(String cmd) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c", cmd});
            p.waitFor();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
