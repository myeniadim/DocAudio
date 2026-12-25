package com.msku.ceng.docaudio.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.data.Idea;
import com.msku.ceng.docaudio.util.MindMap;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws a mind map that fits the width of the screen: the book on top, its main ideas along a line on
 * the left and the ideas under them on the right. It places the boxes itself, so it grows only downwards.
 */
public class MindMapView extends ViewGroup {

    public interface Listener {
        void onIdeaClicked(Idea idea);
    }

    // The colours of the main ideas, in turn.
    private static final int[] COLORS = {R.color.note_text_container, R.color.note_vocab_container,
            R.color.note_question_container, R.color.mark_highlight};

    /** The boxes of one main idea. */
    private static class Row {
        TextView idea;
        final List<TextView> children = new ArrayList<>();
    }

    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final List<Row> rows = new ArrayList<>();
    private TextView book;

    public MindMapView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        int ink = ContextCompat.getColor(context, R.color.border_default);
        linePaint.setColor(ink);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(dp(2));
        shadowPaint.setColor(ink);
        setWillNotDraw(false);
    }

    /** The background of a box in the colour of a main idea. */
    public static Drawable box(Context context, int branch) {
        return coloredBox(context, COLORS[branch % COLORS.length]);
    }

    private static Drawable coloredBox(Context context, @ColorRes int color) {
        GradientDrawable box = (GradientDrawable) ContextCompat.getDrawable(context, R.drawable.bg_input).mutate();
        box.setColor(ContextCompat.getColor(context, color));
        return box;
    }

    public void show(String bookTitle, List<MindMap.Branch> branches, Listener listener) {
        removeAllViews();
        rows.clear();
        book = addBox(bookTitle, 20, coloredBox(getContext(), R.color.brand_primary));
        book.setTypeface(ResourcesCompat.getFont(getContext(), R.font.fraunces_family), Typeface.BOLD);
        for (int i = 0; i < branches.size(); i++) {
            MindMap.Branch branch = branches.get(i);
            Row row = new Row();
            row.idea = addIdea(branch.idea, 15, i, listener);
            for (Idea child : branch.children) row.children.add(addIdea(child, 13, i, listener));
            rows.add(row);
        }
    }

    private TextView addIdea(Idea idea, int textSize, int branch, Listener listener) {
        TextView view = addBox(idea.text, textSize, box(getContext(), branch));
        if (idea.hasSentence()) {
            // Shows that the idea can be listened to.
            Drawable play = ContextCompat.getDrawable(getContext(), R.drawable.ic_play_outline).mutate();
            play.setBounds(0, 0, dp(12), dp(12));
            view.setCompoundDrawablesRelative(null, null, play, null);
            view.setCompoundDrawablePadding(dp(6));
        }
        view.setForeground(ContextCompat.getDrawable(getContext(), selectableBackground()));
        view.setOnClickListener(v -> listener.onIdeaClicked(idea));
        return view;
    }

    private int selectableBackground() {
        TypedValue value = new TypedValue();
        getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
        return value.resourceId;
    }

    private TextView addBox(String text, int textSize, Drawable background) {
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setTextSize(textSize);
        view.setTextColor(ContextCompat.getColor(getContext(), R.color.text_primary));
        view.setTypeface(view.getTypeface(), Typeface.BOLD);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setBackground(background);
        view.setPadding(dp(10), dp(9), dp(10), dp(9));
        view.setMinHeight(dp(40));
        addView(view);
        return view;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(width, resolveSize(arrange(width, false), heightSpec));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        arrange(right - left, true);
    }

    // Measures the boxes and, when asked, puts them in place. Returns the height of the whole map.
    private int arrange(int width, boolean place) {
        if (book == null) return 0;
        int right = width - dp(16);
        measureBox(book, right - dp(16));
        if (place) placeBox(book, dp(16), dp(16));
        int y = dp(16) + book.getMeasuredHeight() + dp(24);

        int ideaLeft = dp(44);
        int gap = dp(28);
        int ideaWidth = Math.round((right - ideaLeft - gap) * 0.42f);
        int childLeft = ideaLeft + ideaWidth + gap;
        for (Row row : rows) {
            // An idea with nothing under it has the whole line to itself.
            measureBox(row.idea, row.children.isEmpty() ? right - ideaLeft : ideaWidth);
            int childrenHeight = 0;
            for (TextView child : row.children) {
                measureBox(child, right - childLeft);
                childrenHeight += child.getMeasuredHeight() + (childrenHeight > 0 ? dp(10) : 0);
            }
            int height = Math.max(row.idea.getMeasuredHeight(), childrenHeight);
            if (place) {
                placeBox(row.idea, ideaLeft, y + (height - row.idea.getMeasuredHeight()) / 2);
                int childTop = y + (height - childrenHeight) / 2;
                for (TextView child : row.children) {
                    placeBox(child, childLeft, childTop);
                    childTop += child.getMeasuredHeight() + dp(10);
                }
            }
            y += height + dp(24);
        }
        return y;
    }

    private void measureBox(View box, int width) {
        box.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
    }

    private void placeBox(View box, int left, int top) {
        box.layout(left, top, left + box.getMeasuredWidth(), top + box.getMeasuredHeight());
    }

    // The lines and the offset shadows lie behind the boxes.
    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (book == null) return;
        float trunk = dp(29);
        for (Row row : rows) {
            float middle = middle(row.idea);
            canvas.drawLine(trunk, middle, row.idea.getLeft(), middle, linePaint);
            for (TextView child : row.children) {
                float bend = (row.idea.getRight() + child.getLeft()) / 2f;
                path.rewind();
                path.moveTo(row.idea.getRight(), middle);
                path.cubicTo(bend, middle, bend, middle(child), child.getLeft(), middle(child));
                canvas.drawPath(path, linePaint);
            }
            drawShadow(canvas, row.idea);
        }
        if (!rows.isEmpty()) {
            canvas.drawLine(trunk, book.getBottom(), trunk, middle(rows.get(rows.size() - 1).idea) + dp(1), linePaint);
        }
        drawShadow(canvas, book);
    }

    private void drawShadow(Canvas canvas, View box) {
        float offset = dp(3);
        canvas.drawRoundRect(box.getLeft() + offset, box.getTop() + offset, box.getRight() + offset,
                box.getBottom() + offset, dp(6), dp(6), shadowPaint);
    }

    private static float middle(View box) {
        return (box.getTop() + box.getBottom()) / 2f;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
