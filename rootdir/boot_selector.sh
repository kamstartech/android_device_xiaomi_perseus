#!/sbin/sh
# Boot OS Selector - Interactive boot menu
# Runs as PID 1 in boot ramdisk, presents menu to choose OS

DEFAULT_OS="android"
TIMEOUT=5
LOG_FILE="/dev/kmsg"

log() {
    echo "[boot_selector] $1" > $LOG_FILE
}

# Simple text-based boot menu
show_menu() {
    clear
    echo ""
    echo "======================================"
    echo "     Perseus Dual Boot Menu"
    echo "======================================"
    echo ""
    echo "  1) Boot Android (default)"
    echo "  2) Boot Ubuntu Touch"
    echo ""
    echo "======================================"
    echo ""
    echo -n "Select option (1-2) [${TIMEOUT}s timeout]: "

    # Read input with timeout
    if read -t $TIMEOUT choice; then
        case "$choice" in
            1|"") return 1 ;;  # Android
            2) return 2 ;;     # Ubuntu
            *) return 1 ;;     # Invalid = Android
        esac
    else
        # Timeout = default Android
        echo ""
        echo "Timeout - booting Android..."
        return 1
    fi
}

log "Boot OS Selector starting..."

# Setup console for menu
if [ -c /dev/console ]; then
    exec < /dev/console > /dev/console 2>&1
fi

# Show boot menu
show_menu
choice=$?

case $choice in
    1)
        log "User selected Android"
        exec /sbin/continue_android.sh
        ;;
    2)
        log "User selected Ubuntu Touch"
        exec /sbin/switch_to_ubuntu.sh
        ;;
    *)
        log "Invalid choice, defaulting to Android"
        exec /sbin/continue_android.sh
        ;;
esac
