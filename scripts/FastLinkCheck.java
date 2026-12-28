package com.belacca.storylink;

/**
 * Plain-Java acceptance checks for the production YouTube link parser.
 * Kept free of Android, JUnit, Gradle, and network dependencies.
 */
public final class FastLinkCheck {
    private static final String ID = "dQw4w9WgXcQ";
    private static final String WATCH = "https://www.youtube.com/watch?v=" + ID;
    private static int checks;

    private FastLinkCheck() {
    }

    public static void main(String[] args) {
        try {
            run();
        } catch (Throwable t) {
            System.err.println("check-fast FAILED: " + t.getMessage());
            t.printStackTrace(System.err);
            System.exit(1);
        }
        System.out.println("check-fast: " + checks + " assertions passed");
    }

    private static void run() {
        acceptedWatchVariants();
        acceptedShortAndShortsVariants();
        sharedTextAndTracking();
        timestamps();
        rejectedLinks();
        rejectedTimestamps();
        staleToken();
    }

    private static void acceptedWatchVariants() {
        String[] inputs = {
                WATCH,
                "https://youtube.com/watch?v=" + ID,
                "https://m.youtube.com/watch?v=" + ID,
                "http://www.youtube.com/watch?v=" + ID,
                "HTTPS://WWW.YOUTUBE.COM/watch?v=" + ID
        };
        for (String input : inputs) {
            YoutubeLink link = parseOk(input);
            equal("watch id", ID, link.videoId);
            equal("watch canonical", WATCH, link.watchUrl);
            equal("watch destination", WATCH, link.destinationUrl);
            check("watch is not shorts", !link.shorts);
        }
    }

    private static void acceptedShortAndShortsVariants() {
        YoutubeLink shortLink = parseOk("https://youtu.be/" + ID + "?si=tracking");
        equal("short id", ID, shortLink.videoId);
        equal("short destination", WATCH, shortLink.destinationUrl);

        YoutubeLink shorts = parseOk("https://www.youtube.com/shorts/" + ID);
        equal("shorts id", ID, shorts.videoId);
        check("shorts flag", shorts.shorts);
        equal("shorts watch url", WATCH, shorts.watchUrl);
        equal("shorts destination", "https://www.youtube.com/shorts/" + ID,
                shorts.destinationUrl);

        YoutubeLink mobileShorts = parseOk("https://m.youtube.com/shorts/" + ID + "/?si=abc");
        equal("mobile shorts destination",
                "https://www.youtube.com/shorts/" + ID, mobileShorts.destinationUrl);
    }

    private static void sharedTextAndTracking() {
        YoutubeLink shared = parseOk(
                "Watch this clip: (https://www.youtube.com/watch?feature=share&v=" + ID
                        + "&si=tracking&list=PL123&utm_source=test), enjoy!");
        equal("shared text destination", WATCH, shared.destinationUrl);

        YoutubeLink duplicate = parseOk("https://youtu.be/" + ID + " and " + WATCH);
        equal("duplicate same id", ID, duplicate.videoId);

        YoutubeLink caseSensitive = parseOk("https://www.youtube.com/watch?v=aB_cD-12E_F");
        equal("case-sensitive id", "aB_cD-12E_F", caseSensitive.videoId);
    }

    private static void timestamps() {
        expectDestination(WATCH + "&t=95", WATCH + "&t=95s");
        expectDestination(WATCH + "&t=1m35s", WATCH + "&t=95s");
        expectDestination(WATCH + "&t=95s", WATCH + "&t=95s");
        expectDestination(WATCH + "&start=95", WATCH + "&t=95s");
        expectDestination(WATCH + "#t=1m35s", WATCH + "&t=95s");
        expectDestination(WATCH + "&t=1h2m3s", WATCH + "&t=3723s");
        expectDestination(WATCH + "&t=0", WATCH + "&t=0s");
        expectDestination(WATCH + "&t=24h", WATCH + "&t=86400s");
        expectDestination("https://www.youtube.com/shorts/" + ID + "?t=1m35s",
                "https://www.youtube.com/shorts/" + ID + "?t=95s");

        YoutubeLink timed = parseOk("https://youtu.be/" + ID + "?t=1m35s&si=tracking");
        equal("oembed url has no timestamp", WATCH, timed.watchUrl);
        equal("copied url preserves start", WATCH + "&t=95s", timed.destinationUrl);
    }

