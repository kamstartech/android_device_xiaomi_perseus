/* nethunter-touch: uinput Multitouch Input Daemon
 *
 * Creates a virtual touchscreen via /dev/uinput using the MT type B
 * (slot) protocol.  libinput picks it up and delivers wl_touch events
 * to the Phoc compositor, giving Phosh native touch gesture support
 * (kinetic scroll, edge swipe, pinch-to-zoom, long-press, etc.).
 *
 * Modelled after the kernel's fts touchscreen driver (fts_521):
 *   - Blocking writes to uinput (no O_NONBLOCK — prevents event drops)
 *   - Proper CLOCK_MONOTONIC timestamps on every event
 *   - ABS_MT_TOUCH_MAJOR/PRESSURE for libinput gesture recognition
 *   - BTN_TOOL_FINGER tracking (matches real hardware driver)
 *   - Touch state reset on client disconnect
 *
 * Listens on /dev/socket/nethunter_input.sock for packets from the
 * Phosh Android app (PhoshDisplayActivity).
 *
 * Packet format: [action(int32), pointer_id(int32), x(int32), y(int32)]
 *   action 0 = DOWN  (new finger)
 *   action 1 = UP    (finger lifted)
 *   action 2 = MOVE  (finger moved)
 *
 * Compile:
 *   gcc -o nethunter-touch-input nethunter-input.c -O2
 *
 * Install:
 *   cp nethunter-touch-input /usr/local/bin/
 */

#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <unistd.h>
#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <time.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <sys/stat.h>
#include <sys/ioctl.h>
#include <poll.h>
#include <linux/uinput.h>
#include <linux/input.h>

#define SOCKET_PATH "/dev/socket/nethunter_input.sock"
#define DISPLAY_W   1080
#define DISPLAY_H   2340
#define MAX_SLOTS   10

/* Simulated touch area and pressure for libinput gesture recognition */
#define TOUCH_MAJOR  6
#define TOUCH_PRESSURE 50

static int uinput_fd = -1;
static volatile int running = 1;

static void handle_signal(int sig) {
    (void)sig;
    running = 0;
}

/* Emit a single input event with proper CLOCK_MONOTONIC timestamp */
static void emit(int type, int code, int value) {
    struct input_event ev;
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    ev.input_event_sec  = ts.tv_sec;
    ev.input_event_usec = ts.tv_nsec / 1000;
    ev.type  = type;
    ev.code  = code;
    ev.value = value;
    ssize_t ret;
    do {
        ret = write(uinput_fd, &ev, sizeof(ev));
    } while (ret < 0 && errno == EINTR);
}

static void emit_syn(void) {
    emit(EV_SYN, SYN_REPORT, 0);
}

