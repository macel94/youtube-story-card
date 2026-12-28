package com.belacca.storylink;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class YoutubeLinkTest {
    private static final String ID = "dQw4w9WgXcQ";
    private static final String WATCH = "https://www.youtube.com/watch?v=" + ID;

    @Test
    public void acceptsWatchBareMobileAndHttpHostsAndNormalizesToHttpsWatch() throws Exception {
        String[] inputs = {
                WATCH,
                "https://youtube.com/watch?v=" + ID,
                "https://m.youtube.com/watch?v=" + ID,
                "http://www.youtube.com/watch?v=" + ID,
                "HTTPS://WWW.YOUTUBE.COM/watch?v=" + ID
        };
        for (String input : inputs) {
            YoutubeLink link = YoutubeLink.parse(input);
            assertEquals(ID, link.videoId);
            assertFalse(link.shorts);
            assertEquals("https://www.youtube.com/watch?v=" + ID, link.watchUrl);
            assertEquals("https://www.youtube.com/watch?v=" + ID, link.destinationUrl);
        }
    }

    @Test
    public void acceptsShortLinksAndShortsAndUsesAppropriateDestination() throws Exception {
        YoutubeLink shortLink = YoutubeLink.parse("https://youtu.be/" + ID + "?si=tracking");
        assertEquals(ID, shortLink.videoId);
        assertFalse(shortLink.shorts);
        assertEquals(WATCH, shortLink.destinationUrl);

        YoutubeLink shorts = YoutubeLink.parse("https://www.youtube.com/shorts/" + ID);
        assertEquals(ID, shorts.videoId);
        assertTrue(shorts.shorts);
        assertEquals(WATCH, shorts.watchUrl);
        assertEquals("https://www.youtube.com/shorts/" + ID, shorts.destinationUrl);

        YoutubeLink mobileShorts = YoutubeLink.parse(
                "https://m.youtube.com/shorts/" + ID + "/?si=abc");
        assertTrue(mobileShorts.shorts);
        assertEquals("https://www.youtube.com/shorts/" + ID, mobileShorts.destinationUrl);
    }

    @Test
    public void preservesCaseSensitiveIdsWithUnderscoreAndDash() throws Exception {
        String id = "aB_cD-12E_F";
        YoutubeLink link = YoutubeLink.parse("https://www.youtube.com/watch?v=" + id);
        assertEquals(id, link.videoId);
        assertEquals("https://www.youtube.com/watch?v=" + id, link.destinationUrl);
    }

    @Test
    public void ignoresUnrelatedQueryParametersAndTrackingTokens() throws Exception {
        YoutubeLink link = YoutubeLink.parse(
                "https://www.youtube.com/watch?feature=share&v=" + ID
                        + "&si=tracking&list=PL123&index=4&utm_source=test");
        assertEquals(WATCH, link.destinationUrl);
        assertFalse(link.destinationUrl.contains("si="));
        assertFalse(link.destinationUrl.contains("utm"));
        assertFalse(link.destinationUrl.contains("list="));
    }

    @Test
    public void extractsLinkFromSharedParagraphAndTrimsPunctuation() throws Exception {
        String shared = "Watch this! (https://youtu.be/" + ID + "?si=abc), it is great.";
        YoutubeLink link = YoutubeLink.parse(shared);
        assertEquals(ID, link.videoId);
        assertEquals(WATCH, link.destinationUrl);
    }

    @Test
    public void acceptsDuplicateSameVideoLinksButRejectsDifferentVideos() throws Exception {
        YoutubeLink duplicate = YoutubeLink.parse(
                "https://youtu.be/" + ID + " and " + WATCH);
        assertEquals(ID, duplicate.videoId);

        YoutubeLink.InvalidLinkException e = assertThrows(
                YoutubeLink.InvalidLinkException.class,
                () -> YoutubeLink.parse(
                        "https://youtu.be/" + ID + " https://youtu.be/aaaaaaaaaaa"));
        assertEquals(YoutubeLink.MSG_MULTIPLE, e.getMessage());
    }

    @Test
    public void rejectsEmptyNoLinkUnsupportedAndLookalikeLinks() {
        assertMessage(YoutubeLink.MSG_EMPTY, "");
        assertMessage(YoutubeLink.MSG_EMPTY, "   ");
        assertMessage(YoutubeLink.MSG_NO_LINK, "no link here");
        assertMessage(YoutubeLink.MSG_NO_LINK, "https://example.com/watch?v=" + ID);
        assertMessage(YoutubeLink.MSG_INVALID, "https://youtube.com.evil.example/watch?v=" + ID);
        assertMessage(YoutubeLink.MSG_INVALID, "https://notyoutube.com/watch?v=" + ID);
        assertMessage(YoutubeLink.MSG_INVALID, "https://www.youtube.com/watch?v=" + ID + "1");
        assertMessage(YoutubeLink.MSG_INVALID, "https://www.youtube.com/watch?v=short");
        assertMessage(YoutubeLink.MSG_INVALID, "https://www.youtube.com/watch?v=" + ID.replace('Q', '!'));
        assertMessage(YoutubeLink.MSG_INVALID, "https://www.youtube.com/watch?list=PL123");
        assertMessage(YoutubeLink.MSG_INVALID, "https://www.youtube.com/@channel");
        assertMessage(YoutubeLink.MSG_INVALID, "https://www.youtube.com/playlist?list=PL123");
        assertMessage(YoutubeLink.MSG_INVALID, "https://www.youtube.com/embed/" + ID);
        assertMessage(YoutubeLink.MSG_INVALID, "https://www.youtube.com/shorts/" + ID + "/extra");
        assertMessage(YoutubeLink.MSG_INVALID, "https://youtu.be/" + ID + "/extra");
        assertMessage(YoutubeLink.MSG_INVALID, "https://www.youtube.com:8443/watch?v=" + ID);
        assertMessage(YoutubeLink.MSG_MULTIPLE,
                "https://www.youtube.com/watch?v=" + ID + "&v=aaaaaaaaaaa");
    }

    @Test
    public void rejectsUserInfoSpoofingAndSpoofedSchemes() {
        assertThrows(YoutubeLink.InvalidLinkException.class,
                () -> YoutubeLink.parse("https://www.youtube.com@evil.example/watch?v=" + ID));
        assertThrows(YoutubeLink.InvalidLinkException.class,
                () -> YoutubeLink.parse("ftp://www.youtube.com/watch?v=" + ID));
        assertThrows(YoutubeLink.InvalidLinkException.class,
                () -> YoutubeLink.parse("javascript://www.youtube.com/watch?v=" + ID));
    }

    @Test
    public void preservesSecondsAndDurationTimestampsInQueryAndFragment() throws Exception {
        assertEquals("https://www.youtube.com/watch?v=" + ID + "&t=95s",
                YoutubeLink.parse(WATCH + "&t=95").destinationUrl);
        assertEquals("https://www.youtube.com/watch?v=" + ID + "&t=95s",
                YoutubeLink.parse(WATCH + "&t=1m35s").destinationUrl);
        assertEquals("https://www.youtube.com/watch?v=" + ID + "&t=95s",
                YoutubeLink.parse(WATCH + "&t=95s").destinationUrl);
        assertEquals("https://www.youtube.com/watch?v=" + ID + "&t=95s",
                YoutubeLink.parse(WATCH + "&start=95").destinationUrl);
        assertEquals("https://www.youtube.com/watch?v=" + ID + "&t=95s",
                YoutubeLink.parse(WATCH + "#t=1m35s").destinationUrl);
        assertEquals("https://www.youtube.com/watch?v=" + ID + "&t=3723s",
                YoutubeLink.parse(WATCH + "&t=1h2m3s").destinationUrl);
        assertEquals("https://www.youtube.com/watch?v=" + ID + "&t=3600s",
                YoutubeLink.parse(WATCH + "&t=1h").destinationUrl);
        assertEquals("https://www.youtube.com/watch?v=" + ID + "&t=0s",
                YoutubeLink.parse(WATCH + "&t=0").destinationUrl);
        assertEquals("https://www.youtube.com/watch?v=" + ID + "&t=86400s",
                YoutubeLink.parse(WATCH + "&t=24h").destinationUrl);
        assertEquals("https://www.youtube.com/shorts/" + ID + "?t=95s",
                YoutubeLink.parse("https://www.youtube.com/shorts/" + ID + "?t=1m35s")
                        .destinationUrl);
        assertEquals(WATCH, YoutubeLink.parse(WATCH + "#unrelated").watchUrl);
    }

    @Test
    public void timestampDoesNotLeakIntoOEmbedWatchUrl() throws Exception {
        YoutubeLink link = YoutubeLink.parse(
                "https://www.youtube.com/shorts/" + ID + "?t=1m35s&si=tracking");
        assertEquals("https://www.youtube.com/watch?v=" + ID, link.watchUrl);
        assertEquals("https://www.youtube.com/shorts/" + ID + "?t=95s", link.destinationUrl);
    }

    @Test
    public void rejectsMalformedAndOverflowingTimestamps() {
        String[] bad = {
                "t=",
                "t=abc",
                "t=-5",
                "t=1.5",
                "t=1m35",
                "t=1h2m3s4",
                "t=86401",
                "t=24h1s",
                "t=999999999999999999999",
                "t=999999999999999999999h",
                "t=999999999999999999999999999999999999h",
                "start=nope",
                "t=1m99999999999999999999s"
        };
        for (String query : bad) {
            assertMessage(YoutubeLink.MSG_BAD_TIME, WATCH + "&" + query);
        }
        assertMessage(YoutubeLink.MSG_BAD_TIME, WATCH + "#t=bad");
        assertMessage(YoutubeLink.MSG_BAD_TIME, WATCH + "#t=");
    }

    @Test
    public void rejectsMalformedPercentEncodingInQuery() {
        assertMessage(YoutubeLink.MSG_INVALID, WATCH + "&t=%ZZ");
    }

    private static void assertMessage(String expected, String input) {
        YoutubeLink.InvalidLinkException e = assertThrows(
                YoutubeLink.InvalidLinkException.class,
                () -> YoutubeLink.parse(input));
        assertEquals(expected, e.getMessage());
    }
}
