package com.msku.ceng.docaudio.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.msku.ceng.docaudio.R;

/** Row of bars that grow with the loudness of the voice while dictating. */
public class WaveformView extends View {

    // Bar heights in dp at full loudness, as drawn in the design.
    private static final int[] BARS = {8, 16, 24, 14, 28, 18, 10, 20, 12};
    private static final int BAR_WIDTH = 4;
    private static final int BAR_GAP = 3;
    private static final int BAR_RADIUS = 2;
    private static final float QUIET = 0.25f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float level = QUIET;

    public WaveformView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        paint.setColor(ContextCompat.getColor(context, R.color.brand_primary));
    }

    /** @param loudness 0 (silent) to 1 (loud) */
    public void setLoudness(float loudness) {
        level = QUIET + (1 - QUIET) * Math.max(0, Math.min(1, loudness));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float dp = getResources().getDisplayMetrics().density;
        float middle = getHeight() / 2f;
        for (int i = 0; i < BARS.length; i++) {
            float left = i * (BAR_WIDTH + BAR_GAP) * dp;
            float half = BARS[i] * level * dp / 2;
            canvas.drawRoundRect(left, middle - half, left + BAR_WIDTH * dp, middle + half,
                    BAR_RADIUS * dp, BAR_RADIUS * dp, paint);
        }
    }
}
