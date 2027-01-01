package com.msku.ceng.docaudio.ui;

import android.content.Context;
import android.text.Layout;
import android.util.DisplayMetrics;
import android.view.ActionMode;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.PopupWindow;
import android.widget.TextView;

import android.graphics.Rect;
import com.msku.ceng.docaudio.R;

/**
 * Replaces the system text selection menu with a toolbar styled like the Figma design.
 * It appears above the selected text and offers Highlight, Note, Word, Question and Map. When the
 * selection touches an existing highlight, Highlight becomes Remove.
 */
public class SelectionToolbar extends ActionMode.Callback2 {

    public enum Action { HIGHLIGHT, REMOVE_HIGHLIGHT, NOTE, WORD, QUESTION, MAP }

    public interface Listener {
        /** A selection started; the caller usually pauses reading. */
        void onSelectionStarted();

        /** Whether the text between start and end (end exclusive) touches a highlight. */
        boolean hasHighlight(int start, int end);

        /** The user picked an action for the text between start and end (end exclusive). */
        void onAction(Action action, int start, int end, String text);
    }

    private final TextView textView;
    private final View topAnchor;
    private final Listener listener;
    private final PopupWindow popup;
    private final View content;
    private final View actionWord;
    private final ImageView highlightIcon;
    private final TextView highlightLabel;
    private ActionMode mode;

    /**
     * @param textView  the selectable text
     * @param topAnchor a view whose bottom edge is the highest place the toolbar may appear
     */
    public SelectionToolbar(Context context, TextView textView, View topAnchor, Listener listener) {
        this.textView = textView;
        this.topAnchor = topAnchor;
        this.listener = listener;

        content = LayoutInflater.from(context).inflate(R.layout.popup_selection_toolbar, null);
        popup = new PopupWindow(content, ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, false);
        popup.setClippingEnabled(false);
        popup.setOutsideTouchable(false);
        popup.setElevation(0f);

        actionWord = content.findViewById(R.id.actionWord);
        content.findViewById(R.id.actionHighlight).setOnClickListener(v -> choose(Action.HIGHLIGHT));
        highlightIcon = content.findViewById(R.id.actionHighlightIcon);
        highlightLabel = content.findViewById(R.id.actionHighlightLabel);
        content.findViewById(R.id.actionNote).setOnClickListener(v -> choose(Action.NOTE));
        actionWord.setOnClickListener(v -> choose(Action.WORD));
        content.findViewById(R.id.actionQuestion).setOnClickListener(v -> choose(Action.QUESTION));
        content.findViewById(R.id.actionMap).setOnClickListener(v -> choose(Action.MAP));
    }

    public void dismiss() {
        popup.dismiss();
    }

    private void choose(Action action) {
        int start = Math.min(textView.getSelectionStart(), textView.getSelectionEnd());
        int end = Math.max(textView.getSelectionStart(), textView.getSelectionEnd());
        if (start < 0 || end <= start) return;
        String text = textView.getText().subSequence(start, end).toString();
        if (action == Action.HIGHLIGHT && listener.hasHighlight(start, end)) {
            action = Action.REMOVE_HIGHLIGHT;
        }
        if (mode != null) {
            mode.finish();
        }
        listener.onAction(action, start, end, text);
    }

    // The system menu is emptied: our own toolbar replaces it.
    @Override
    public boolean onCreateActionMode(ActionMode actionMode, Menu menu) {
        mode = actionMode;
        menu.clear();
        listener.onSelectionStarted();
        textView.post(this::updateToolbar);
        return true;
    }

    @Override
    public boolean onPrepareActionMode(ActionMode actionMode, Menu menu) {
        menu.clear();
        textView.post(this::updateToolbar);
        return true;
    }

    @Override
    public boolean onActionItemClicked(ActionMode actionMode, MenuItem item) {
        return false;
    }

    @Override
    public void onDestroyActionMode(ActionMode actionMode) {
        mode = null;
        popup.dismiss();
    }

    @Override
    public void onGetContentRect(ActionMode actionMode, View view, Rect outRect) {
        Layout layout = textView.getLayout();
        int start = textView.getSelectionStart();
        int end = textView.getSelectionEnd();
        if (layout == null || start < 0 || end < 0) {
            super.onGetContentRect(actionMode, view, outRect);
            return;
        }
        int first = Math.min(start, end);
        int last = Math.max(start, end);
        int startLine = layout.getLineForOffset(first);
        int endLine = layout.getLineForOffset(last);
        int left = (int) layout.getPrimaryHorizontal(first);
        int right = startLine == endLine ? (int) layout.getPrimaryHorizontal(last) : textView.getWidth();
        outRect.set(Math.min(left, right), layout.getLineTop(startLine),
                Math.max(left, right), layout.getLineBottom(endLine));
        textView.post(this::updateToolbar);
    }

    // Puts the toolbar above the selection, or below it when there is no room above.
    private void updateToolbar() {
        Layout layout = textView.getLayout();
        int start = Math.min(textView.getSelectionStart(), textView.getSelectionEnd());
        int end = Math.max(textView.getSelectionStart(), textView.getSelectionEnd());
        if (mode == null || layout == null || start < 0 || end <= start) {
            popup.dismiss();
            return;
        }

        String selected = textView.getText().subSequence(start, end).toString().trim();
        boolean singleWord = !selected.isEmpty() && !selected.matches("(?s).*\\s.*");
        actionWord.setEnabled(singleWord);
        actionWord.setAlpha(singleWord ? 1f : 0.4f);

        boolean highlighted = listener.hasHighlight(start, end);
        highlightIcon.setImageResource(highlighted ? R.drawable.ic_close : R.drawable.ic_highlight);
        highlightLabel.setText(highlighted ? R.string.selection_remove_highlight : R.string.selection_highlight);

        int startLine = layout.getLineForOffset(start);
        int endLine = layout.getLineForOffset(end);
        float left = layout.getPrimaryHorizontal(start);
        float right = startLine == endLine ? layout.getPrimaryHorizontal(end) : textView.getWidth();
        int top = layout.getLineTop(startLine);
        int bottom = layout.getLineBottom(endLine);

        int[] textLocation = new int[2];
        textView.getLocationOnScreen(textLocation);
        DisplayMetrics metrics = textView.getResources().getDisplayMetrics();
        int margin = (int) (8 * metrics.density);
        content.measure(View.MeasureSpec.makeMeasureSpec(metrics.widthPixels - 2 * margin, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.UNSPECIFIED);
        int width = content.getMeasuredWidth();
        int height = content.getMeasuredHeight();
        int x = (int) (textLocation[0] + (Math.min(left, right) + Math.max(left, right)) / 2f - width / 2f);
        x = Math.max(margin, Math.min(x, metrics.widthPixels - width - margin));

        int y = textLocation[1] + top - height - (int) (12 * metrics.density);
        int[] anchorLocation = new int[2];
        topAnchor.getLocationOnScreen(anchorLocation);
        if (y < anchorLocation[1] + topAnchor.getHeight() + margin) {
            // Not enough room above: go below the selection, clear of the selection handles.
            y = textLocation[1] + bottom + (int) (32 * metrics.density);
        }

        if (popup.isShowing()) {
            popup.update(x, y, width, height);
        } else {
            popup.setWidth(width);
            popup.setHeight(height);
            popup.showAtLocation(textView, Gravity.NO_GRAVITY, x, y);
        }
    }
}
