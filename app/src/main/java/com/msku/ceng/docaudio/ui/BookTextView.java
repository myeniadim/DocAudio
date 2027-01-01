package com.msku.ceng.docaudio.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatTextView;

/**
 * Shows a whole book inside a ScrollView. A normal TextView draws all of its text when it is shown, which
 * freezes the screen for a long book. This one only draws the part around what can be seen.
 */
public class BookTextView extends AppCompatTextView {

    // What has been drawn, in this view's own coordinates.
    private int drawnTop, drawnBottom;

    public BookTextView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        ((View) getParent()).setOnScrollChangeListener((v, x, y, oldX, oldY) -> drawWhatIsSeen());
    }

    private int seenTop() {
        return ((View) getParent()).getScrollY() - getTop();
    }

    private void drawWhatIsSeen() {
        int top = Math.max(0, seenTop());
        int bottom = Math.min(getHeight(), seenTop() + ((View) getParent()).getHeight());
        if (top < drawnTop || bottom > drawnBottom) invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        // A screen more on both sides, so a short scroll does not have to draw again.
        int screen = ((View) getParent()).getHeight();
        drawnTop = Math.max(0, seenTop() - screen);
        drawnBottom = Math.min(getHeight(), seenTop() + 2 * screen);
        canvas.save();
        canvas.clipRect(0, drawnTop, getWidth(), drawnBottom);
        super.onDraw(canvas);
        canvas.restore();
    }
}
