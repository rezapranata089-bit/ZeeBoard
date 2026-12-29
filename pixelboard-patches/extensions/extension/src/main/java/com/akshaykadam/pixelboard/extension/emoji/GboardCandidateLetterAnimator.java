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

    private static boolean reportedStrip;
    private static boolean reportedDraw;

    /** Fallback trigger from the candidate text view's own draw pass. */
    static void onDraw(TextView view) {
        String text = view.getText().toString();
        if (text.equals(PREVIOUS.get(view)) || !isCandidate(view)) {
            return;
        }
        if (!reportedDraw) {
            reportedDraw = true;
            report(view, "Hook gambar suggestion aktif");
        }
        view.post(() -> animate(view));
    }

    private static boolean isCandidate(View view) {
        Object parent = view.getParent();
        while (parent instanceof View) {
            if (parent.getClass().getName().contains("Candidate")) {
                return true;
            }
            parent = ((View) parent).getParent();
        }
        return false;
    }

    private static void report(View view, String message) {
        view.post(() -> android.widget.Toast.makeText(
                view.getContext(), message, android.widget.Toast.LENGTH_LONG).show());
    }

    /** Runs after the strip has bound the new candidates to its views. */
    static void schedule(Object holder) {
        if (holder instanceof View && !reportedStrip) {
            reportedStrip = true;
            report((View) holder, "Hook baris suggestion aktif");
        }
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
        if (text.equals(previous) || text.isEmpty()) {
            return;
        }
        int[] location = new int[2];
        view.getLocationInWindow(location);
        int screen = Math.max(1, view.getResources().getDisplayMetrics().widthPixels);
        view.animate().cancel();
        view.setAlpha(0f);
        view.setScaleX(0.6f);
        view.setScaleY(0.6f);
        view.setTranslationY(view.getTextSize() * 0.8f);
        view.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setStartDelay(Math.max(0, location[0]) * 120L / screen)
                .setDuration(DURATION_MS)
                .setInterpolator(EASING)
                .start();
    }
}