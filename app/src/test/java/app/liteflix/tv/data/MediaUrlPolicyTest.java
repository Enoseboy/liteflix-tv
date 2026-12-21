package app.liteflix.tv.data;

import org.junit.Test;

import static org.junit.Assert.*;

public final class MediaUrlPolicyTest {
    @Test public void acceptsOnlyPublicHttpsMediaUrls() {
        assertTrue(MediaUrlPolicy.allowed("https://media.example/a.m3u8"));
        assertTrue(MediaUrlPolicy.allowed("https://media.example/path/a.m3u8?token=abc&exp=1"));
        assertTrue(MediaUrlPolicy.allowed("https://cdn.example:8443/a.mp4"));
        for (String bad : new String[]{
                null, "", "http://media.example/a.m3u8", "file:///a.m3u8",
                "https://user:pass@media.example/a.m3u8", "https://localhost/a.m3u8",
                "https://foo.local/a.m3u8", "https://127.0.0.1/a.m3u8", "https://10.0.0.1/a.m3u8",
                "https://192.168.1.2/a.m3u8", "https://172.16.0.1/a.m3u8", "https://172.31.9.9/a.m3u8",
                "https://169.254.1.1/a.m3u8", "https://0.1.2.3/a.m3u8",
                "https://[::1]/a.m3u8", "https://media.example/" + "a".repeat(4100),
                "not a url"}) {
            assertFalse(String.valueOf(bad), MediaUrlPolicy.allowed(bad));
        }
        // 172.32 is public-shaped input for this simple policy; 172.16-31 are blocked above.
        assertTrue(MediaUrlPolicy.allowed("https://172.32.0.1/a.m3u8"));
    }
}
