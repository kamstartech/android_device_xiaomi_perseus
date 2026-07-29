package com.nethunter.phosh;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class UbportsRootfsResolverTest {

    // Trimmed real shape of system-image.ubports.com's index.json (fields
    // this parser doesn't use are omitted; the two "full" entries mirror
    // the real versions 11 and 12 observed for the "enchilada" channel).
    private static final String SAMPLE_INDEX_JSON = "{"
        + "\"images\": ["
        + "  {\"type\": \"delta\", \"version\": 11, \"files\": ["
        + "    {\"order\": 0, \"path\": \"/pool/rootfs-DELTA-SHOULD-BE-IGNORED.tar.xz\"}"
        + "  ]},"
        + "  {\"type\": \"full\", \"version\": 11, \"files\": ["
        + "    {\"order\": 0, \"path\": \"/pool/rootfs-4c6dcb2ac9b71e3e6790f3a586a66736e127b0c817d7a45feb5049e4f255484a.tar.xz\"},"
        + "    {\"order\": 1, \"path\": \"/pool/device-OLDER-VERSION.tar.xz\"}"
        + "  ]},"
        + "  {\"type\": \"full\", \"version\": 12, \"files\": ["
        + "    {\"order\": 0, \"path\": \"/pool/rootfs-5df07ff97f843f279147b2347c8ac151df3cf2a4554df4b6779d588e01a2a87b.tar.xz\"},"
        + "    {\"order\": 1, \"path\": \"/pool/device-9b1144dd1f75628f32d20bb302ce3dc5c0e0126e07a78f21d8660b5c4c574969.tar.xz\"},"
        + "    {\"order\": 2, \"path\": \"/pool/boot-b0bac629b4463accb2c4fda1b1de7413e91662a1b9cdb3c718d1b4c9b109308b.tar.xz\"}"
        + "  ]}"
        + "]}";

    @Test
    public void picksOrderZeroPathFromLastFullEntry_notDelta_notOlderFull() throws Exception {
        String path = UbportsRootfsResolver.parseLatestRootfsPath(SAMPLE_INDEX_JSON);
        assertEquals(
            "/pool/rootfs-5df07ff97f843f279147b2347c8ac151df3cf2a4554df4b6779d588e01a2a87b.tar.xz",
            path
        );
    }

    @Test(expected = IllegalStateException.class)
    public void throwsWhenNoFullImagePresent() throws Exception {
        String noFullImages = "{\"images\": [{\"type\": \"delta\", \"version\": 1, \"files\": []}]}";
        UbportsRootfsResolver.parseLatestRootfsPath(noFullImages);
    }
}