static int setup_uinput(void) {
    /* Blocking mode — guarantees every event is delivered to the kernel */
    uinput_fd = open("/dev/uinput", O_WRONLY);
    if (uinput_fd < 0) {
        perror("[touch] open /dev/uinput");
        return -1;
    }

    /* Event types */
    ioctl(uinput_fd, UI_SET_EVBIT, EV_ABS);
    ioctl(uinput_fd, UI_SET_EVBIT, EV_KEY);
    ioctl(uinput_fd, UI_SET_EVBIT, EV_SYN);

    /* Key bits — matches real fts driver */
    ioctl(uinput_fd, UI_SET_KEYBIT, BTN_TOUCH);
    ioctl(uinput_fd, UI_SET_KEYBIT, BTN_TOOL_FINGER);

    /* MT type B axes */
    ioctl(uinput_fd, UI_SET_ABSBIT, ABS_MT_SLOT);
    ioctl(uinput_fd, UI_SET_ABSBIT, ABS_MT_TRACKING_ID);
    ioctl(uinput_fd, UI_SET_ABSBIT, ABS_MT_POSITION_X);
    ioctl(uinput_fd, UI_SET_ABSBIT, ABS_MT_POSITION_Y);
    ioctl(uinput_fd, UI_SET_ABSBIT, ABS_MT_TOUCH_MAJOR);
    ioctl(uinput_fd, UI_SET_ABSBIT, ABS_MT_PRESSURE);

    /* Single-touch fallback (kernel copies from MT with INPUT_MT_DIRECT) */
    ioctl(uinput_fd, UI_SET_ABSBIT, ABS_X);
    ioctl(uinput_fd, UI_SET_ABSBIT, ABS_Y);

    /* Direct-input touchscreen (not a trackpad) */
    ioctl(uinput_fd, UI_SET_PROPBIT, INPUT_PROP_DIRECT);

    struct uinput_setup setup;
    memset(&setup, 0, sizeof(setup));
    snprintf(setup.name, UINPUT_MAX_NAME_SIZE, "nethunter-touch");
    setup.id.bustype = BUS_VIRTUAL;
    setup.id.vendor  = 0x4e48;  /* "NH" */
    setup.id.product = 0x0001;
    setup.id.version = 3;

    if (ioctl(uinput_fd, UI_DEV_SETUP, &setup) < 0) {
        perror("[touch] UI_DEV_SETUP");
        close(uinput_fd);
        return -1;
    }

    /* Axis configuration with resolution (needed for libinput gestures) */
    struct uinput_abs_setup abs;

    memset(&abs, 0, sizeof(abs));
    abs.code = ABS_MT_SLOT;
    abs.absinfo.maximum = MAX_SLOTS - 1;
    ioctl(uinput_fd, UI_ABS_SETUP, &abs);

    memset(&abs, 0, sizeof(abs));
    abs.code = ABS_MT_TRACKING_ID;
    abs.absinfo.maximum = 65535;
    ioctl(uinput_fd, UI_ABS_SETUP, &abs);

    memset(&abs, 0, sizeof(abs));
    abs.code = ABS_MT_POSITION_X;
    abs.absinfo.maximum = DISPLAY_W - 1;
    abs.absinfo.resolution = 15;  /* ~15 units/mm at 1080px / 72mm */
    ioctl(uinput_fd, UI_ABS_SETUP, &abs);

    memset(&abs, 0, sizeof(abs));
    abs.code = ABS_MT_POSITION_Y;
    abs.absinfo.maximum = DISPLAY_H - 1;
    abs.absinfo.resolution = 15;
    ioctl(uinput_fd, UI_ABS_SETUP, &abs);

    memset(&abs, 0, sizeof(abs));
    abs.code = ABS_MT_TOUCH_MAJOR;
    abs.absinfo.maximum = 255;
    ioctl(uinput_fd, UI_ABS_SETUP, &abs);

    memset(&abs, 0, sizeof(abs));
    abs.code = ABS_MT_PRESSURE;
    abs.absinfo.maximum = 255;
    ioctl(uinput_fd, UI_ABS_SETUP, &abs);

    memset(&abs, 0, sizeof(abs));
    abs.code = ABS_X;
    abs.absinfo.maximum = DISPLAY_W - 1;
    abs.absinfo.resolution = 15;
    ioctl(uinput_fd, UI_ABS_SETUP, &abs);

    memset(&abs, 0, sizeof(abs));
    abs.code = ABS_Y;
    abs.absinfo.maximum = DISPLAY_H - 1;
    abs.absinfo.resolution = 15;
    ioctl(uinput_fd, UI_ABS_SETUP, &abs);

    if (ioctl(uinput_fd, UI_DEV_CREATE) < 0) {
        perror("[touch] UI_DEV_CREATE");
        close(uinput_fd);
        return -1;
    }

    usleep(200000);
    fprintf(stderr, "[touch] uinput touchscreen created (%dx%d, %d slots)\n",
            DISPLAY_W, DISPLAY_H, MAX_SLOTS);
    return 0;
}

static int setup_socket(void) {
    unlink(SOCKET_PATH);

    int fd = socket(AF_UNIX, SOCK_STREAM, 0);
    if (fd < 0) {
        perror("[touch] socket");
        return -1;
    }

    struct sockaddr_un addr;
    memset(&addr, 0, sizeof(addr));
    addr.sun_family = AF_UNIX;
    strncpy(addr.sun_path, SOCKET_PATH, sizeof(addr.sun_path) - 1);

    if (bind(fd, (struct sockaddr *)&addr, sizeof(addr)) < 0) {
        perror("[touch] bind");
        close(fd);
        return -1;
    }

    chmod(SOCKET_PATH, 0666);

    if (listen(fd, 2) < 0) {
        perror("[touch] listen");
        close(fd);
        return -1;
    }

    fprintf(stderr, "[touch] Listening on %s\n", SOCKET_PATH);
    return fd;
}

/* Per-slot state */
static int slot_active[MAX_SLOTS];
static int active_count = 0;
static int next_tid = 1;

static void reset_touch_state(void) {
    for (int i = 0; i < MAX_SLOTS; i++) {
        if (slot_active[i]) {
            emit(EV_ABS, ABS_MT_SLOT, i);
            emit(EV_ABS, ABS_MT_TRACKING_ID, -1);
        }
        slot_active[i] = 0;
    }
    if (active_count > 0) {
        emit(EV_KEY, BTN_TOUCH, 0);
        emit(EV_KEY, BTN_TOOL_FINGER, 0);
        emit_syn();
    }
    active_count = 0;
}

