package com.belacca.storylink;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java YouTube link parser and normalizer. It never performs network I/O.
 */
public final class YoutubeLink {
    public static final String MSG_EMPTY = "Paste a single YouTube video link first.";
    public static final String MSG_NO_LINK =
            "No YouTube video link found. Paste one watch, youtu.be, or Shorts link.";
    public static final String MSG_MULTIPLE =
            "Multiple different YouTube videos were found. Paste a single video link.";
    public static final String MSG_INVALID =
            "Paste a single YouTube video link: a watch link, youtu.be link, or Shorts link. "
                    + "Channels and playlists are not supported.";
    public static final String MSG_BAD_TIME =
            "The start time in that link is not valid. Use seconds or a duration like 1m35s, "
                    + "or remove the timestamp.";

    private static final Pattern URL_PATTERN =
            Pattern.compile("(?i)https?://[^\\s<>\"']+");
    private static final Pattern VIDEO_ID_PATTERN =
            Pattern.compile("[A-Za-z0-9_-]{11}");
    private static final Pattern SHORT_PATH_PATTERN =
            Pattern.compile("^/([A-Za-z0-9_-]{11})/?$");
    private static final Pattern SHORTS_PATH_PATTERN =
            Pattern.compile("^/shorts/([A-Za-z0-9_-]{11})/?$");
    private static final Pattern SECONDS_PATTERN = Pattern.compile("^[0-9]+$");
    private static final Pattern DURATION_PATTERN = Pattern.compile(
            "^(?:([0-9]+)h)?(?:([0-9]+)m)?(?:([0-9]+)s)?$", Pattern.CASE_INSENSITIVE);
    private static final long MAX_START_SECONDS = 24L * 60L * 60L;
    private static final int MAX_TIMESTAMP_TEXT_LENGTH = 32;

    public final String videoId;
    public final boolean shorts;
    public final String watchUrl;
    public final String destinationUrl;
    public final long startSeconds;

    private YoutubeLink(String videoId, boolean shorts, long startSeconds) {
        this.videoId = videoId;
        this.shorts = shorts;
        this.startSeconds = startSeconds;
        this.watchUrl = "https://www.youtube.com/watch?v=" + videoId;
        String base = shorts
                ? "https://www.youtube.com/shorts/" + videoId
                : watchUrl;
        if (startSeconds >= 0) {
            this.destinationUrl = base + (shorts ? "?" : "&") + "t=" + startSeconds + "s";
        } else {
            this.destinationUrl = base;
        }
    }

    public static YoutubeLink parse(String input) throws InvalidLinkException {
        if (input == null || input.trim().isEmpty()) {
            throw new InvalidLinkException(MSG_EMPTY);
        }

        Matcher matcher = URL_PATTERN.matcher(input);
        Map<String, YoutubeLink> linksById = new LinkedHashMap<>();
        InvalidLinkException firstInvalidYoutubeLink = null;
        boolean sawYoutubeHost = false;

        while (matcher.find()) {
            String token = trimTrailingPunctuation(matcher.group());
            if (token.isEmpty()) {
                continue;
            }
            HostKind kind = classifyHost(token);
            if (kind == HostKind.NOT_YOUTUBE) {
                continue;
            }
            sawYoutubeHost = true;
            if (kind == HostKind.INVALID_YOUTUBE_HOST) {
                if (firstInvalidYoutubeLink == null) {
                    firstInvalidYoutubeLink = new InvalidLinkException(MSG_INVALID);
                }
                continue;
            }
            try {
                YoutubeLink link = parseCandidate(token);
                YoutubeLink existing = linksById.get(link.videoId);
                if (existing == null) {
                    linksById.put(link.videoId, link);
                } else if (linksById.size() > 1) {
                    throw new InvalidLinkException(MSG_MULTIPLE);
                }
            } catch (InvalidLinkException e) {
                if (MSG_MULTIPLE.equals(e.getMessage())) {
                    throw e;
                }
                if (firstInvalidYoutubeLink == null) {
                    firstInvalidYoutubeLink = e;
                }
            }
            if (linksById.size() > 1) {
                throw new InvalidLinkException(MSG_MULTIPLE);
            }
        }

        if (linksById.isEmpty()) {
            if (sawYoutubeHost && firstInvalidYoutubeLink != null) {
                throw firstInvalidYoutubeLink;
            }
            throw new InvalidLinkException(MSG_NO_LINK);
        }
        return linksById.values().iterator().next();
    }

    private enum HostKind {
        NOT_YOUTUBE,
        INVALID_YOUTUBE_HOST,
        SHORT_HOST,
        YOUTUBE_HOST
    }

