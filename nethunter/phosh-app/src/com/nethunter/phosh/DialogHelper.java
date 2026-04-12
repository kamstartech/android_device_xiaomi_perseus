package com.nethunter.phosh;

import android.app.AlertDialog;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

public class DialogHelper {

    public interface DialogCallback {
        void onConfirm();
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
