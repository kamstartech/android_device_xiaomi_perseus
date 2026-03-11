#include <jni.h>
#include <unistd.h>
#include <fcntl.h>
#include <cstdlib>
#include <cstring>
#include <sys/socket.h>
#include <sys/un.h>
#include <sys/stat.h>
#include <cerrno>
#include <csignal>
#include <atomic>
#include <android/log.h>

#define LOG_TAG "Phosh"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

// Control socket for signaling the chroot-side display daemon (phoc-bridge)
// to show/hide the SurfaceFlinger surface.
// Protocol: single-byte commands over SOCK_DGRAM (fire-and-forget).
//   CMD_SHOW  = 0x01 — set SF surface alpha=1.0, resume rendering
//   CMD_HIDE  = 0x02 — set SF surface alpha=0.0, pause rendering
//   CMD_QUIT  = 0xFF — destroy SF surface and exit
#define CTL_SOCKET_PATH "/dev/socket/nethunter_display_ctl.sock"

// Input socket for touch event forwarding to nethunter-input daemon.
// Protocol: int32_t[4] = {action, pointer_id, x, y}
#define INPUT_SOCKET_PATH "/dev/socket/nethunter_input.sock"

static const uint8_t CMD_SHOW = 0x01;
static const uint8_t CMD_HIDE = 0x02;
static const uint8_t CMD_QUIT = 0xFF;

static int ctl_fd = -1;
static int input_fd = -1;

/**
 * Connect to the display control socket (DGRAM, fire-and-forget).
 * The chroot-side phoc-bridge daemon creates and listens on this socket.
 */
static bool ensure_ctl_connected() {
    if (ctl_fd >= 0) return true;

    ctl_fd = socket(AF_UNIX, SOCK_DGRAM, 0);
    if (ctl_fd < 0) {
        LOGE("Cannot create control socket: %s", strerror(errno));
        return false;
    }

    struct sockaddr_un addr;
    memset(&addr, 0, sizeof(addr));
    addr.sun_family = AF_UNIX;
    strncpy(addr.sun_path, CTL_SOCKET_PATH, sizeof(addr.sun_path) - 1);

    if (connect(ctl_fd, (struct sockaddr *)&addr, sizeof(addr)) < 0) {
        LOGD("Control socket not yet available: %s", strerror(errno));
        close(ctl_fd);
        ctl_fd = -1;
        return false;
    }

    LOGI("Connected to display control socket");
    return true;
}

/**
 * Send a command to the chroot display daemon.
 * Silently fails if the socket is not connected (chroot not running).
 */
static void send_ctl_command(uint8_t cmd) {
    if (!ensure_ctl_connected()) return;

    if (send(ctl_fd, &cmd, 1, MSG_NOSIGNAL) < 0) {
        LOGD("Control send failed: %s", strerror(errno));
        close(ctl_fd);
        ctl_fd = -1;
    }
}

/**
 * Connect to the nethunter-input daemon for touch event forwarding.
 * Uses SOCK_STREAM (reliable, ordered delivery).
 */
static bool ensure_input_connected() {
    if (input_fd >= 0) return true;

    input_fd = socket(AF_UNIX, SOCK_STREAM, 0);
    if (input_fd < 0) return false;

    struct sockaddr_un addr;
    memset(&addr, 0, sizeof(addr));
    addr.sun_family = AF_UNIX;
    strncpy(addr.sun_path, INPUT_SOCKET_PATH, sizeof(addr.sun_path) - 1);

    if (connect(input_fd, (struct sockaddr *)&addr, sizeof(addr)) < 0) {
        close(input_fd);
        input_fd = -1;
        return false;
    }

    LOGI("Connected to input socket");
    return true;
}

extern "C"
JNIEXPORT void JNICALL
Java_com_nethunter_phosh_PhoshDisplayActivity_nativeInit(JNIEnv *, jobject) {
    LOGI("PhoshDisplayActivity native init");
    // Pre-connect to sockets (will retry on first use if not available yet)
    ensure_ctl_connected();
    ensure_input_connected();
}

extern "C"
JNIEXPORT void JNICALL
Java_com_nethunter_phosh_PhoshDisplayActivity_nativeShowSurface(JNIEnv *, jobject) {
    LOGI("Showing SF surface");
    send_ctl_command(CMD_SHOW);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_nethunter_phosh_PhoshDisplayActivity_nativeHideSurface(JNIEnv *, jobject) {
    LOGI("Hiding SF surface");
    send_ctl_command(CMD_HIDE);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_nethunter_phosh_PhoshDisplayActivity_nativeDestroy(JNIEnv *, jobject) {
    LOGI("PhoshDisplayActivity native destroy");
    send_ctl_command(CMD_QUIT);

    if (ctl_fd >= 0) {
        close(ctl_fd);
        ctl_fd = -1;
    }
    if (input_fd >= 0) {
        close(input_fd);
        input_fd = -1;
    }
}

extern "C"
JNIEXPORT void JNICALL
Java_com_nethunter_phosh_PhoshDisplayActivity_nativeSendTouchEvent(
        JNIEnv *, jobject, jint action, jint pointerId, jint x, jint y) {
    if (!ensure_input_connected()) return;

    int32_t packet[4] = {action, pointerId, x, y};
    if (send(input_fd, packet, sizeof(packet), MSG_NOSIGNAL) < 0) {
        close(input_fd);
        input_fd = -1;
    }
}
