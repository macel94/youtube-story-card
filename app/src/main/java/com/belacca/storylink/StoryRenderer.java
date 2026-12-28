package com.belacca.storylink;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;

/**
 * Renders the single 1080x1920 Story card used for both preview and export.
 */
public final class StoryRenderer {
    private StoryRenderer() {
    }

    public static Bitmap render(Bitmap thumbnail, String title, String channel) {
        Bitmap output = Bitmap.createBitmap(
                StoryLayout.WIDTH, StoryLayout.HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output);
        canvas.drawColor(StoryLayout.BACKGROUND_COLOR);

        int[] thumbRect = StoryLayout.containRect(
                thumbnail.getWidth(), thumbnail.getHeight(),
                StoryLayout.THUMB_LEFT, StoryLayout.THUMB_TOP,
                StoryLayout.THUMB_RIGHT, StoryLayout.THUMB_BOTTOM);
        if (thumbRect != null) {
            Paint imagePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            Rect src = new Rect(0, 0, thumbnail.getWidth(), thumbnail.getHeight());
            Rect dst = new Rect(thumbRect[0], thumbRect[1], thumbRect[2], thumbRect[3]);
            canvas.drawBitmap(thumbnail, src, dst, imagePaint);
        }

        int textWidth = StoryLayout.textWidth();
        TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        titlePaint.setColor(StoryLayout.TITLE_COLOR);
        titlePaint.setTextSize(62f);
        titlePaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        titlePaint.setSubpixelText(true);

        StaticLayout titleLayout = StaticLayout.Builder
                .obtain(title, 0, title.length(), titlePaint, textWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .setLineSpacing(0f, 1.08f)
                .setMaxLines(StoryLayout.TITLE_MAX_LINES)
                .setEllipsizedWidth(textWidth)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build();

        canvas.save();
        canvas.translate(StoryLayout.TEXT_LEFT, StoryLayout.TITLE_TOP);
        titleLayout.draw(canvas);
        canvas.restore();

        TextPaint channelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        channelPaint.setColor(StoryLayout.CHANNEL_COLOR);
        channelPaint.setTextSize(44f);
        channelPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        channelPaint.setSubpixelText(true);

        StaticLayout channelLayout = StaticLayout.Builder
                .obtain(channel, 0, channel.length(), channelPaint, textWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .setMaxLines(1)
                .setEllipsizedWidth(textWidth)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build();

        int channelTop = StoryLayout.TITLE_TOP + titleLayout.getHeight() + StoryLayout.CHANNEL_GAP;
        canvas.save();
        canvas.translate(StoryLayout.TEXT_LEFT, channelTop);
        channelLayout.draw(canvas);
        canvas.restore();

        return output;
    }
}
