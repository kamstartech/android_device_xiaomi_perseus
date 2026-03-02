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
#include <thread>
#include <atomic>
#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>

#define LOG_TAG "Phosh"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)

#define UI_SOCKET_PATH    "/dev/socket/nethunter_ui.sock"
#define INPUT_SOCKET_PATH "/dev/socket/nethunter_input.sock"

static std::atomic<bool> rendering(false);
static int input_fd = -1;
static std::thread render_thread;
static ANativeWindow *active_window = nullptr;

static void render_loop() {
    LOGD("Starting socket listener at %s", UI_SOCKET_PATH);

    unlink(UI_SOCKET_PATH);
    int server_fd = socket(AF_UNIX, SOCK_STREAM, 0);
    if (server_fd < 0) return;

    struct sockaddr_un addr;
    memset(&addr, 0, sizeof(addr));
    addr.sun_family = AF_UNIX;
    strncpy(addr.sun_path, UI_SOCKET_PATH, sizeof(addr.sun_path) - 1);

    if (bind(server_fd, (struct sockaddr *)&addr, sizeof(addr)) < 0) {
        close(server_fd);
        return;
    }

    chmod(UI_SOCKET_PATH, 0666);
    listen(server_fd, 1);

    int width = 1080;
    int height = 2340;
    size_t line_size = width * 4;
    uint8_t *frame_data = (uint8_t *)malloc(line_size * height);

    while (rendering) {
        int client_fd = accept(server_fd, nullptr, nullptr);
        if (client_fd < 0) continue;

        while (rendering) {
            size_t total_read = 0;
            while (total_read < line_size * height) {
                ssize_t n = read(client_fd, frame_data + total_read,
                                 (line_size * height) - total_read);
                if (n <= 0) break;
                total_read += n;
            }
            if (total_read < line_size * height) break;

            ANativeWindow_Buffer window_buffer;
            if (ANativeWindow_lock(active_window, &window_buffer, nullptr) == 0) {
                uint8_t *src = frame_data;
                uint8_t *dst = (uint8_t *)window_buffer.bits;
                for (int y = 0; y < height; y++) {
                    memcpy(dst, src, line_size);
                    src += line_size;
                    dst += window_buffer.stride * 4;
                }
                ANativeWindow_unlockAndPost(active_window);
            }
        }
        close(client_fd);
    }
    free(frame_data);
    close(server_fd);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_nethunter_phosh_PhoshDisplayActivity_nativeStartRenderer(
        JNIEnv *env, jobject, jobject surface) {
    if (rendering) return;
    active_window = ANativeWindow_fromSurface(env, surface);
    if (!active_window) return;
    ANativeWindow_setBuffersGeometry(active_window, 1080, 2340, WINDOW_FORMAT_RGBA_8888);
    rendering = true;
    render_thread = std::thread(render_loop);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_nethunter_phosh_PhoshDisplayActivity_nativeStopRenderer(JNIEnv *, jobject) {
    rendering = false;
    if (render_thread.joinable()) render_thread.detach();
    if (active_window) {
        ANativeWindow_release(active_window);
        active_window = nullptr;
    }
    if (input_fd >= 0) {
        close(input_fd);
        input_fd = -1;
    }
}

extern "C"
JNIEXPORT void JNICALL
Java_com_nethunter_phosh_PhoshDisplayActivity_nativeSendTouchEvent(
        JNIEnv *, jobject, jint action, jint x, jint y) {
    if (input_fd < 0) {
        input_fd = socket(AF_UNIX, SOCK_STREAM, 0);
        if (input_fd < 0) return;

        struct sockaddr_un addr;
        memset(&addr, 0, sizeof(addr));
        addr.sun_family = AF_UNIX;
        strncpy(addr.sun_path, INPUT_SOCKET_PATH, sizeof(addr.sun_path) - 1);

        if (connect(input_fd, (struct sockaddr *)&addr, sizeof(addr)) < 0) {
            close(input_fd);
            input_fd = -1;
            return;
        }
    }

    int32_t packet[3] = {action, x, y};
    if (send(input_fd, packet, sizeof(packet), MSG_NOSIGNAL) < 0) {
        close(input_fd);
        input_fd = -1;
    }
}
