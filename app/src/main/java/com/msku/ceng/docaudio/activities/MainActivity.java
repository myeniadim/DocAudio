package com.msku.ceng.docaudio.activities;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import com.google.firebase.auth.FirebaseAuth;
import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.data.BookSync;
import com.msku.ceng.docaudio.fragments.LibraryFragment;
import com.msku.ceng.docaudio.fragments.NotesFragment;
import com.msku.ceng.docaudio.fragments.PracticeFragment;
import com.msku.ceng.docaudio.fragments.ProfileFragment;

/** Hosts the four tabs (Library, Notes, Practice, Profile) behind a bottom navigation bar. */
public class MainActivity extends AppCompatActivity {

    private static final String STATE_TAB = "tab";

    private static final int TAB_LIBRARY = 0;
    private static final int TAB_NOTES = 1;
    private static final int TAB_PRACTICE = 2;
    private static final int TAB_PROFILE = 3;

    private final int[] navItems = {R.id.navLibrary, R.id.navNotes, R.id.navPractice, R.id.navProfile};
    private final int[] navLabels = {R.id.navLibraryLabel, R.id.navNotesLabel, R.id.navPracticeLabel,
            R.id.navProfileLabel};

    private int selectedTab = TAB_LIBRARY;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            startActivity(new Intent(this, SignInActivity.class));
            finish();
            return;
        }
        // The cream background is light, so the status and navigation bar icons must be dark.
        EdgeToEdge.enable(this,
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT));
        setContentView(R.layout.activity_main);

        View root = findViewById(R.id.main);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        for (int i = 0; i < navItems.length; i++) {
            final int tab = i;
            findViewById(navItems[i]).setOnClickListener(v -> selectTab(tab));
        }

        if (savedInstanceState != null) {
            selectedTab = savedInstanceState.getInt(STATE_TAB, TAB_LIBRARY);
            styleNav();
        } else {
            selectTab(TAB_LIBRARY);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        // Tries again what did not reach Google Drive the last time.
        if (FirebaseAuth.getInstance().getCurrentUser() != null) BookSync.sync(this);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_TAB, selectedTab);
    }

    private void selectTab(int tab) {
        // A book that is open on top of the Library closes first.
        getSupportFragmentManager().popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        boolean sameTab = tab == selectedTab
                && getSupportFragmentManager().findFragmentById(R.id.fragmentContainer) != null;
        if (sameTab) return;
        selectedTab = tab;
        styleNav();
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.fragmentContainer, fragmentFor(tab))
                .commit();
    }

    // The selected tab gets the brand-tinted bordered background and a bold label.
    private void styleNav() {
        for (int i = 0; i < navItems.length; i++) {
            boolean selected = i == selectedTab;
            findViewById(navItems[i]).setBackgroundResource(selected ? R.drawable.bg_nav_selected : 0);
            ((TextView) findViewById(navLabels[i])).setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    private Fragment fragmentFor(int tab) {
        switch (tab) {
            case TAB_NOTES: return new NotesFragment();
            case TAB_PRACTICE: return new PracticeFragment();
            case TAB_PROFILE: return new ProfileFragment();
            default: return new LibraryFragment();
        }
    }
}
