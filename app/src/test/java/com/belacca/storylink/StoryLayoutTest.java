package com.belacca.storylink;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class StoryLayoutTest {
    @Test
    public void outputAndThumbnailBoxMatchStorySpec() {
        assertEquals(1080, StoryLayout.WIDTH);
        assertEquals(1920, StoryLayout.HEIGHT);
        assertTrue(StoryLayout.THUMB_LEFT >= 0);
        assertTrue(StoryLayout.THUMB_TOP >= 0);
        assertTrue(StoryLayout.THUMB_RIGHT <= StoryLayout.WIDTH);
        assertTrue(StoryLayout.THUMB_BOTTOM <= StoryLayout.HEIGHT);
        assertTrue(StoryLayout.THUMB_LEFT < StoryLayout.THUMB_RIGHT);
        assertTrue(StoryLayout.THUMB_TOP < StoryLayout.THUMB_BOTTOM);
        assertTrue(StoryLayout.TEXT_LEFT < StoryLayout.TEXT_RIGHT);
        assertTrue(StoryLayout.textWidth() > 0);
        assertEquals("thumbnail box is horizontally centered",
                StoryLayout.WIDTH - StoryLayout.THUMB_RIGHT, StoryLayout.THUMB_LEFT);
        assertTrue("thumbnail box is enlarged",
                StoryLayout.THUMB_RIGHT - StoryLayout.THUMB_LEFT >= 1000);
    }

    @Test
    public void landscapeThumbnailIsContainedAtOriginalAspectRatio() {
        int[] rect = StoryLayout.containRect(
                1920, 1080,
                StoryLayout.THUMB_LEFT, StoryLayout.THUMB_TOP,
                StoryLayout.THUMB_RIGHT, StoryLayout.THUMB_BOTTOM);
        int boxWidth = StoryLayout.THUMB_RIGHT - StoryLayout.THUMB_LEFT;
        int boxHeight = StoryLayout.THUMB_BOTTOM - StoryLayout.THUMB_TOP;
        assertContained(rect, 1920, 1080, boxWidth, boxHeight);
        assertEquals(StoryLayout.THUMB_LEFT, rect[0]);
        assertEquals(StoryLayout.THUMB_RIGHT, rect[2]);
        assertTrue(Math.abs((rect[1] - StoryLayout.THUMB_TOP)
                - (StoryLayout.THUMB_BOTTOM - rect[3])) <= 1);
    }

    @Test
    public void classicFourByThreeThumbnailIsContainedAtOriginalAspectRatio() {
        int[] rect = StoryLayout.containRect(
                480, 360,
                StoryLayout.THUMB_LEFT, StoryLayout.THUMB_TOP,
                StoryLayout.THUMB_RIGHT, StoryLayout.THUMB_BOTTOM);
        int boxWidth = StoryLayout.THUMB_RIGHT - StoryLayout.THUMB_LEFT;
        int boxHeight = StoryLayout.THUMB_BOTTOM - StoryLayout.THUMB_TOP;
        assertContained(rect, 480, 360, boxWidth, boxHeight);
        assertEquals(boxWidth, rect[2] - rect[0]);
        assertEquals(boxWidth * 3 / 4, rect[3] - rect[1]);
        assertEquals(StoryLayout.THUMB_TOP + (boxHeight - (boxWidth * 3 / 4)) / 2, rect[1]);
    }

    @Test
    public void portraitAndSquareThumbnailsKeepFullImageInsideBox() {
        int boxWidth = StoryLayout.THUMB_RIGHT - StoryLayout.THUMB_LEFT;
        int boxHeight = StoryLayout.THUMB_BOTTOM - StoryLayout.THUMB_TOP;
        int[] portrait = StoryLayout.containRect(
                900, 1600,
                StoryLayout.THUMB_LEFT, StoryLayout.THUMB_TOP,
                StoryLayout.THUMB_RIGHT, StoryLayout.THUMB_BOTTOM);
        assertContained(portrait, 900, 1600, boxWidth, boxHeight);
        assertEquals(StoryLayout.THUMB_TOP, portrait[1]);
        assertEquals(StoryLayout.THUMB_BOTTOM, portrait[3]);
        assertEquals(portrait[0] - StoryLayout.THUMB_LEFT,
                StoryLayout.THUMB_RIGHT - portrait[2]);

        int[] square = StoryLayout.containRect(
                1000, 1000,
                StoryLayout.THUMB_LEFT, StoryLayout.THUMB_TOP,
                StoryLayout.THUMB_RIGHT, StoryLayout.THUMB_BOTTOM);
        assertContained(square, 1000, 1000, boxWidth, boxHeight);
        assertEquals(square[0] - StoryLayout.THUMB_LEFT,
                StoryLayout.THUMB_RIGHT - square[2]);
        assertEquals(square[1] - StoryLayout.THUMB_TOP,
                StoryLayout.THUMB_BOTTOM - square[3]);
    }

    @Test
    public void invalidArgumentsReturnNull() {
        assertNull(StoryLayout.containRect(0, 100, 0, 0, 100, 100));
        assertNull(StoryLayout.containRect(100, -1, 0, 0, 100, 100));
        assertNull(StoryLayout.containRect(100, 100, 50, 0, 50, 100));
        assertNull(StoryLayout.containRect(100, 100, 0, 50, 100, 50));
    }

    @Test
    public void textAndLinkStayInsideTheCardAndBelowTheThumbnail() {
        int approximateMaxTitleHeight = StoryLayout.TITLE_MAX_LINES * 80;
        int approximateChannelHeight = 60;
        int lowestContent = StoryLayout.TITLE_TOP + approximateMaxTitleHeight
                + StoryLayout.CHANNEL_GAP + approximateChannelHeight
                + StoryLayout.LINK_GAP + StoryLayout.LINK_HEIGHT;
        assertTrue("Text and link should stay above the sticker reserve",
                lowestContent <= StoryLayout.STICKER_SAFE_TOP);
        assertTrue("Sticker reserve should be below the thumbnail",
                StoryLayout.STICKER_SAFE_TOP > StoryLayout.THUMB_BOTTOM);
        assertTrue("Sticker reserve should leave space for Instagram controls",
                StoryLayout.HEIGHT - StoryLayout.STICKER_SAFE_TOP >= 160);
        assertTrue("Title should start below the thumbnail box",
                StoryLayout.TITLE_TOP >= StoryLayout.THUMB_BOTTOM);
        assertTrue("Link pill should have room for text",
                StoryLayout.LINK_HEIGHT > 0
                        && StoryLayout.textWidth() > 2 * StoryLayout.LINK_HORIZONTAL_PADDING);
        assertTrue("Watermark should be present",
                StoryLayout.WATERMARK_TEXT != null
                        && !StoryLayout.WATERMARK_TEXT.trim().isEmpty());
        assertTrue("Watermark should sit in the bottom-right corner",
                StoryLayout.WATERMARK_RIGHT > StoryLayout.WIDTH / 2
                        && StoryLayout.WATERMARK_RIGHT <= StoryLayout.WIDTH
                        && StoryLayout.WATERMARK_BASELINE <= StoryLayout.HEIGHT
                        && StoryLayout.WATERMARK_BASELINE > StoryLayout.STICKER_SAFE_TOP);
    }

    private static void assertContained(int[] rect, int srcW, int srcH,
            int boxW, int boxH) {
        assertEquals(4, rect.length);
        assertTrue(rect[0] >= StoryLayout.THUMB_LEFT);
        assertTrue(rect[1] >= StoryLayout.THUMB_TOP);
        assertTrue(rect[2] <= StoryLayout.THUMB_RIGHT);
        assertTrue(rect[3] <= StoryLayout.THUMB_BOTTOM);
        assertTrue(rect[2] > rect[0]);
        assertTrue(rect[3] > rect[1]);
        double srcAspect = (double) srcW / srcH;
        double dstAspect = (double) (rect[2] - rect[0]) / (rect[3] - rect[1]);
        assertEquals(srcAspect, dstAspect, 0.02);
        boolean fillsWidth = (rect[2] - rect[0]) == boxW;
        boolean fillsHeight = (rect[3] - rect[1]) == boxH;
        assertTrue(fillsWidth || fillsHeight);
    }
}
