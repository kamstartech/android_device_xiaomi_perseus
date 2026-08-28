/*
 * Minimal stub for libsndcardparser.so.
 *
 * libtinyalsav2 (the new tinyalsa shipped in Android 15 vendor images)
 * dlopen()s libsndcardparser.so to resolve virtual/plugin sound card
 * definitions. The sdm845 CAF audio HAL does not ship this library because
 * it does not use the AGM virtual-sound-card framework.
 *
 * Without the library present, every PCM/mixer open attempt logs
 * "library libsndcardparser.so not found" and PulseAudio's droid module
 * fails to create any audio device.
 *
 * This stub exports the one symbol libtinyalsav2 looks up:
 *   struct snd_node_ops snd_card_ops
 * All function pointers return failure/NULL, which makes the plugin
 * framework fall back to the real hardware nodes.
 */

#include <errno.h>
#include <stdlib.h>

struct snd_node_ops {
    void* (*open_card)(unsigned int card);
    void (*close_card)(void *card);
    int (*get_int)(void *node, const char *prop, int *val);
    int (*get_str)(void *node, const char *prop, char **val);
    void* (*get_mixer)(void *card);
    void* (*get_pcm)(void *card, unsigned int id);
    void* (*get_compress)(void *card, unsigned int id);
};

static void *stub_open_card(unsigned int card)
{
    (void)card;
    return NULL;
}

static void stub_close_card(void *card)
{
    (void)card;
}

static int stub_get_int(void *node, const char *prop, int *val)
{
    (void)node;
    (void)prop;
    (void)val;
    return -EINVAL;
}

static int stub_get_str(void *node, const char *prop, char **val)
{
    (void)node;
    (void)prop;
    (void)val;
    return -EINVAL;
}

static void *stub_get_mixer(void *card)
{
    (void)card;
    return NULL;
}

static void *stub_get_pcm(void *card, unsigned int id)
{
    (void)card;
    (void)id;
    return NULL;
}

static void *stub_get_compress(void *card, unsigned int id)
{
    (void)card;
    (void)id;
    return NULL;
}

struct snd_node_ops snd_card_ops = {
    .open_card = stub_open_card,
    .close_card = stub_close_card,
    .get_int = stub_get_int,
    .get_str = stub_get_str,
    .get_mixer = stub_get_mixer,
    .get_pcm = stub_get_pcm,
    .get_compress = stub_get_compress,
};
