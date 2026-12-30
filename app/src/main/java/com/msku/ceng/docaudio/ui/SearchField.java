package com.msku.ceng.docaudio.ui;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;

import androidx.activity.OnBackPressedCallback;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.util.SearchQuery;

/** The search field of a tab. The button in the header opens and closes it; Back closes it too. */
public final class SearchField {

    public interface Listener {
        /** The query is empty when the search is closed. */
        void onSearch(SearchQuery query);
    }

    private final EditText field;
    private final MaterialButton button;
    private final OnBackPressedCallback back = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            close();
        }
    };

    /** To be called in onCreateView. */
    public SearchField(Fragment fragment, View root, int buttonId, int hint, Listener listener) {
        field = root.findViewById(R.id.searchField);
        button = root.findViewById(buttonId);
        field.setHint(hint);
        button.setOnClickListener(v -> {
            if (isOpen()) close();
            else open();
        });
        field.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) { }

            @Override
            public void afterTextChanged(Editable text) {
                // Android puts the text back when the user returns to this screen.
                if (text.length() > 0) setOpen(true);
                listener.onSearch(new SearchQuery(text.toString()));
            }
        });
        fragment.requireActivity().getOnBackPressedDispatcher()
                .addCallback(fragment.getViewLifecycleOwner(), back);
    }

    private boolean isOpen() {
        return field.getVisibility() == View.VISIBLE;
    }

    private void open() {
        setOpen(true);
        field.requestFocus();
        ViewCompat.getWindowInsetsController(field).show(WindowInsetsCompat.Type.ime());
    }

    private void close() {
        ViewCompat.getWindowInsetsController(field).hide(WindowInsetsCompat.Type.ime());
        field.setText("");
        setOpen(false);
    }

    private void setOpen(boolean open) {
        field.setVisibility(open ? View.VISIBLE : View.GONE);
        button.setIconResource(open ? R.drawable.ic_close : R.drawable.ic_search);
        button.setContentDescription(button.getContext().getString(open ? R.string.search_close : R.string.search));
        back.setEnabled(open);
    }
}
