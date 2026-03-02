#include <unistd.h>
#include <fcntl.h>
#include <linux/uinput.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <sys/stat.h>
#include <string.h>
#include <stdint.h>
#include <stdio.h>

/* nethunter-input: Minimal Virtual Touch Daemon
 *
 * Creates a uinput virtual touchscreen that injects events into the Linux
 * input subsystem. Touch coordinates arrive from DirectKeXActivity (Android)
 * via a Unix socket.
 *
 * Packet format: [action(int32), x(int32), y(int32)]
 *   action 0 = ACTION_DOWN, 1 = ACTION_UP, 2 = ACTION_MOVE
 *
 * LIMITATION: uinput events go to /dev/input which is read by DRM/libinput
 * backends. When Phoc runs with WLR_BACKENDS=headless, it does NOT read
 * /dev/input. Touch input must be injected at the Wayland level instead
 * (e.g., via wtype, ydotool, or a custom Wayland input client).
 *
 * TODO: Add keyboard event support (action 3 = KEY_DOWN, 4 = KEY_UP)
 * TODO: Add ACTION_MOVE support for drag gestures
 */

#define SOCKET_PATH "/dev/socket/nethunter_input.sock"

void setup_uinput(int uinput_fd) {
    ioctl(uinput_fd, UI_SET_EVBIT, EV_KEY);
    ioctl(uinput_fd, UI_SET_KEYBIT, BTN_TOUCH);
    ioctl(uinput_fd, UI_SET_EVBIT, EV_ABS);
    ioctl(uinput_fd, UI_SET_ABSBIT, ABS_X);
    ioctl(uinput_fd, UI_SET_ABSBIT, ABS_Y);

    struct uinput_user_dev uidev;
    memset(&uidev, 0, sizeof(uidev));
    strncpy(uidev.name, "NetHunter Virtual Touch", UINPUT_MAX_NAME_SIZE);
    uidev.id.bustype = BUS_USB;
    uidev.id.vendor  = 0x1;
    uidev.id.product = 0x1;
    uidev.id.version = 1;
    uidev.absmax[ABS_X] = 1080;
    uidev.absmax[ABS_Y] = 2340;

    write(uinput_fd, &uidev, sizeof(uidev));
    ioctl(uinput_fd, UI_DEV_CREATE);
}

void send_event(int fd, uint16_t type, uint16_t code, int32_t val) {
    struct input_event ie;
    memset(&ie, 0, sizeof(ie));
    ie.type = type;
    ie.code = code;
    ie.value = val;
    write(fd, &ie, sizeof(ie));
}

int main() {
    int uinput_fd = open("/dev/uinput", O_WRONLY | O_NONBLOCK);
    if (uinput_fd < 0) return 1;
    setup_uinput(uinput_fd);

    unlink(SOCKET_PATH);
    int server_fd = socket(AF_UNIX, SOCK_STREAM, 0);
    struct sockaddr_un addr;
    memset(&addr, 0, sizeof(addr));
    addr.sun_family = AF_UNIX;
    strncpy(addr.sun_path, SOCKET_PATH, sizeof(addr.sun_path)-1);

    bind(server_fd, (struct sockaddr *)&addr, sizeof(addr));
    chmod(SOCKET_PATH, 0666);
    listen(server_fd, 1);

    int32_t packet[3];
    while (1) {
        int client_fd = accept(server_fd, NULL, NULL);
        if (client_fd < 0) continue;
        while (read(client_fd, packet, sizeof(packet)) > 0) {
            int32_t action = packet[0];
            int32_t x = packet[1];
            int32_t y = packet[2];

            if (action == 0) { // ACTION_DOWN
                send_event(uinput_fd, EV_KEY, BTN_TOUCH, 1);
            } else if (action == 1) { // ACTION_UP
                send_event(uinput_fd, EV_KEY, BTN_TOUCH, 0);
            }
            
            send_event(uinput_fd, EV_ABS, ABS_X, x);
            send_event(uinput_fd, EV_ABS, ABS_Y, y);
            send_event(uinput_fd, EV_SYN, SYN_REPORT, 0);
        }
        close(client_fd);
    }
    return 0;
}
