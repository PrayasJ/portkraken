package com.winlator.core;

import android.app.Activity;
import android.app.Dialog;
import android.view.Window;
import android.view.WindowManager;
import android.widget.TextView;

import com.winlator.Engine;
import com.winlator.R;

public class PreloaderDialog {
    private final Activity activity;
    private Dialog dialog;
    private Runnable onCancel;
    private String name = "";

    public PreloaderDialog(Activity activity) {
        this.activity = activity;
    }

    /** The app's own starting screen for the game called [name], which can be given up with [onCancel]. */
    public void setGame(String name, Runnable onCancel) {
        this.name = name != null ? name : "";
        this.onCancel = onCancel;
    }

    private void create() {
        if (dialog != null) return;
        dialog = new Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);
        if (Engine.startScreen != null && onCancel != null) {
            android.view.View view = Engine.startScreen.create(activity, name, onCancel);
            // A dialog has none of the owners Compose looks for; they are the activity's.
            android.view.View decor = activity.getWindow().getDecorView(), own = dialog.getWindow().getDecorView();
            for (int id : new int[]{androidx.lifecycle.runtime.R.id.view_tree_lifecycle_owner, androidx.lifecycle.viewmodel.R.id.view_tree_view_model_store_owner,
                    androidx.savedstate.R.id.view_tree_saved_state_registry_owner}) own.setTag(id, decor.getTag(id));
            dialog.setContentView(view);
            dialog.setCancelable(true);
            dialog.setOnCancelListener((d) -> onCancel.run());
        }
        else dialog.setContentView(R.layout.preloader_dialog);

        Window window = dialog.getWindow();
        if (window != null) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
    }

    public synchronized void show(int textResId) {
        if (isShowing()) return;
        close();
        if (dialog == null) create();
        TextView text = dialog.findViewById(R.id.TextView);
        if (text != null) text.setText(textResId);
        dialog.show();
    }

    public void showOnUiThread(final int textResId) {
        activity.runOnUiThread(() -> show(textResId));
    }

    public synchronized void close() {
        try {
            if (dialog != null) {
                dialog.dismiss();
            }
        }
        catch (Exception e) {}
    }

    public void closeOnUiThread() {
        activity.runOnUiThread(this::close);
    }

    public boolean isShowing() {
        return dialog != null && dialog.isShowing();
    }
}
