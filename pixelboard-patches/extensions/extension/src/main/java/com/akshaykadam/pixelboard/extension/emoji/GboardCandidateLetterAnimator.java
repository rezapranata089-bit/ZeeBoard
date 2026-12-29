package com.akshaykadam.pixelboard.extension.emoji;

import android.animation.ValueAnimator;
import android.os.Build;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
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

    private static final Map<TextView, Letters> ACTIVE = new WeakHashMap<>();
    private static boolean drawHookSeen;

    /** Called after Gboard sets the paint color, before it draws the word. */
    static void onDraw(TextView view, Paint paint) {
        drawHookSeen = true;
        String text = view.getText().toString();
        Letters active = ACTIVE.get(view);
        if (active != null && active.text.equals(text)) {
            paint.setAlpha(0);
            return;
        }
        if (text.equals(PREVIOUS.get(view)) || !isCandidate(view)) {
            return;
        }
        String previous = PREVIOUS.put(view, text);
        if (active != null) {
            ACTIVE.remove(view);
            view.post(() -> active.stop(view));
        }
        if (!canSplit(text) || view.getWidth() == 0) {
            return;
        }
        Letters letters = new Letters(text, previous, new Paint(paint));
        ACTIVE.put(view, letters);
        paint.setAlpha(0);
        view.post(() -> letters.start(view));
    }

    private static boolean canSplit(String text) {
        if (text.isEmpty() || text.length() > MAX_LETTERS) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) >= 0x250) {
                return false;
            }
        }
        return true;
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
            // The draw hook detects new words itself; this only forces a redraw.
            if (drawHookSeen) {
                view.invalidate();
            }
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                visit(group.getChildAt(i));
            }
        }
    }

    private static final class Letters extends Drawable {
        final String text;
        private final String previous;
        private final Paint paint;
        private final ValueAnimator animator;
        private final int total;

        Letters(String text, String previous, Paint paint) {
            this.text = text;
            this.previous = previous;
            this.paint = paint;
            paint.setTextAlign(Paint.Align.LEFT);
            total = DURATION_MS + LETTER_DELAY_MS * text.length();
            animator = ValueAnimator.ofInt(0, total);
            animator.setDuration(total);
            animator.setInterpolator(null);
        }

        void start(TextView view) {
            if (ACTIVE.get(view) != this) {
                return;
            }
            setBounds(0, 0, view.getWidth(), view.getHeight());
            view.getOverlay().add(this);
            animator.addUpdateListener(value -> view.invalidate());
            animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (ACTIVE.get(view) == Letters.this) {
                        ACTIVE.remove(view);
                    }
                    view.getOverlay().remove(Letters.this);
                    view.invalidate();
                }
            });
            animator.start();
        }

        void stop(TextView view) {
            animator.cancel();
            view.getOverlay().remove(this);
            view.invalidate();
        }

        @Override
        public void draw(Canvas canvas) {
            int time = (Integer) animator.getAnimatedValue();
            float width = getBounds().width();
            paint.setTextScaleX(1f);
            float measured = paint.measureText(text);
            if (measured > width * 0.92f) {
                paint.setTextScaleX(width * 0.92f / measured);
                measured = paint.measureText(text);
            }
            float x = (width - measured) / 2f;
            float baseline = getBounds().height() / 2f - (paint.ascent() + paint.descent()) / 2f;
            float rise = paint.getTextSize() * 0.5f;
            int alpha = paint.getAlpha();
            for (int i = 0; i < text.length(); i++) {
                String letter = text.substring(i, i + 1);
                float advance = paint.measureText(letter);
                boolean same = previous != null && i < previous.length()
                        && previous.charAt(i) == text.charAt(i);
                float raw = same ? 1f : Math.max(0f, Math.min(1f,
                        (time - i * LETTER_DELAY_MS) / (float) DURATION_MS));
                float progress = EASING.getInterpolation(raw);
                float scale = 0.6f + 0.4f * progress;
                int save = canvas.save();
                canvas.translate(0, rise * (1f - progress));
                canvas.scale(scale, scale, x + advance / 2f, baseline);
                paint.setAlpha(Math.round(alpha * progress));
                canvas.drawText(letter, x, baseline, paint);
                canvas.restoreToCount(save);
                x += advance;
            }
            paint.setAlpha(alpha);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}