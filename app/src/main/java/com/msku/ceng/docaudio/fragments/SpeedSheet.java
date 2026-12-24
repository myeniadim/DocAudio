package com.msku.ceng.docaudio.fragments;

import android.app.Dialog;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.slider.Slider;
import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.util.ReadingSpeed;

import java.util.Collections;

/**
 * Bottom sheet for the reading speed. Every change is saved straight away and announced with the
 * fragment result {@link #REQUEST}, so it can be heard while the sheet is open.
 */
public class SpeedSheet extends BottomSheetDialogFragment {

    public static final String REQUEST = "speed";

    private static final int[] PRESETS = {75, 100, 125, 150, 200};

    private TextView value;
    private Slider slider;
    private ViewGroup presets;
    // While the thumb is being dragged only the number changes; the speed is set when it is let go.
    private boolean dragging = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.sheet_speed, container, false);
        value = view.findViewById(R.id.speedValue);
        slider = view.findViewById(R.id.speedSlider);
        presets = view.findViewById(R.id.speedPresets);
        view.findViewById(R.id.speedClose).setOnClickListener(v -> dismiss());
        view.findViewById(R.id.speedDone).setOnClickListener(v -> dismiss());
        ((TextView) view.findViewById(R.id.speedMin)).setText(ReadingSpeed.label(ReadingSpeed.MIN));
        ((TextView) view.findViewById(R.id.speedMax)).setText(ReadingSpeed.label(ReadingSpeed.MAX));

        for (int percent : PRESETS) {
            TextView preset = (TextView) inflater.inflate(R.layout.item_speed_preset, presets, false);
            preset.setText(ReadingSpeed.label(percent));
            preset.setTag(percent);
            preset.setOnClickListener(v -> {
                slider.setValue(percent);
                apply(percent);
            });
            presets.addView(preset);
        }

        slider.setValueFrom(ReadingSpeed.MIN);
        slider.setValueTo(ReadingSpeed.MAX);
        slider.setStepSize(ReadingSpeed.STEP);
        slider.setValue(ReadingSpeed.get(requireContext()));
        slider.setLabelFormatter(percent -> ReadingSpeed.label(Math.round(percent)));
        slider.addOnChangeListener((s, percent, fromUser) -> {
            show(Math.round(percent));
            // Screen readers and keyboards change the value without dragging.
            if (fromUser && !dragging) apply(Math.round(percent));
        });
        slider.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(@NonNull Slider s) {
                dragging = true;
            }

            @Override
            public void onStopTrackingTouch(@NonNull Slider s) {
                dragging = false;
                apply(Math.round(s.getValue()));
            }
        });
        // At both ends the thumb is close to the edge of the screen, where dragging would mean "back".
        slider.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                ViewCompat.setSystemGestureExclusionRects(v,
                        Collections.singletonList(new Rect(0, 0, right - left, bottom - top))));
        show(ReadingSpeed.get(requireContext()));
        return view;
    }

    private void show(int percent) {
        value.setText(ReadingSpeed.label(percent));
        for (int i = 0; i < presets.getChildCount(); i++) {
            View preset = presets.getChildAt(i);
            preset.setSelected(preset.getTag().equals(percent));
        }
    }

    private void apply(int percent) {
        if (percent == ReadingSpeed.get(requireContext())) return;
        ReadingSpeed.set(requireContext(), percent);
        getParentFragmentManager().setFragmentResult(REQUEST, Bundle.EMPTY);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        BottomSheetDialog dialog = (BottomSheetDialog) super.onCreateDialog(savedInstanceState);
        dialog.getWindow().setDimAmount(0.32f);
        dialog.setOnShowListener(d -> {
            View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet == null) return;
            sheet.setBackgroundResource(R.drawable.bg_sheet);
            BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        });
        return dialog;
    }
}