static int pointer_to_slot(int32_t pointer_id) {
    if (pointer_id < 0 || pointer_id >= MAX_SLOTS)
        return -1;
    return pointer_id;
}

static void handle_touch(int32_t action, int32_t pointer_id,
                         int32_t x, int32_t y)
{
    int slot = pointer_to_slot(pointer_id);
    if (slot < 0) return;

    if (x < 0) x = 0;
    if (y < 0) y = 0;
    if (x >= DISPLAY_W) x = DISPLAY_W - 1;
    if (y >= DISPLAY_H) y = DISPLAY_H - 1;

    switch (action) {
    case 0: /* DOWN */
        emit(EV_ABS, ABS_MT_SLOT, slot);
        emit(EV_ABS, ABS_MT_TRACKING_ID, next_tid++);
        if (next_tid > 65535) next_tid = 1;
        emit(EV_ABS, ABS_MT_POSITION_X, x);
        emit(EV_ABS, ABS_MT_POSITION_Y, y);
        emit(EV_ABS, ABS_MT_TOUCH_MAJOR, TOUCH_MAJOR);
        emit(EV_ABS, ABS_MT_PRESSURE, TOUCH_PRESSURE);
        slot_active[slot] = 1;
        active_count++;
        if (active_count == 1) {
            emit(EV_KEY, BTN_TOUCH, 1);
            emit(EV_KEY, BTN_TOOL_FINGER, 1);
        }
        emit(EV_ABS, ABS_X, x);
        emit(EV_ABS, ABS_Y, y);
        emit_syn();
        break;

    case 1: /* UP */
        emit(EV_ABS, ABS_MT_SLOT, slot);
        emit(EV_ABS, ABS_MT_TRACKING_ID, -1);
        slot_active[slot] = 0;
        active_count--;
        if (active_count <= 0) {
            active_count = 0;
            emit(EV_KEY, BTN_TOUCH, 0);
            emit(EV_KEY, BTN_TOOL_FINGER, 0);
        }
        emit_syn();
        break;

    case 2: /* MOVE */
        emit(EV_ABS, ABS_MT_SLOT, slot);
        emit(EV_ABS, ABS_MT_POSITION_X, x);
        emit(EV_ABS, ABS_MT_POSITION_Y, y);
        emit(EV_ABS, ABS_MT_TOUCH_MAJOR, TOUCH_MAJOR);
        emit(EV_ABS, ABS_MT_PRESSURE, TOUCH_PRESSURE);
        emit(EV_ABS, ABS_X, x);
        emit(EV_ABS, ABS_Y, y);
        emit_syn();
        break;

    default:
        fprintf(stderr, "[touch] Unknown action: %d\n", action);
        break;
    }
}

int main(void) {
    signal(SIGINT, handle_signal);
    signal(SIGTERM, handle_signal);
    signal(SIGPIPE, SIG_IGN);

    memset(slot_active, 0, sizeof(slot_active));

    if (setup_uinput() < 0)
        return 1;

    int server_fd = setup_socket();
    if (server_fd < 0)
        return 1;

    fprintf(stderr, "[touch] Ready — waiting for connections\n");

    while (running) {
        struct pollfd pfd = { .fd = server_fd, .events = POLLIN };
        int ret = poll(&pfd, 1, 1000);
        if (ret <= 0)
            continue;

        int client_fd = accept(server_fd, NULL, NULL);
        if (client_fd < 0) {
            if (errno == EINTR)
                continue;
            perror("[touch] accept");
            continue;
        }

        fprintf(stderr, "[touch] Client connected\n");

        int32_t packet[4];
        while (running) {
            ssize_t n = read(client_fd, packet, sizeof(packet));
            if (n <= 0)
                break;
            if (n < (ssize_t)sizeof(packet)) {
                ssize_t total = n;
                while (total < (ssize_t)sizeof(packet)) {
                    n = read(client_fd, (char *)packet + total,
                             sizeof(packet) - total);
                    if (n <= 0)
                        break;
                    total += n;
                }
                if (total < (ssize_t)sizeof(packet))
                    break;
            }

            handle_touch(packet[0], packet[1], packet[2], packet[3]);
        }

        fprintf(stderr, "[touch] Client disconnected\n");
        reset_touch_state();
        close(client_fd);
    }

    fprintf(stderr, "[touch] Shutting down\n");
    ioctl(uinput_fd, UI_DEV_DESTROY);
    close(uinput_fd);
    close(server_fd);
    unlink(SOCKET_PATH);
    return 0;
}
