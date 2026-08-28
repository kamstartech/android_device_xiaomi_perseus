#define LOG_TAG "acdb_helper"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <dlfcn.h>
#include <log/log.h>
#include <cutils/list.h>
#include <linux/msm_audio_calibration.h>

#define MAX_CVD_VERSION_STRING_SIZE 100
#define CVD_VERSION_MIXER_CTL "CVD Version"

struct meta_key_list {
    struct listnode list;
    struct audio_cal_info_metainfo cal_info;
    char name[100];
};

typedef int (*acdb_init_v3_t)(const char *, char *, struct listnode *);

int main(int argc, char **argv) {
    void *handle;
    acdb_init_v3_t init_v3;
    int ret;
    char cvd_version[MAX_CVD_VERSION_STRING_SIZE] = {0};
    const char *snd_card_name = "sdm845-tavil-snd-card";
    struct listnode meta_key_list;
    struct meta_key_list *key_info;

    if (argc > 1) snd_card_name = argv[1];

    handle = dlopen("libacdbloader.so", RTLD_NOW);
    if (!handle) {
        ALOGE("dlopen failed: %s", dlerror());
        return 1;
    }

    init_v3 = (acdb_init_v3_t)dlsym(handle, "acdb_loader_init_v3");
    if (!init_v3) {
        ALOGE("dlsym init_v3 failed: %s", dlerror());
        dlclose(handle);
        return 1;
    }

    list_init(&meta_key_list);
    key_info = calloc(1, sizeof(*key_info));
    if (key_info) {
        key_info->cal_info.nKey = 0;
        list_add_tail(&meta_key_list, &key_info->list);
    }

    ret = init_v3(snd_card_name, cvd_version, &meta_key_list);
    ALOGI("acdb_loader_init_v3 returned %d", ret);

    dlclose(handle);
    return ret;
}
