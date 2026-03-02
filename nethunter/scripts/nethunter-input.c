/* nethunter-wl-input: Wayland Virtual Pointer Input Client
 *
 * Injects touch/pointer events directly into the Phoc Wayland compositor
 * via the wlr-virtual-pointer-unstable-v1 protocol.
 *
 * Listens on /dev/socket/nethunter_input.sock for packets from
 * DirectKeXActivity (Android side).
 *
 * Packet format: [action(int32), x(int32), y(int32)]
 *   action 0=DOWN, 1=UP, 2=MOVE
 *
 * Compile (inside namespace):
 *   gcc -o nethunter-wl-input nethunter-wl-input.c \
 *       wlr-virtual-pointer-unstable-v1-protocol.c \
 *       -lwayland-client -lrt
 *
 * Run:
 *   WAYLAND_DISPLAY=wayland-0 XDG_RUNTIME_DIR=/run/user/0 \
 *       ./nethunter-wl-input
 */

#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <unistd.h>
#include <errno.h>
#include <signal.h>
#include <time.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <sys/stat.h>
#include <poll.h>
#include <linux/input-event-codes.h>

#include <wayland-client.h>
#include "wlr-virtual-pointer-unstable-v1-client-protocol.h"

#define SOCKET_PATH "/dev/socket/nethunter_input.sock"
#define DISPLAY_W   1080
#define DISPLAY_H   2340

/* Wayland globals */
static struct wl_display *display;
static struct wl_registry *registry;
static struct wl_seat *seat;
static struct wl_output *output;
static struct zwlr_virtual_pointer_manager_v1 *pointer_mgr;
static struct zwlr_virtual_pointer_v1 *vpointer;

static volatile int running = 1;

static void handle_signal(int sig) {
    (void)sig;
    running = 0;
}

static uint32_t get_time_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (uint32_t)(ts.tv_sec * 1000 + ts.tv_nsec / 1000000);
}

/* Registry listener — bind globals we need */
static void registry_global(void *data, struct wl_registry *reg,
                            uint32_t name, const char *interface,
                            uint32_t version)
{
    (void)data;
    if (strcmp(interface, "wl_seat") == 0) {
        seat = wl_registry_bind(reg, name, &wl_seat_interface,
                                version < 1 ? version : 1);
    } else if (strcmp(interface, "wl_output") == 0) {
        if (!output) {
            output = wl_registry_bind(reg, name, &wl_output_interface,
                                      version < 1 ? version : 1);
        }
    } else if (strcmp(interface, "zwlr_virtual_pointer_manager_v1") == 0) {
        pointer_mgr = wl_registry_bind(reg, name,
                                        &zwlr_virtual_pointer_manager_v1_interface,
                                        version < 2 ? version : 2);
    }
}

static void registry_global_remove(void *data, struct wl_registry *reg,
                                   uint32_t name)
{
    (void)data;
    (void)reg;
    (void)name;
}

static const struct wl_registry_listener registry_listener = {
    .global = registry_global,
    .global_remove = registry_global_remove,
};

/* Set up the Wayland connection and virtual pointer */
static int setup_wayland(void) {
    display = wl_display_connect(NULL);
    if (!display) {
        fprintf(stderr, "[wl-input] Cannot connect to Wayland display\n");
        return -1;
    }

    registry = wl_display_get_registry(display);
    wl_registry_add_listener(registry, &registry_listener, NULL);
    wl_display_roundtrip(display);

    if (!pointer_mgr) {
        fprintf(stderr, "[wl-input] Compositor does not support "
                "zwlr_virtual_pointer_manager_v1\n");
        return -1;
    }

    if (!seat) {
        fprintf(stderr, "[wl-input] No wl_seat found\n");
        return -1;
    }

    /* Create virtual pointer bound to the output */
    if (output) {
        vpointer = zwlr_virtual_pointer_manager_v1_create_virtual_pointer_with_output(
            pointer_mgr, seat, output);
    } else {
        vpointer = zwlr_virtual_pointer_manager_v1_create_virtual_pointer(
            pointer_mgr, seat);
    }

    if (!vpointer) {
        fprintf(stderr, "[wl-input] Failed to create virtual pointer\n");
        return -1;
    }

    wl_display_roundtrip(display);
    fprintf(stderr, "[wl-input] Virtual pointer created successfully\n");

    wl_display_roundtrip(display);
    return 0;
}

