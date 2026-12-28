package com.belacca.storylink;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Allowlist and redirect validation for YouTube thumbnail image URLs.
 */
public final class ThumbnailPolicy {
    public static final int MAX_REDIRECTS = 3;

    private static final Set<String> ALLOWED_HOSTS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(
                    "i.ytimg.com",
                    "img.youtube.com",
                    "i1.ytimg.com",
                    "i2.ytimg.com",
                    "i3.ytimg.com",
                    "i4.ytimg.com"
            )));

    private ThumbnailPolicy() {
    }

    public static boolean isAllowedThumbnailUrl(String rawUrl) {
        URI uri = parseHttpsUri(rawUrl);
        return uri != null;
    }

    /**
     * Resolves a redirect Location against the current URL and requires the next hop
     * to satisfy the same HTTPS/allowlisted-host rules.
     */
    public static String resolveRedirect(String currentUrl, String location) {
        URI current = parseHttpsUri(currentUrl);
        if (current == null || location == null) {
            return null;
        }
        String trimmed = location.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        URI next;
        try {
            next = current.resolve(new URI(trimmed));
        } catch (URISyntaxException | IllegalArgumentException e) {
            return null;
        }
        if (!isAllowedUri(next)) {
            return null;
        }
        return next.toString();
    }

    private static URI parseHttpsUri(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            return null;
        }
        URI uri;
        try {
            uri = new URI(rawUrl.trim());
        } catch (URISyntaxException | IllegalArgumentException e) {
            return null;
        }
        return isAllowedUri(uri) ? uri : null;
    }

    private static boolean isAllowedUri(URI uri) {
        if (uri == null || uri.isOpaque()) {
            return false;
        }
        String scheme = uri.getScheme();
        if (scheme == null || !scheme.equalsIgnoreCase("https")) {
            return false;
        }
        if (uri.getRawUserInfo() != null) {
            return false;
        }
        int port = uri.getPort();
        if (port != -1 && port != 443) {
            return false;
        }
        String host = uri.getHost();
        if (host == null) {
            return false;
        }
        if (!ALLOWED_HOSTS.contains(host.toLowerCase(Locale.ROOT))) {
            return false;
        }
        String path = uri.getRawPath();
        return path != null && !path.isEmpty();
    }
}
