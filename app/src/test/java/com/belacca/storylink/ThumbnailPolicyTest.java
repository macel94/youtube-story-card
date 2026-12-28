package com.belacca.storylink;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ThumbnailPolicyTest {
    @Test
    public void acceptsVerifiedYoutubeImageCdnHostsOverHttps() {
        assertTrue(ThumbnailPolicy.isAllowedThumbnailUrl(
                "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"));
        assertTrue(ThumbnailPolicy.isAllowedThumbnailUrl(
                "https://img.youtube.com/vi/dQw4w9WgXcQ/hqdefault.jpg"));
        assertTrue(ThumbnailPolicy.isAllowedThumbnailUrl(
                "https://i1.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"));
        assertTrue(ThumbnailPolicy.isAllowedThumbnailUrl(
                "https://I.YTIMG.COM/vi/dQw4w9WgXcQ/hqdefault.jpg"));
        assertTrue(ThumbnailPolicy.isAllowedThumbnailUrl(
                "https://i.ytimg.com:443/vi/dQw4w9WgXcQ/hqdefault.jpg"));
    }

    @Test
    public void rejectsHttpLookalikesUserInfoPortsAndOtherHosts() {
        String[] rejected = {
                null,
                "",
                "http://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
                "https://i.ytimg.com.evil.example/vi/dQw4w9WgXcQ/hqdefault.jpg",
                "https://evil.example/vi/dQw4w9WgXcQ/hqdefault.jpg",
                "https://i.ytimg.com@evil.example/vi/dQw4w9WgXcQ/hqdefault.jpg",
                "https://user@i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
                "https://i.ytimg.com:8443/vi/dQw4w9WgXcQ/hqdefault.jpg",
                "https://i.ytimg.com./vi/dQw4w9WgXcQ/hqdefault.jpg",
                "https://i.ytimg.com",
                "javascript://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"
        };
        for (String url : rejected) {
            assertFalse(String.valueOf(url), ThumbnailPolicy.isAllowedThumbnailUrl(url));
        }
    }

    @Test
    public void validatesEveryRedirectHopAgainstTheAllowlist() {
        String current = "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg";
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/other.jpg",
                ThumbnailPolicy.resolveRedirect(current, "/vi/dQw4w9WgXcQ/other.jpg"));
        assertEquals("https://img.youtube.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
                ThumbnailPolicy.resolveRedirect(
                        current, "//img.youtube.com/vi/dQw4w9WgXcQ/hqdefault.jpg"));
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/final.jpg",
                ThumbnailPolicy.resolveRedirect(
                        current, "https://i.ytimg.com/vi/dQw4w9WgXcQ/final.jpg"));
        assertNull(ThumbnailPolicy.resolveRedirect(
                current, "https://evil.example/vi/dQw4w9WgXcQ/final.jpg"));
        assertNull(ThumbnailPolicy.resolveRedirect(current, "http://i.ytimg.com/x.jpg"));
        assertNull(ThumbnailPolicy.resolveRedirect(
                current, "https://i.ytimg.com@evil.example/x.jpg"));
        assertNull(ThumbnailPolicy.resolveRedirect(current, "//evil.example/x.jpg"));
        assertNull(ThumbnailPolicy.resolveRedirect(current, null));
        assertNull(ThumbnailPolicy.resolveRedirect(current, ""));
        assertNull(ThumbnailPolicy.resolveRedirect("https://evil.example/x.jpg", "/x.jpg"));
    }
}
