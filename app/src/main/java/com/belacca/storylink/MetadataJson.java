package com.belacca.storylink;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Parses and validates YouTube oEmbed JSON without network or Android framework calls.
 */
public final class MetadataJson {
    private MetadataJson() {
    }

    public static VideoMetadata parse(String json) throws MetadataException {
        if (json == null || json.trim().isEmpty()) {
            throw new MetadataException();
        }
        JSONObject object;
        try {
            object = new JSONObject(json);
        } catch (JSONException e) {
            throw new MetadataException();
        }

        String title = requiredString(object, "title");
        String channel = requiredString(object, "author_name");
        String thumbnailUrl = requiredString(object, "thumbnail_url");
        if (!ThumbnailPolicy.isAllowedThumbnailUrl(thumbnailUrl)) {
            throw new MetadataException();
        }
        return new VideoMetadata(title, channel, thumbnailUrl.trim());
    }

    private static String requiredString(JSONObject object, String key) throws MetadataException {
        Object value = object.opt(key);
        if (!(value instanceof String)) {
            throw new MetadataException();
        }
        String text = ((String) value).trim();
        if (text.isEmpty()) {
            throw new MetadataException();
        }
        return text;
    }

    public static final class VideoMetadata {
        public final String title;
        public final String channel;
        public final String thumbnailUrl;

        VideoMetadata(String title, String channel, String thumbnailUrl) {
            this.title = title;
            this.channel = channel;
            this.thumbnailUrl = thumbnailUrl;
        }
    }

    public static final class MetadataException extends Exception {
        public MetadataException() {
            super("Unusable YouTube oEmbed metadata");
        }
    }
}
