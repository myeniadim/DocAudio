package com.msku.ceng.docaudio.ui;

import android.graphics.Typeface;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.google.android.material.snackbar.Snackbar;
import com.msku.ceng.docaudio.R;

/** Short messages in the app's own style: dark ink background, cream text. */
public final class Messages {

    private Messages() { }

    /**
     * @param parent a view in the screen the message belongs to
     * @param anchor the view the message should sit above (for example the player), or null
     */
    public static void show(View parent, @StringRes int message, @Nullable View anchor) {
        Snackbar snackbar = Snackbar.make(parent, message, Snackbar.LENGTH_SHORT);
        if (anchor != null) snackbar.setAnchorView(anchor);
        snackbar.setBackgroundTint(ContextCompat.getColor(parent.getContext(), R.color.border_default));
        snackbar.setTextColor(ContextCompat.getColor(parent.getContext(), R.color.bg_app));
        TextView text = snackbar.getView().findViewById(com.google.android.material.R.id.snackbar_text);
        text.setTextSize(14);
        text.setTypeface(text.getTypeface(), Typeface.BOLD);
        snackbar.show();
    }
}
