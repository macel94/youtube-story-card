package com.belacca.storylink;

/**
 * Shared geometry for the 1080x1920 Story card so preview and export are identical.
 */
public final class StoryLayout {
    public static final int WIDTH = 1080;
    public static final int HEIGHT = 1920;

    public static final int THUMB_LEFT = 72;
    public static final int THUMB_TOP = 190;
    public static final int THUMB_RIGHT = 1008;
    public static final int THUMB_BOTTOM = 950;

    public static final int TEXT_LEFT = 92;
    public static final int TEXT_RIGHT = 988;
    public static final int TITLE_TOP = 1010;
    public static final int TITLE_MAX_LINES = 3;
    public static final int CHANNEL_GAP = 28;
    public static final int STICKER_SAFE_TOP = 1420;

    public static final int BACKGROUND_COLOR = 0xFFF2F0EB;
    public static final int TITLE_COLOR = 0xFF1B1B1B;
    public static final int CHANNEL_COLOR = 0xFF55534E;

    private StoryLayout() {
    }

    /**
     * Returns {left, top, right, bottom} for a full, aspect-preserving contain fit,
     * or null when the source dimensions are invalid.
     */
    public static int[] containRect(int srcWidth, int srcHeight,
            int boxLeft, int boxTop, int boxRight, int boxBottom) {
        if (srcWidth <= 0 || srcHeight <= 0) {
            return null;
        }
        int boxWidth = boxRight - boxLeft;
        int boxHeight = boxBottom - boxTop;
        if (boxWidth <= 0 || boxHeight <= 0) {
            return null;
        }
        double scale = Math.min((double) boxWidth / srcWidth, (double) boxHeight / srcHeight);
        int dstWidth = Math.max(1, (int) Math.round(srcWidth * scale));
        int dstHeight = Math.max(1, (int) Math.round(srcHeight * scale));
        if (dstWidth > boxWidth) {
            dstWidth = boxWidth;
        }
        if (dstHeight > boxHeight) {
            dstHeight = boxHeight;
        }
        int left = boxLeft + (boxWidth - dstWidth) / 2;
        int top = boxTop + (boxHeight - dstHeight) / 2;
        return new int[] {left, top, left + dstWidth, top + dstHeight};
    }

    public static int textWidth() {
        return TEXT_RIGHT - TEXT_LEFT;
    }
}
