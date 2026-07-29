package com.nethunter.phosh;

import android.app.AlertDialog;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

public class DialogHelper {

    public interface DialogCallback {
        void onConfirm();
    }

    /**
     * Non-cancelable, no-buttons dialog for actions with a real delay before
     * anything else visible happens (e.g. the multi-second gap between
     * confirming a reboot and services actually stopping) -- a bare Toast
     * disappears well before that gap ends, leaving the app looking hung
     * right when the user most wants confirmation something is happening.
     * Caller doesn't need to dismiss it for the reboot case (the Activity
     * dies with the device); returned only so other callers can if needed.
     */
    public static AlertDialog showBlockingProgressDialog(Context context, String message) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        int pad = (int) (24 * context.getResources().getDisplayMetrics().density);
        layout.setPadding(pad, pad, pad, pad);

        ProgressBar spinner = new ProgressBar(context);
        layout.addView(spinner);

        TextView text = new TextView(context);
        text.setText(message);
        text.setTextSize(16f);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        textParams.setMarginStart(pad);
        text.setLayoutParams(textParams);
        layout.addView(text);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setView(layout)
                .setCancelable(false)
                .create();
        dialog.show();
        return dialog;
    }

    public static void showConfirmDialog(Context context, String title, String message, String confirmText, int iconRes, int colorRes, DialogCallback callback) {
        View dialogView = LayoutInflater.from(context).inflate(R.layout.comp_confirm_dialog, null);
        
        TextView titleView = dialogView.findViewById(R.id.dialog_title);
        TextView messageView = dialogView.findViewById(R.id.dialog_message);
        ImageView iconView = dialogView.findViewById(R.id.dialog_icon);
        com.google.android.material.button.MaterialButton btnConfirm = dialogView.findViewById(R.id.btn_confirm);
        com.google.android.material.button.MaterialButton btnCancel = dialogView.findViewById(R.id.btn_cancel);

        titleView.setText(title);
        messageView.setText(message);
        iconView.setImageResource(iconRes);
        btnConfirm.setText(confirmText);
        
        if (colorRes != 0) {
            int color = context.getResources().getColor(colorRes);
            iconView.setColorFilter(color);
            btnConfirm.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color));
        }

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setView(dialogView)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        btnConfirm.setOnClickListener(v -> {
            dialog.dismiss();
            if (callback != null) callback.onConfirm();
        });

        btnCancel.setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }
}
