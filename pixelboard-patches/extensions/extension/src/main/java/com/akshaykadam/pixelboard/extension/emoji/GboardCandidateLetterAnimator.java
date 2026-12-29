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
    private static final Interpolator EASE =
            new android.view.animation.PathInterpolator(0.4f, 0f, 0.2f, 1f);

    /** Called after Gboard sets the paint color, before it draws the word. */
    static void onDraw(TextView view, Paint paint) {
        if (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()) {
            return;
        }
        Letters letters = ACTIVE.get(view);
        if (letters == null) {
            if (!isCandidate(view)) {
                return;
            }
            Letters created = new Letters(view);
            ACTIVE.put(view, created);
            view.post(() -> view.getOverlay().add(created));
            letters = created;
        }
        String text = view.getText().toString();
        if (!canSplit(text)) {
            letters.clear();
            return;
        }
        long now = android.os.SystemClock.uptimeMillis();
        letters.setBounds(0, 0, view.getWidth(), view.getHeight());
        if (!text.equals(letters.text)) {
            letters.update(text, now);
        }
        if (letters.running(now)) {
            letters.paint.set(paint);
            letters.paint.setTextAlign(Paint.Align.LEFT);
            paint.setAlpha(0);
        }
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

    /** The draw hook detects new words itself. */
    static void schedule(Object holder) {
    }

    private static float ease(long elapsed, int duration) {
        float raw = Math.max(0f, Math.min(1f, elapsed / (float) duration));
        return EASE.getInterpolation(raw);
    }

    private static final class Letters extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        String text = "";
        private String old = "";
        private final java.lang.ref.WeakReference<TextView> host;
        private long[] start = new long[MAX_LETTERS];
        private final float[] x = new float[MAX_LETTERS];
        private float[] from = new float[MAX_LETTERS];
        private long changed;
        private long end;

        Letters(TextView view) {
            host = new java.lang.ref.WeakReference<>(view);
        }

        void clear() {
            text = "";
            old = "";
            end = 0;
        }

        boolean running(long now) {
            return now < end;
        }

        void update(String next, long now) {
            long[] starts = new long[MAX_LETTERS];
            for (int i = 0; i < next.length(); i++) {
                boolean same = i < text.length() && text.charAt(i) == next.charAt(i);
                starts[i] = same ? start[i] : now + i * LETTER_DELAY_MS;
            }
            start = starts;
            from = x.clone();
            old = text;
            text = next;
            changed = now;
            end = now + 300 + LETTER_DELAY_MS * Math.max(old.length(), next.length());
        }

        @Override
        public void draw(Canvas canvas) {
            long now = android.os.SystemClock.uptimeMillis();
            if (!running(now)) {
                return;
            }
            float width = getBounds().width();
            paint.setTextScaleX(1f);
            float measured = paint.measureText(text);
            if (measured > width * 0.92f) {
                paint.setTextScaleX(width * 0.92f / measured);
                measured = paint.measureText(text);
            }
            float left = (width - measured) / 2f;
            float baseline = getBounds().height() / 2f - (paint.ascent() + paint.descent()) / 2f;
            float rise = paint.getTextSize() * 0.55f;
            int alpha = paint.getAlpha();

            for (int i = 0; i < old.length(); i++) {
                if (i < text.length() && old.charAt(i) == text.charAt(i)) {
                    continue;
                }
                long elapsed = now - changed - i * LETTER_DELAY_MS;
                float out = ease(elapsed, 200);
                paint.setAlpha(Math.round(alpha * (1f - ease(elapsed, 140))));
                canvas.drawText(old, i, i + 1, from[i], baseline - rise * out, paint);
            }

            for (int i = 0; i < text.length(); i++) {
                boolean kept = i < old.length() && old.charAt(i) == text.charAt(i);
                float target = left + paint.measureText(text, 0, i);
                x[i] = kept ? from[i] + (target - from[i]) * ease(now - changed, 220) : target;
                long elapsed = now - start[i];
                float scale = 0.6f + 0.4f * ease(elapsed, 280);
                int save = canvas.save();
                canvas.translate(0, rise * (1f - ease(elapsed, 300)));
                canvas.scale(scale, scale,
                        x[i] + paint.measureText(text, i, i + 1) / 2f, baseline);
                paint.setAlpha(Math.round(alpha * ease(elapsed, 220)));
                canvas.drawText(text, i, i + 1, x[i], baseline, paint);
                canvas.restoreToCount(save);
            }
            paint.setAlpha(alpha);
            TextView view = host.get();
            if (view != null) {
                view.postInvalidateOnAnimation();
            }
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}