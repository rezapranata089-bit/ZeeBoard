package com.akshaykadam.pixelboard.extension.emoji;

import android.animation.ValueAnimator;
import android.os.Build;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.CharacterStyle;
import android.text.style.UpdateAppearance;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.widget.TextView;

import java.util.Map;
import java.util.WeakHashMap;

/** XiiBoard-style staggered letter animation for suggestion words. */
final class GboardCandidateLetterAnimator {
    private static final int MAX_LETTERS = 14;
    private static final int LETTER_DELAY_MS = 22;
    private static final int DURATION_MS = 280;
    private static final Map<TextView, String> PREVIOUS = new WeakHashMap<>();
    private static final Interpolator EASING = new DecelerateInterpolator(1.6f);

    private GboardCandidateLetterAnimator() {
    }

    /** Runs after the strip has bound the new candidates to its views. */
    static void schedule(Object holder) {
        if (holder instanceof View
                && (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled())) {
            View view = (View) holder;
            view.post(() -> visit(view));
        }
    }

    private static void visit(View view) {
        if (view instanceof TextView) {
            animate((TextView) view);
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                visit(group.getChildAt(i));
            }
        }
    }

    private static void animate(TextView view) {
        String text = view.getText().toString();
        String previous = PREVIOUS.put(view, text);
        if (text.equals(previous) || text.isEmpty() || text.length() > MAX_LETTERS) {
            return;
        }
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) >= 0x250) {
                return;
            }
        }
        SpannableString styled = new SpannableString(view.getText());
        int total = DURATION_MS + LETTER_DELAY_MS * text.length();
        ValueAnimator animator = ValueAnimator.ofInt(0, total);
        float rise = view.getTextSize() * 0.55f;
        for (int i = 0; i < text.length(); i++) {
            if (previous != null && i < previous.length()
                    && previous.charAt(i) == text.charAt(i)) {
                continue;
            }
            styled.setSpan(new Letter(animator, i * LETTER_DELAY_MS, rise),
                    i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        view.setText(styled, TextView.BufferType.SPANNABLE);
        animator.setDuration(total);
        animator.setInterpolator(null);
        animator.addUpdateListener(value -> view.invalidate());
        animator.start();
    }

    private static final class Letter extends CharacterStyle implements UpdateAppearance {
        private final ValueAnimator animator;
        private final int delay;
        private final float rise;

        Letter(ValueAnimator animator, int delay, float rise) {
            this.animator = animator;
            this.delay = delay;
            this.rise = rise;
        }

        @Override
        public void updateDrawState(TextPaint paint) {
            Object value = animator.getAnimatedValue();
            int time = value == null ? 0 : (Integer) value;
            float raw = Math.max(0f, Math.min(1f, (time - delay) / (float) DURATION_MS));
            float progress = EASING.getInterpolation(raw);
            paint.setAlpha(Math.round(paint.getAlpha() * progress));
            paint.baselineShift += Math.round(rise * (1f - progress));
        }
    }
}