/* Set up the Unix socket server */
static int setup_socket(void) {
    unlink(SOCKET_PATH);

    int fd = socket(AF_UNIX, SOCK_STREAM, 0);
    if (fd < 0) {
        perror("[wl-input] socket");
        return -1;
    }

    struct sockaddr_un addr;
    memset(&addr, 0, sizeof(addr));
    addr.sun_family = AF_UNIX;
    strncpy(addr.sun_path, SOCKET_PATH, sizeof(addr.sun_path) - 1);

    if (bind(fd, (struct sockaddr *)&addr, sizeof(addr)) < 0) {
        perror("[wl-input] bind");
        close(fd);
        return -1;
    }

    chmod(SOCKET_PATH, 0666);

    if (listen(fd, 2) < 0) {
        perror("[wl-input] listen");
        close(fd);
        return -1;
    }

    fprintf(stderr, "[wl-input] Listening on %s\n", SOCKET_PATH);
    return fd;
}

/* Process a single touch packet */
static void handle_touch_packet(int32_t action, int32_t x, int32_t y) {
    uint32_t now = get_time_ms();

    /* Clamp coordinates */
    if (x < 0) x = 0;
    if (y < 0) y = 0;
    if (x >= DISPLAY_W) x = DISPLAY_W - 1;
    if (y >= DISPLAY_H) y = DISPLAY_H - 1;

    switch (action) {
    case 0: /* ACTION_DOWN */
        zwlr_virtual_pointer_v1_motion_absolute(vpointer, now,
            (uint32_t)x, (uint32_t)y, DISPLAY_W, DISPLAY_H);
        zwlr_virtual_pointer_v1_button(vpointer, now,
            BTN_LEFT, WL_POINTER_BUTTON_STATE_PRESSED);
        zwlr_virtual_pointer_v1_frame(vpointer);
        break;

    case 1: /* ACTION_UP */
        zwlr_virtual_pointer_v1_motion_absolute(vpointer, now,
            (uint32_t)x, (uint32_t)y, DISPLAY_W, DISPLAY_H);
        zwlr_virtual_pointer_v1_button(vpointer, now,
            BTN_LEFT, WL_POINTER_BUTTON_STATE_RELEASED);
        zwlr_virtual_pointer_v1_frame(vpointer);
        break;

    case 2: /* ACTION_MOVE */
        zwlr_virtual_pointer_v1_motion_absolute(vpointer, now,
            (uint32_t)x, (uint32_t)y, DISPLAY_W, DISPLAY_H);
        zwlr_virtual_pointer_v1_frame(vpointer);
        break;

    default:
        fprintf(stderr, "[wl-input] Unknown action: %d\n", action);
        return;
    }

    /* Flush Wayland events to the compositor */
    wl_display_flush(display);
}

int main(void) {
    signal(SIGINT, handle_signal);
    signal(SIGTERM, handle_signal);
    signal(SIGPIPE, SIG_IGN);

    if (setup_wayland() < 0)
        return 1;

    int server_fd = setup_socket();
    if (server_fd < 0)
        return 1;

    fprintf(stderr, "[wl-input] Ready — waiting for connections\n");

    while (running) {
        /* Accept a client connection */
        struct pollfd pfd = { .fd = server_fd, .events = POLLIN };
        int ret = poll(&pfd, 1, 1000);
        if (ret <= 0)
            continue;

        int client_fd = accept(server_fd, NULL, NULL);
        if (client_fd < 0) {
            if (errno == EINTR)
                continue;
            perror("[wl-input] accept");
            continue;
        }

        fprintf(stderr, "[wl-input] Client connected\n");

        /* Read touch packets from client */
        int32_t packet[3];
        while (running) {
            ssize_t n = read(client_fd, packet, sizeof(packet));
            if (n <= 0)
                break;
            if (n < (ssize_t)sizeof(packet)) {
                /* Partial read — accumulate */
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

            handle_touch_packet(packet[0], packet[1], packet[2]);

            /* Process any pending Wayland events */
            wl_display_dispatch_pending(display);
        }

        fprintf(stderr, "[wl-input] Client disconnected\n");
        close(client_fd);
    }

    fprintf(stderr, "[wl-input] Shutting down\n");
    zwlr_virtual_pointer_v1_destroy(vpointer);
    zwlr_virtual_pointer_manager_v1_destroy(pointer_mgr);
    wl_registry_destroy(registry);
    wl_display_disconnect(display);
    close(server_fd);
    unlink(SOCKET_PATH);
    return 0;
}
