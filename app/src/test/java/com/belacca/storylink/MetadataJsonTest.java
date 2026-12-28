package com.belacca.storylink;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.junit.Test;

public class MetadataJsonTest {
    @Test
    public void parsesRealShapedOEmbedSuccessFixture() throws Exception {
        MetadataJson.VideoMetadata metadata = MetadataJson.parse(fixture("oembed-success.json"));
        assertEquals("Synthetic Test Video: A Real-Shaped oEmbed Response", metadata.title);
        assertEquals("Synthetic Test Channel", metadata.channel);
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg", metadata.thumbnailUrl);
    }

    @Test
    public void acceptsImgYoutubeComThumbnail() throws Exception {
        MetadataJson.VideoMetadata metadata = MetadataJson.parse(fixture("oembed-img-thumbnail.json"));
        assertEquals("https://img.youtube.com/vi/dQw4w9WgXcQ/hqdefault.jpg", metadata.thumbnailUrl);
    }

    @Test
    public void rejectsMissingBlankAndWrongTypedMetadataFields() {
        assertThrows(MetadataJson.MetadataException.class,
                () -> MetadataJson.parse(fixture("oembed-missing-title.json")));
        assertThrows(MetadataJson.MetadataException.class,
                () -> MetadataJson.parse(fixture("oembed-missing-channel.json")));
        assertThrows(MetadataJson.MetadataException.class,
                () -> MetadataJson.parse(fixture("oembed-missing-thumbnail.json")));
        assertThrows(MetadataJson.MetadataException.class,
                () -> MetadataJson.parse("{\"title\":123,\"author_name\":\"A\","
                        + "\"thumbnail_url\":\"https://i.ytimg.com/vi/x/hq.jpg\"}"));
        assertThrows(MetadataJson.MetadataException.class,
                () -> MetadataJson.parse("{\"title\":\"T\",\"author_name\":\"A\""));
    }

    @Test
    public void rejectsMalformedJsonAndDisallowedThumbnailUrls() {
        assertThrows(MetadataJson.MetadataException.class,
                () -> MetadataJson.parse(fixture("oembed-not-json.txt")));
        assertThrows(MetadataJson.MetadataException.class,
                () -> MetadataJson.parse(fixture("oembed-bad-thumbnail.json")));
        assertThrows(MetadataJson.MetadataException.class,
                () -> MetadataJson.parse(fixture("oembed-http-thumbnail.json")));
        assertThrows(MetadataJson.MetadataException.class,
                () -> MetadataJson.parse(null));
        assertThrows(MetadataJson.MetadataException.class,
                () -> MetadataJson.parse(""));
    }

    private static String fixture(String name) throws Exception {
        try (InputStream in = MetadataJsonTest.class.getResourceAsStream("/fixtures/" + name)) {
            if (in == null) {
                throw new AssertionError("Missing fixture " + name);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
