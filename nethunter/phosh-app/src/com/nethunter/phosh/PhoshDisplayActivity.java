package com.nethunter.phosh;

import android.app.Activity;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.Window;
import android.view.WindowManager;
import androidx.annotation.NonNull;

public class PhoshDisplayActivity extends Activity implements SurfaceHolder.Callback {
    private SurfaceView surfaceView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        surfaceView = new SurfaceView(this);
        setContentView(surfaceView);
        surfaceView.getHolder().addCallback(this);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int x = (int) event.getX();
        int y = (int) event.getY();
        int action = event.getActionMasked();
        nativeSendTouchEvent(action, x, y);
        return true;
    }

    @Override
    public void surfaceCreated(@NonNull SurfaceHolder holder) {
        nativeStartRenderer(holder.getSurface());
    }

    @Override
    public void surfaceChanged(@NonNull SurfaceHolder holder, int format, int width, int height) {
    }

    @Override
    public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
        nativeStopRenderer();
    }

    public native void nativeStartRenderer(android.view.Surface surface);
    public native void nativeStopRenderer();
    public native void nativeSendTouchEvent(int action, int x, int y);

    static {
        System.loadLibrary("phosh-native");
    }
}