    private static HostKind classifyHost(String token) {
        URI uri;
        try {
            uri = new URI(token);
        } catch (URISyntaxException e) {
            return looksLikeMalformedYoutubeUrl(token)
                    ? HostKind.INVALID_YOUTUBE_HOST : HostKind.NOT_YOUTUBE;
        }
        String host = uri.getHost();
        if (host == null) {
            return HostKind.NOT_YOUTUBE;
        }
        String lower = host.toLowerCase(Locale.ROOT);
        if (lower.equals("youtu.be") || lower.equals("www.youtu.be")) {
            return HostKind.SHORT_HOST;
        }
        if (lower.equals("youtube.com")
                || lower.equals("www.youtube.com")
                || lower.equals("m.youtube.com")) {
            return HostKind.YOUTUBE_HOST;
        }
        // Catch obvious lookalike-host attempts involving YouTube names so the user
        // receives an actionable unsupported-link message.
        if (lower.contains("youtube") || lower.contains("youtu.be")) {
            return HostKind.INVALID_YOUTUBE_HOST;
        }
        return HostKind.NOT_YOUTUBE;
    }

    private static boolean looksLikeMalformedYoutubeUrl(String token) {
        String lower = token.toLowerCase(Locale.ROOT);
        int schemeEnd = lower.indexOf("://");
        if (schemeEnd < 0) {
            return false;
        }
        String rest = lower.substring(schemeEnd + 3);
        int end = rest.length();
        for (int i = 0; i < rest.length(); i++) {
            char c = rest.charAt(i);
            if (c == '/' || c == ':' || c == '?' || c == '#') {
                end = i;
                break;
            }
        }
        String authority = rest.substring(0, end);
        return authority.equals("youtube.com")
                || authority.equals("www.youtube.com")
                || authority.equals("m.youtube.com")
                || authority.equals("youtu.be")
                || authority.equals("www.youtu.be");
    }

    private static YoutubeLink parseCandidate(String token) throws InvalidLinkException {
        URI uri;
        try {
            uri = new URI(token);
        } catch (URISyntaxException e) {
            throw new InvalidLinkException(MSG_INVALID);
        }

        String scheme = uri.getScheme();
        if (scheme == null) {
            throw new InvalidLinkException(MSG_INVALID);
        }
        String lowerScheme = scheme.toLowerCase(Locale.ROOT);
        if (!lowerScheme.equals("https") && !lowerScheme.equals("http")) {
            throw new InvalidLinkException(MSG_INVALID);
        }
        if (uri.getRawUserInfo() != null) {
            throw new InvalidLinkException(MSG_INVALID);
        }
        int port = uri.getPort();
        if (port != -1) {
            boolean standard = (lowerScheme.equals("https") && port == 443)
                    || (lowerScheme.equals("http") && port == 80);
            if (!standard) {
                throw new InvalidLinkException(MSG_INVALID);
            }
        }

        String host = uri.getHost();
        if (host == null) {
            throw new InvalidLinkException(MSG_INVALID);
        }
        String lowerHost = host.toLowerCase(Locale.ROOT);
        String rawPath = uri.getRawPath();
        if (rawPath == null || rawPath.isEmpty()) {
            throw new InvalidLinkException(MSG_INVALID);
        }

        QueryParams query = parseQuery(uri.getRawQuery());
        Long queryTimestamp = null;
        if (query.hasT) {
            queryTimestamp = parseTimestamp(query.t);
        }
        if (query.hasStart) {
            long startValue = parseTimestamp(query.start);
            if (queryTimestamp == null) {
                queryTimestamp = startValue;
            }
        }

        Long fragmentTimestamp = null;
        String fragment = uri.getFragment();
        if (fragment != null && fragment.startsWith("t=")) {
            fragmentTimestamp = parseTimestamp(fragment.substring(2));
        }
        long startSeconds = queryTimestamp != null
                ? queryTimestamp
                : (fragmentTimestamp != null ? fragmentTimestamp : -1L);

        if (lowerHost.equals("youtu.be") || lowerHost.equals("www.youtu.be")) {
            Matcher m = SHORT_PATH_PATTERN.matcher(rawPath);
            if (!m.matches()) {
                throw new InvalidLinkException(MSG_INVALID);
            }
            return new YoutubeLink(m.group(1), false, startSeconds);
        }

        if (!lowerHost.equals("youtube.com")
                && !lowerHost.equals("www.youtube.com")
                && !lowerHost.equals("m.youtube.com")) {
            throw new InvalidLinkException(MSG_INVALID);
        }

        if (rawPath.equals("/watch")) {
            if (query.videoIds.isEmpty()) {
                throw new InvalidLinkException(MSG_INVALID);
            }
            String videoId = null;
            for (String candidate : query.videoIds) {
                if (!VIDEO_ID_PATTERN.matcher(candidate).matches()) {
                    throw new InvalidLinkException(MSG_INVALID);
                }
                if (videoId == null) {
                    videoId = candidate;
                } else if (!videoId.equals(candidate)) {
                    throw new InvalidLinkException(MSG_MULTIPLE);
                }
            }
            return new YoutubeLink(videoId, false, startSeconds);
        }

        Matcher shortsMatcher = SHORTS_PATH_PATTERN.matcher(rawPath);
        if (shortsMatcher.matches()) {
            return new YoutubeLink(shortsMatcher.group(1), true, startSeconds);
        }

        throw new InvalidLinkException(MSG_INVALID);
    }

