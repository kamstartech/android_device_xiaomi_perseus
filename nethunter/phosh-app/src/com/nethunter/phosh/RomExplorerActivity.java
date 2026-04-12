package com.nethunter.phosh;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class RomExplorerActivity extends Activity {

    private GridLayout romGrid;
    private EditText searchRoms;
    private final List<RomItem> allRoms = new ArrayList<>();
    private final List<RomItem> filteredRoms = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_rom_explorer);

        romGrid = findViewById(R.id.rom_grid);
        searchRoms = findViewById(R.id.search_roms);

        loadDistrosFromJson();
        setupSearch();
        setupBottomNav();
        renderGrid();
    }

    @Override
    protected void onResume() {
        super.onResume();
        highlightNav(R.id.nav_explorer);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
    }

    private void loadDistrosFromJson() {
        try {
            InputStream is = getResources().openRawResource(R.raw.distros);
            int size = is.available();
            byte[] buffer = new byte[size];
            is.read(buffer);
            is.close();
            String json = new String(buffer, StandardCharsets.UTF_8);
            
            JSONArray array = new JSONArray(json);
            allRoms.clear();
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.getJSONObject(i);
                allRoms.add(new RomItem(
                    obj.getString("id"),
                    obj.getString("name"),
                    obj.getString("tagline"),
                    obj.getString("rating"),
                    obj.getString("initial")
                ));
            }
            filteredRoms.clear();
            filteredRoms.addAll(allRoms);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void setupSearch() {
        searchRoms.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                filter(s.toString());
            }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    private void filter(String query) {
        filteredRoms.clear();
        String lowerQuery = query.toLowerCase().trim();
        if (lowerQuery.isEmpty()) {
            filteredRoms.addAll(allRoms);
        } else {
            for (RomItem item : allRoms) {
                if (item.name.toLowerCase().contains(lowerQuery) || 
                    item.tagline.toLowerCase().contains(lowerQuery)) {
                    filteredRoms.add(item);
                }
            }
        }
        renderGrid();
    }

    private void setupBottomNav() {
        findViewById(R.id.nav_dashboard).setOnClickListener(v -> navigateTo(MainActivity.class));
        findViewById(R.id.nav_explorer).setOnClickListener(v -> {});
        findViewById(R.id.nav_backups).setOnClickListener(v -> navigateTo(BackupActivity.class));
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

    private void renderGrid() {
        romGrid.removeAllViews();
        int total = filteredRoms.size();
        
        for (int i = 0; i < total; i++) {
            RomItem rom = filteredRoms.get(i);
            View itemView = LayoutInflater.from(this).inflate(R.layout.rom_explorer_item, romGrid, false);
            
            TextView name = itemView.findViewById(R.id.rom_name);
            TextView tagline = itemView.findViewById(R.id.rom_tagline);
            TextView rating = itemView.findViewById(R.id.rom_rating);
            TextView initial = itemView.findViewById(R.id.rom_initial);
            ImageView logo = itemView.findViewById(R.id.rom_logo);

            name.setText(rom.name);
            tagline.setText(rom.tagline);
            rating.setText(rom.rating);
            
            int logoRes = getLogoRes(rom.id);
            if (logoRes != 0) {
                logo.setImageResource(logoRes);
                logo.setVisibility(View.VISIBLE);
                initial.setVisibility(View.GONE);
            } else {
                initial.setText(rom.initial);
                logo.setVisibility(View.GONE);
                initial.setVisibility(View.VISIBLE);
            }

            GridLayout.LayoutParams params = new GridLayout.LayoutParams();
            if (i == total - 1 && total % 2 != 0) {
                params.columnSpec = GridLayout.spec(0, 2, 1f);
            } else {
                params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            }
            params.rowSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            params.width = 0;
            int margin = getResources().getDimensionPixelSize(R.dimen.spacing_small);
            params.setMargins(margin, margin, margin, margin);
            itemView.setLayoutParams(params);

            itemView.setOnClickListener(v -> {
                Intent intent = new Intent(this, RomDetailsActivity.class);
                intent.putExtra("rom_id", rom.id);
                intent.putExtra("rom_name", rom.name);
                startActivity(intent);
            });

            romGrid.addView(itemView);
        }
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

    private static class RomItem {
        String id, name, tagline, rating, initial;
        RomItem(String id, String n, String t, String r, String i) {
            this.id = id; name=n; tagline=t; rating=r; initial=i;
        }
    }
}
