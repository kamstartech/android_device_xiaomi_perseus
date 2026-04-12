/*
 * This file contains device specific hooks.
 * Always enclose hooks to #if MR_DEVICE_HOOKS >= ver
 * with corresponding hook version!
 */
#ifndef _GNU_SOURCE
#define _GNU_SOURCE
#endif
#include <stdio.h>
#include <unistd.h>
#include <sys/stat.h>
#include <stdint.h>
#include <time.h>
#include <string.h>

#include <errno.h>
#include <signal.h>
#include <sys/wait.h>
#include <sys/types.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <fcntl.h>
#include <stdlib.h>
#include <poll.h>
#include <sys/sysmacros.h>

#include <private/android_filesystem_config.h>

extern "C" {
#include "log.h"
#include "util.h"
#include "mrom_data.h"
}

#include "multirom.h"
#include <libbootimg.h>

extern "C" {

#define GATEKEEPER_DATA_DIR "/data/misc/gatekeeper"
#define GATEKEEPER_COLDBOOT_PATH "/data/misc/gatekeeper/.coldboot"
#define RECOVERY_LD_LIBRARY_PATH "/vendor/lib64:/vendor/lib64/hw:/system/lib64:/system_ext/lib64"
#define RECOVERY_LD_CONFIG_FILE "/linkerconfig/ld.config.txt"
#define RECOVERY_QSEECOMD "/vendor/bin/qseecomd"
#define RECOVERY_KEYMASTER "/vendor/bin/hw/android.hardware.keymaster@4.0-service-qti"
#define RECOVERY_GATEKEEPER "/vendor/bin/hw/android.hardware.gatekeeper@1.0-service-qti"
#define RECOVERY_SERVICEMANAGER "/system/bin/servicemanager"

static char* os_version = nullptr;
static char* os_level = nullptr;
#if MR_DEVICE_HOOKS >= 1

int mrom_hook_after_android_mounts(const char *busybox_path, const char *base_path, int type)
{
    (void)busybox_path;
    (void)base_path;

    if (type == ROM_ANDROID_INTERNAL) {
        // remove gatekeeper workaround if it exists
        // /data/misc/gatekeeper/.coldboot
        if (access(GATEKEEPER_COLDBOOT_PATH, F_OK) == 0) {
            unlink(GATEKEEPER_COLDBOOT_PATH);
        }
    }
    return 0;
}
#endif /* MR_DEVICE_HOOKS >= 1 */

#if MR_DEVICE_HOOKS >= 2
void tramp_hook_before_device_init(void)
{
}
#endif /* MR_DEVICE_HOOKS >= 2 */


#if MR_DEVICE_HOOKS >= 3
void tramp_hook_encryption_setup(void)
{
    ERROR("tramp_hook_encryption_setup\n");

    // setup link for keymaster and gatekeeper
    mkdir_recursive("/vendor/bin/hw", 0755);

    // servicemanager
    if (access(RECOVERY_SERVICEMANAGER, F_OK) != 0) {
        ERROR("servicemanager not found\n");
    }

    // keymaster
    if (access(RECOVERY_KEYMASTER, F_OK) != 0) {
        ERROR("keymaster not found\n");
    }

    // gatekeeper
    if (access(RECOVERY_GATEKEEPER, F_OK) != 0) {
        ERROR("gatekeeper not found\n");
    }
}

void tramp_hook_encryption_cleanup(void)
{
    ERROR("tramp_hook_encryption_cleanup\n");
}
#endif /* MR_DEVICE_HOOKS >= 3 */

static void replace_tag(char *bootimg_cmdline, size_t bootimg_cmdline_cap, const char *tag, const char *replacement)
{
    char *pos = strstr(bootimg_cmdline, tag);
    if (pos)
    {
        char *end = strpbrk(pos, " \n");
        size_t tag_len = end ? (size_t)(end - pos) : strlen(pos);
        size_t replacement_len = strlen(replacement);
        size_t cmdline_len = strlen(bootimg_cmdline);

        if (cmdline_len - tag_len + replacement_len < bootimg_cmdline_cap)
        {
            memmove(pos + replacement_len, pos + tag_len, cmdline_len - (pos - bootimg_cmdline) - tag_len + 1);
            memcpy(pos, replacement, replacement_len);
        }
    }
}

#if MR_DEVICE_HOOKS >= 4
void mrom_hook_fixup_full_cmdline(char *bootimg_cmdline, size_t bootimg_cmdline_cap)
{
    // force dm-verity to Logging mode to prevent scary "your phone is corrupt" message
    replace_tag(bootimg_cmdline, bootimg_cmdline_cap, "androidboot.veritymode=", "androidboot.veritymode=logging");
}

} // extern "C"
#endif