    private static QueryParams parseQuery(String rawQuery) throws InvalidLinkException {
        QueryParams params = new QueryParams();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return params;
        }
        String[] pairs = rawQuery.split("&", -1);
        for (String pair : pairs) {
            if (pair.isEmpty()) {
                continue;
            }
            int eq = pair.indexOf('=');
            String rawName = eq >= 0 ? pair.substring(0, eq) : pair;
            String rawValue = eq >= 0 ? pair.substring(eq + 1) : "";
            String name;
            String value;
            try {
                name = URLDecoder.decode(rawName, StandardCharsets.UTF_8.name());
                value = URLDecoder.decode(rawValue, StandardCharsets.UTF_8.name());
            } catch (IllegalArgumentException | java.io.UnsupportedEncodingException e) {
                throw new InvalidLinkException(MSG_INVALID);
            }
            if (name.equals("v")) {
                params.videoIds.add(value);
            } else if (name.equals("t")) {
                if (!params.hasT) {
                    params.hasT = true;
                    params.t = value;
                }
            } else if (name.equals("start")) {
                if (!params.hasStart) {
                    params.hasStart = true;
                    params.start = value;
                }
            }
        }
        return params;
    }

    private static long parseTimestamp(String raw) throws InvalidLinkException {
        if (raw == null) {
            throw new InvalidLinkException(MSG_BAD_TIME);
        }
        String value = raw;
        if (value.isEmpty() || value.length() > MAX_TIMESTAMP_TEXT_LENGTH) {
            throw new InvalidLinkException(MSG_BAD_TIME);
        }
        if (SECONDS_PATTERN.matcher(value).matches()) {
            long seconds = parseComponent(value);
            if (seconds > MAX_START_SECONDS) {
                throw new InvalidLinkException(MSG_BAD_TIME);
            }
            return seconds;
        }
        Matcher m = DURATION_PATTERN.matcher(value);
        if (!m.matches()) {
            throw new InvalidLinkException(MSG_BAD_TIME);
        }
        String hours = m.group(1);
        String minutes = m.group(2);
        String seconds = m.group(3);
        if (hours == null && minutes == null && seconds == null) {
            throw new InvalidLinkException(MSG_BAD_TIME);
        }
        long total = 0L;
        if (hours != null) {
            total = addBounded(total, parseComponent(hours), 3600L);
        }
        if (minutes != null) {
            total = addBounded(total, parseComponent(minutes), 60L);
        }
        if (seconds != null) {
            total = addBounded(total, parseComponent(seconds), 1L);
        }
        if (total > MAX_START_SECONDS) {
            throw new InvalidLinkException(MSG_BAD_TIME);
        }
        return total;
    }

    private static long parseComponent(String digits) throws InvalidLinkException {
        if (digits == null || digits.isEmpty() || digits.length() > MAX_TIMESTAMP_TEXT_LENGTH) {
            throw new InvalidLinkException(MSG_BAD_TIME);
        }
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException e) {
            throw new InvalidLinkException(MSG_BAD_TIME);
        }
    }

    private static long addBounded(long total, long value, long multiplier)
            throws InvalidLinkException {
        if (value > (MAX_START_SECONDS - total) / multiplier) {
            throw new InvalidLinkException(MSG_BAD_TIME);
        }
        return total + value * multiplier;
    }

    private static String trimTrailingPunctuation(String token) {
        int end = token.length();
        while (end > 0) {
            char c = token.charAt(end - 1);
            if (c == '.' || c == ',' || c == ';' || c == ':' || c == '!'
                    || c == '?' || c == ')' || c == ']' || c == '}') {
                end--;
            } else {
                break;
            }
        }
        return token.substring(0, end);
    }

    private static final class QueryParams {
        final List<String> videoIds = new ArrayList<>();
        boolean hasT;
        String t;
        boolean hasStart;
        String start;
    }

    public static final class InvalidLinkException extends Exception {
        public InvalidLinkException(String message) {
            super(message);
        }
    }
}
