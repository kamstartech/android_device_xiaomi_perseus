package com.nethunter.phosh;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.widget.TextView;
import android.widget.Toast;

import com.offsec.nhterm.backend.TerminalSession;
import com.offsec.nhterm.frontend.session.view.TerminalView;
import com.offsec.nhterm.frontend.session.view.TerminalViewClient;

public class TerminalActivity extends Activity implements TerminalViewClient {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TerminalView terminalView;
    private TerminalSession terminalSession;
    private final StatusManager statusManager = new StatusManager();
    private String distroName;

    // Set to true once the login script has been sent. Prevents duplicate
    // login attempts if the sentinel appears more than once in the transcript.
    private volatile boolean sessionReady = false;

    // Sentinel used to detect that the bridge shell is alive and ready to
    // receive the login script. Must not appear in normal shell output.
    private static final String BRIDGE_SENTINEL = "__NH_BRIDGE_READY__";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_terminal);

        distroName = getIntent().getStringExtra("distro_name");
        if (distroName == null) distroName = "kali";

        DistroManager dm = new DistroManager();
        dm.setContext(this);
        dm.load();
        statusManager.setDistroManager(dm);

        ((TextView) findViewById(R.id.terminal_title)).setText("Chroot: " + distroName);
        findViewById(R.id.btn_back).setOnClickListener(v -> finish());

        terminalView = findViewById(R.id.terminal_view);
        terminalView.setTerminalViewClient(this);
        terminalView.setTextSize(12);

        terminalView.setFocusable(true);
        terminalView.setFocusableInTouchMode(true);
        terminalView.requestFocus();

        setupTerminal();
    }

    private void setupTerminal() {
        // PER USER REQUEST: Only allow terminal if the linux is running
        new Thread(() -> {
            boolean isRunning = statusManager.isNamespaceRunningStatic(distroName);
            if (!isRunning) {
                handler.post(() -> {
                    Toast.makeText(this, "Error: Distribution '" + distroName + "' is not running.", Toast.LENGTH_LONG).show();
                    finish();
                });
                return;
            }

            handler.post(this::initializeSession);
        }).start();
    }

    private void initializeSession() {
        String cmd = "/system/bin/nc";
        String[] args = {"/system/bin/nc", "127.0.0.1", "30000"};
        String cwd = getFilesDir().getAbsolutePath();
        String[] env = { "TERM=xterm-256color" };

        terminalSession = new TerminalSession(cmd, cwd, args, env, new TerminalSession.SessionChangedCallback() {
            @Override
            public void onTextChanged(TerminalSession changedSession) {
                terminalView.onScreenUpdated();
                // Sentinel-based handshake: send the login script the moment the
                // bridge shell proves it is alive. Using a fixed postDelayed(500)
                // was unreliable — the bridge could be slower or faster.
                if (!sessionReady) {
                    String screen = changedSession.getEmulator()
                            .getScreen()
                            .getSelectedText(0, -2000, changedSession.getEmulator().mColumns, 0);
                    if (screen != null && screen.contains(BRIDGE_SENTINEL)) {
                        sessionReady = true;
                        sendLoginScript();
                    }
                }
            }
            @Override
            public void onTitleChanged(TerminalSession changedSession) {}
            @Override
            public void onSessionFinished(TerminalSession finishedSession) {
                handler.post(() -> {
                    Toast.makeText(TerminalActivity.this, "Session closed", Toast.LENGTH_SHORT).show();
                    finish();
                });
            }
            @Override public void onClipboardText(TerminalSession session, String text) {}
            @Override public void onBell(TerminalSession session) {}
            @Override public void onColorsChanged(TerminalSession session) {}
        });

        terminalView.attachSession(terminalSession);

        // FORCE INITIALIZE: TerminalSession only starts threads after updateSize().
        // If the view is still zero-sized, force a standard 80x24 layout to
        // unblock the bridge connection before the layout pass completes.
        if (terminalView.getWidth() == 0) {
            terminalSession.updateSize(80, 24);
        }

        // Kick off the sentinel handshake. The bridge shell will echo the sentinel
        // back, onTextChanged detects it, and sendLoginScript() is called exactly once.
        terminalSession.write("echo " + BRIDGE_SENTINEL + "\n");
    }

    private void sendLoginScript() {
        String ptyScript =
            "chroot /data/rootfs /bin/sh << 'EOF'\n" +
            "if command -v python3 >/dev/null; then\n" +
            "    exec python3 -c 'import pty; pty.spawn(\"/bin/bash\")'\n" +
            "elif command -v python >/dev/null; then\n" +
            "    exec python -c 'import pty; pty.spawn(\"/bin/bash\")'\n" +
            "elif command -v script >/dev/null; then\n" +
            "    exec script -q -c /bin/bash /dev/null\n" +
            "else\n" +
            "    exec /bin/bash\n" +
            "fi\n" +
            "EOF\n";
        terminalSession.write(ptyScript);
        terminalSession.write("clear\n");
    }



    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (terminalSession != null) terminalSession.finishIfRunning();
    }

    // Output-only view doesn't need to handle input events
    @Override public float onScale(float scale) { return scale; }
    @Override public void onSingleTapUp(MotionEvent e) {
        // Tap on terminal shows software keyboard
        terminalView.requestFocus();
        android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(terminalView, 0);
    }
    @Override public boolean shouldBackButtonBeMappedToEscape() { return true; }
    @Override public void copyModeChanged(boolean copyMode) {}
    @Override public boolean onKeyDown(int keyCode, KeyEvent e, TerminalSession session) { return false; }
    @Override public boolean onKeyUp(int keyCode, KeyEvent e) { return false; }
    @Override public boolean readControlKey() { return false; }
    @Override public boolean readAltKey() { return false; }
    @Override public boolean readShiftKey() { return false; }
    @Override public boolean readFnKey() { return false; }
    @Override public boolean onCodePoint(int codePoint, boolean ctrlDown, TerminalSession session) { return false; }
    @Override public boolean onLongPress(MotionEvent event) { return false; }

    /**
     * Propagate terminal resize into the bash session running inside the chroot.
     *
     * TIOCSWINSZ on the outer PTY (nc) does not cross the TCP→bridge→pty.spawn
     * boundary, so the inner PTY that bash owns never learns the new size.
     * Sending "stty rows N cols N" as actual input reaches bash through the
     * existing byte pipe and calls TIOCSWINSZ on the inner PTY from within the
     * session — making TUI apps (vim, htop, nano) see the correct dimensions.
     */
    @Override
    public void onTerminalResize(int columns, int rows) {
        if (sessionReady && terminalSession != null && terminalSession.isRunning()) {
            terminalSession.write("stty rows " + rows + " cols " + columns + "\n");
        }
    }
}