    private static void rejectedLinks() {
        expectError(YoutubeLink.MSG_EMPTY, "");
        expectError(YoutubeLink.MSG_NO_LINK, "no link here");
        expectError(YoutubeLink.MSG_NO_LINK, "https://example.com/watch?v=" + ID);
        expectError(YoutubeLink.MSG_INVALID,
                "https://www.youtube.com.evil.example/watch?v=" + ID);
        expectError(YoutubeLink.MSG_INVALID,
                "https://notyoutube.com/watch?v=" + ID);
        expectError(YoutubeLink.MSG_INVALID,
                "https://www.youtube.com/watch?v=" + ID + "1");
        expectError(YoutubeLink.MSG_INVALID,
                "https://www.youtube.com/watch?v=short");
        expectError(YoutubeLink.MSG_INVALID,
                "https://www.youtube.com/watch?list=PL123");
        expectError(YoutubeLink.MSG_INVALID,
                "https://www.youtube.com/@channel");
        expectError(YoutubeLink.MSG_INVALID,
                "https://www.youtube.com/playlist?list=PL123");
        expectError(YoutubeLink.MSG_INVALID,
                "https://www.youtube.com/embed/" + ID);
        expectError(YoutubeLink.MSG_INVALID,
                "https://www.youtube.com/shorts/" + ID + "/extra");
        expectError(YoutubeLink.MSG_MULTIPLE,
                "https://youtu.be/" + ID + " https://youtu.be/aaaaaaaaaaa");
        expectError(YoutubeLink.MSG_MULTIPLE,
                "https://www.youtube.com/watch?v=" + ID + "&v=aaaaaaaaaaa");
    }

    private static void rejectedTimestamps() {
        String[] bad = {
                "t=",
                "t=abc",
                "t=-5",
                "t=1.5",
                "t=1m35",
                "t=86401",
                "t=24h1s",
                "t=999999999999999999999",
                "t=999999999999999999999h",
                "t=999999999999999999999999999999999999h",
                "start=nope"
        };
        for (String query : bad) {
            expectError(YoutubeLink.MSG_BAD_TIME, WATCH + "&" + query);
        }
        expectError(YoutubeLink.MSG_BAD_TIME, WATCH + "#t=bad");
        expectError(YoutubeLink.MSG_BAD_TIME, WATCH + "#t=");
    }

    private static void staleToken() {
        RequestGate gate = new RequestGate();
        long first = gate.begin();
        check("first token current", gate.isCurrent(first));
        long second = gate.begin();
        check("old token stale", !gate.isCurrent(first));
        check("new token current", gate.isCurrent(second));
        gate.invalidate();
        check("invalidate clears active token", !gate.isCurrent(second));
    }

    private static void expectDestination(String input, String expected) {
        equal("destination for " + input, expected, parseOk(input).destinationUrl);
    }

    private static void expectError(String expectedMessage, String input) {
        try {
            YoutubeLink.parse(input);
        } catch (YoutubeLink.InvalidLinkException e) {
            equal("error for " + input, expectedMessage, e.getMessage());
            return;
        }
        throw new AssertionError("Expected rejection for: " + input);
    }

    private static YoutubeLink parseOk(String input) {
        try {
            return YoutubeLink.parse(input);
        } catch (YoutubeLink.InvalidLinkException e) {
            throw new AssertionError("Unexpected rejection for " + input + ": " + e.getMessage());
        }
    }

    private static void equal(String label, String expected, String actual) {
        checks++;
        if (!expected.equals(actual)) {
            throw new AssertionError(label + ": expected <" + expected + "> but was <"
                    + actual + ">");
        }
    }

    private static void check(String label, boolean condition) {
        checks++;
        if (!condition) {
            throw new AssertionError(label);
        }
    }
}
