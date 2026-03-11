package com.nethunter.phosh;

import android.app.Activity;
import android.content.ContentResolver;
import android.graphics.Color;
import android.os.Bundle;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.lang.reflect.Method;

/**
 * Phosh display activity — full Android takeover for Linux phone UX.
 *
 * Display architecture (hardware-accelerated):
 *   Phoc (chroot) → libhybris EGL → SF compat surface → SurfaceFlinger → display
 *
 * Phoc creates its own SurfaceFlinger surface via libhybris. This activity
 * does NOT render — it acts as a transparent overlay that:
 *   1. Receives touch events and forwards them to nethunter-input (uinput)
 *   2. Controls surface visibility via a control socket to the chroot
 *   3. Locks down Android UI so the user sees only the Linux desktop
 *
 * When this activity is visible, Android is completely invisible:
 * - Status bar and navigation bar hidden (immersive sticky)
 * - Notification shade pull-down disabled (StatusBarManager)
 * - All touch events forwarded exclusively to Phosh
 *
 * When the activity is paused (home button, task switcher), the SF surface
 * is hidden and touch forwarding stops. Android resumes normally.
 * The chroot keeps running headless in the background.
 *
 * Touch forwarding: dispatchTouchEvent → JNI → nethunter-input daemon
 * → uinput MT type B → libinput → phoc → wl_touch → Phosh
 *
 * Packet format: int32_t[4] = {action, pointer_id, x, y}
 *   action 0 = DOWN, 1 = UP, 2 = MOVE
 */
public class PhoshDisplayActivity extends Activity {
    private OnBackInvokedCallback backCallback;
    private boolean surfaceVisible = false;

    /** StatusBarManager instance (obtained via reflection for hidden API access). */
    private Object statusBarManager;
    private Method statusBarDisable;

    // Hidden StatusBarManager constants
    private static final int DISABLE_EXPAND = 0x00010000;
    private static final int DISABLE_NOTIFICATION_ALERTS = 0x00040000;
    private static final int DISABLE_HOME = 0x00200000;
    private static final int DISABLE_BACK = 0x00400000;
    private static final int DISABLE_RECENT = 0x01000000;
    private static final int DISABLE_NONE = 0x00000000;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        requestWindowFeature(Window.FEATURE_NO_TITLE);

        Window window = getWindow();
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);

        WindowManager.LayoutParams lp = window.getAttributes();
        lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        window.setAttributes(lp);

        // Transparent fullscreen view — the SF surface rendered by Phoc
        // is composited by SurfaceFlinger behind this transparent activity window.
        View touchOverlay = new View(this);
        touchOverlay.setBackgroundColor(Color.TRANSPARENT);
        touchOverlay.setPointerIcon(PointerIcon.getSystemIcon(this, PointerIcon.TYPE_NULL));
        setContentView(touchOverlay);

        lockdownAndroidUI();
        applyImmersiveMode();

        nativeInit();

        backCallback = () -> { /* consume — Phosh handles its own navigation */ };
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_OVERLAY, backCallback);
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyImmersiveMode();
        nativeShowSurface();
        surfaceVisible = true;
    }

    @Override
    protected void onPause() {
        super.onPause();
        nativeHideSurface();
        surfaceVisible = false;
    }

    /**
     * Lock down all Android system UI so the user only sees Phosh.
     * - Disables notification shade pull-down and status bar expansion
     * - Sets system-level immersive policy for this package
     */
    private void lockdownAndroidUI() {
        try {
            statusBarManager = getSystemService("statusbar");
            statusBarDisable = statusBarManager.getClass()
                    .getMethod("disable", int.class);
            statusBarDisable.invoke(statusBarManager,
                    DISABLE_EXPAND | DISABLE_NOTIFICATION_ALERTS
                    | DISABLE_HOME | DISABLE_BACK | DISABLE_RECENT);
        } catch (Exception e) {
            statusBarManager = null;
        }

        ContentResolver cr = getContentResolver();
        Settings.Global.putString(cr, "policy_control",
                "immersive.full=com.nethunter.phosh");
    }

    /**
     * Restore all Android system UI to its previous state.
     */
    private void restoreAndroidUI() {
        if (statusBarManager != null && statusBarDisable != null) {
            try {
                statusBarDisable.invoke(statusBarManager, DISABLE_NONE);
            } catch (Exception ignored) {
            }
        }

        ContentResolver cr = getContentResolver();
        Settings.Global.putString(cr, "policy_control", "");
    }

    private void applyImmersiveMode() {
        Window window = getWindow();
        View decorView = window.getDecorView();

        decorView.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);

        WindowInsetsController insetsController = window.getInsetsController();
        if (insetsController != null) {
            insetsController.hide(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout());
            insetsController.setSystemBarsBehavior(
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyImmersiveMode();
    }

    /**
     * Intercept touch at the earliest point in the dispatch chain.
     * Only forward when the SF surface is visible (activity in foreground).
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (!surfaceVisible) return super.dispatchTouchEvent(event);

        // Filter out events from our own uinput device (vendor 0x4e48)
        // to prevent feedback loop: Activity→daemon→uinput→Activity.
        android.view.InputDevice dev = event.getDevice();
        if (dev != null && dev.getVendorId() == 0x4e48) {
            return true;
        }

        int action = event.getActionMasked();
        int pointerIndex;

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                nativeSendTouchEvent(0, event.getPointerId(0),
                        (int) event.getX(0), (int) event.getY(0));
                break;

            case MotionEvent.ACTION_POINTER_DOWN:
                pointerIndex = event.getActionIndex();
                nativeSendTouchEvent(0, event.getPointerId(pointerIndex),
                        (int) event.getX(pointerIndex),
                        (int) event.getY(pointerIndex));
                break;

            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < event.getPointerCount(); i++) {
                    nativeSendTouchEvent(2, event.getPointerId(i),
                            (int) event.getX(i), (int) event.getY(i));
                }
                break;

            case MotionEvent.ACTION_POINTER_UP:
                pointerIndex = event.getActionIndex();
                nativeSendTouchEvent(1, event.getPointerId(pointerIndex),
                        (int) event.getX(pointerIndex),
                        (int) event.getY(pointerIndex));
                break;

            case MotionEvent.ACTION_UP:
                nativeSendTouchEvent(1, event.getPointerId(0),
                        (int) event.getX(0), (int) event.getY(0));
                break;

            case MotionEvent.ACTION_CANCEL:
                for (int i = 0; i < event.getPointerCount(); i++) {
                    nativeSendTouchEvent(1, event.getPointerId(i),
                            (int) event.getX(i), (int) event.getY(i));
                }
                break;
        }
        return true;
    }

    @Override
    protected void onDestroy() {
        nativeHideSurface();
        nativeDestroy();
        restoreAndroidUI();
        super.onDestroy();
        if (backCallback != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(backCallback);
        }
    }

    /** Initialize native layer: connect to control and input sockets. */
    private native void nativeInit();

    /** Signal the chroot to show the SF surface (alpha=1.0, resume rendering). */
    private native void nativeShowSurface();

    /** Signal the chroot to hide the SF surface (alpha=0.0, pause rendering). */
    private native void nativeHideSurface();

    /** Clean up native resources. */
    private native void nativeDestroy();

    /** Forward a touch event to nethunter-input daemon via Unix socket. */
    private native void nativeSendTouchEvent(int action, int pointerId, int x, int y);

    static {
        System.loadLibrary("phosh-native");
    }
}
