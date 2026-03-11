/* phosh-display-bridge: SurfaceFlinger surface lifecycle daemon
 *
 * Runs on the Android side (as root). Manages a fullscreen SurfaceFlinger
 * surface that Phoc (in the chroot) renders to via libhybris EGL.
 *
 * Listens on /dev/socket/nethunter_display_ctl.sock for single-byte
 * commands from the PhoshDisplayActivity Android app:
 *   CMD_SHOW (0x01) — set surface alpha=1.0, resume rendering
 *   CMD_HIDE (0x02) — set surface alpha=0.0, pause rendering
 *   CMD_QUIT (0xFF) — destroy surface and exit
 *
 * The surface is created at the highest z-order so it appears above
 * all Android windows. When the Phosh Android app is in the foreground
 * (transparent overlay), the user sees the Linux desktop rendered by
 * Phoc through the transparent activity window.
 *
 * When the app is minimized, CMD_HIDE makes the surface invisible,
 * and Android resumes normally. The chroot keeps running headless.
 *
 * Build (AOSP):
 *   Included in device/xiaomi/perseus/nethunter/ Android.mk
 *
 * Usage:
 *   /system/bin/phosh-display-bridge &
 *   (started by nethunter-service when the chroot boots)
 */

#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <csignal>
#include <unistd.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <sys/stat.h>
#include <errno.h>

// The SF compat layer header declares extern "C" functions.
// sf_client_create_full(bool) has a type mismatch (header says int,
// source says bool), so we use sf_client_create() instead.
#include <hybris/surface_flinger/surface_flinger_compatibility_layer.h>

#define LOG_TAG "PhoshDisplayBridge"

#ifdef __ANDROID__
#include <android/log.h>
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#else
#define LOGI(...) do { fprintf(stderr, "I/" LOG_TAG ": "); fprintf(stderr, __VA_ARGS__); fprintf(stderr, "\n"); } while(0)
#define LOGE(...) do { fprintf(stderr, "E/" LOG_TAG ": "); fprintf(stderr, __VA_ARGS__); fprintf(stderr, "\n"); } while(0)
#endif

#define CTL_SOCKET_PATH "/dev/socket/nethunter_display_ctl.sock"

static const uint8_t CMD_SHOW = 0x01;
static const uint8_t CMD_HIDE = 0x02;
static const uint8_t CMD_QUIT = 0xFF;

static volatile sig_atomic_t g_running = 1;

static void signal_handler(int) {
    g_running = 0;
}

int main() {
    signal(SIGINT, signal_handler);
    signal(SIGTERM, signal_handler);
    signal(SIGPIPE, SIG_IGN);

    // Query display dimensions
    size_t display_width = sf_get_display_width(0);
    size_t display_height = sf_get_display_height(0);
    if (display_width == 0 || display_height == 0) {
        LOGE("Cannot get display dimensions");
        return 1;
    }
    LOGI("Display: %zux%zu", display_width, display_height);

    // Create SF client with EGL support
    SfClient *client = sf_client_create();
    if (!client) {
        LOGE("Cannot create SurfaceFlinger client");
        return 1;
    }

    // Create fullscreen surface at highest z-order, initially hidden (alpha=0)
    SfSurfaceCreationParameters params;
    memset(&params, 0, sizeof(params));
    params.x = 0;
    params.y = 0;
    params.w = (int)display_width;
    params.h = (int)display_height;
    params.format = 1; // PIXEL_FORMAT_RGBA_8888
    params.layer = 0x7FFFFFFF; // INT_MAX — topmost layer
    params.alpha = 0.0f; // Start hidden
    params.create_egl_window_surface = 1;
    params.name = "PhoshDesktop";

    SfSurface *surface = sf_surface_create(client, &params);
    if (!surface) {
        LOGE("Cannot create SF surface");
        return 1;
    }
    LOGI("SF surface created (hidden, waiting for SHOW command)");

    // Create control socket (DGRAM — fire-and-forget from the app side)
    unlink(CTL_SOCKET_PATH);
    int sock_fd = socket(AF_UNIX, SOCK_DGRAM, 0);
    if (sock_fd < 0) {
        LOGE("Cannot create socket: %s", strerror(errno));
        return 1;
    }

    struct sockaddr_un addr;
    memset(&addr, 0, sizeof(addr));
    addr.sun_family = AF_UNIX;
    strncpy(addr.sun_path, CTL_SOCKET_PATH, sizeof(addr.sun_path) - 1);

    if (bind(sock_fd, (struct sockaddr *)&addr, sizeof(addr)) < 0) {
        LOGE("Cannot bind socket: %s", strerror(errno));
        close(sock_fd);
        return 1;
    }
    chmod(CTL_SOCKET_PATH, 0666);
    LOGI("Listening on %s", CTL_SOCKET_PATH);

    // Main loop: wait for commands
    bool visible = false;
    while (g_running) {
        uint8_t cmd;
        ssize_t n = recv(sock_fd, &cmd, 1, 0);
        if (n <= 0) {
            if (errno == EINTR) continue;
            break;
        }

        switch (cmd) {
            case CMD_SHOW:
                if (!visible) {
                    sf_surface_set_alpha(surface, 1.0f);
                    visible = true;
                    LOGI("Surface SHOWN");
                }
                break;

            case CMD_HIDE:
                if (visible) {
                    sf_surface_set_alpha(surface, 0.0f);
                    visible = false;
                    LOGI("Surface HIDDEN");
                }
                break;

            case CMD_QUIT:
                LOGI("QUIT received, shutting down");
                g_running = 0;
                break;

            default:
                LOGE("Unknown command: 0x%02x", cmd);
                break;
        }
    }

    // Cleanup
    close(sock_fd);
    unlink(CTL_SOCKET_PATH);
    LOGI("Exiting");
    return 0;
}
