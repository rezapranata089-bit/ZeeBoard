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
            view.post(() -> {
                view.getOverlay().add(created);
                created.attached = true;
                view.invalidate();
            });
            letters = created;
        }
        String text = view.getText().toString();
        boolean split = canSplit(text);
        letters.setBounds(0, 0, view.getWidth(), view.getHeight());
        letters.paint.set(paint);
        letters.paint.setTextAlign(Paint.Align.LEFT);
        letters.update(split ? text : "", android.os.SystemClock.uptimeMillis());
        // This overlay draws every splittable word, so there is no handoff jump.
        if (split && letters.attached) {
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

    private static final class Glyph {
        String letter;
        long start;
        float x;
        float velocity;
        boolean placed;

        /** Critically damped spring, so a new target keeps the current velocity. */
        void moveTo(float target, float seconds) {
            if (!placed) {
                x = target;
                placed = true;
                return;
            }
            float omega = 20f;
            float offset = x - target;
            float push = velocity + omega * offset;
            float decay = (float) Math.exp(-omega * seconds);
            x = target + (offset + push * seconds) * decay;
            velocity = (velocity - omega * push * seconds) * decay;
        }
    }

    private static final class Letters extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean attached;
        private String text = "";
        private final java.util.ArrayList<Glyph> current = new java.util.ArrayList<>();
        private final java.util.ArrayList<Glyph> leaving = new java.util.ArrayList<>();
        private final java.lang.ref.WeakReference<TextView> host;
        private long frame;

        Letters(TextView view) {
            host = new java.lang.ref.WeakReference<>(view);
        }

        void update(String next, long now) {
            if (next.equals(text)) {
                return;
            }
            int first = 0;
            while (first < next.length() && first < text.length()
                    && next.charAt(first) == text.charAt(first)) {
                first++;
            }
            for (int i = current.size() - 1; i >= 0; i--) {
                if (i >= next.length() || !current.get(i).letter.equals(next.substring(i, i + 1))) {
                    Glyph old = current.get(i);
                    old.start = now + Math.max(0, i - first) * (LETTER_DELAY_MS / 2);
                    leaving.add(old);
                }
            }
            java.util.ArrayList<Glyph> kept = new java.util.ArrayList<>(current);
            current.clear();
            for (int i = 0; i < next.length(); i++) {
                String letter = next.substring(i, i + 1);
                Glyph glyph = i < kept.size() && kept.get(i).letter.equals(letter)
                        ? kept.get(i) : null;
                if (glyph == null) {
                    glyph = new Glyph();
                    glyph.letter = letter;
                    glyph.start = now + Math.max(0, i - first) * LETTER_DELAY_MS;
                }
                current.add(glyph);
            }
            text = next;
        }

        @Override
        public void draw(Canvas canvas) {
            long now = android.os.SystemClock.uptimeMillis();
            float seconds = frame == 0 ? 0.016f : Math.min(0.032f, (now - frame) / 1000f);
            frame = now;
            float width = getBounds().width();
            paint.setTextScaleX(1f);
            float measured = paint.measureText(text);
            if (measured > width * 0.92f) {
                paint.setTextScaleX(width * 0.92f / measured);
                measured = paint.measureText(text);
            }
            float target = (width - measured) / 2f;
            float baseline = getBounds().height() / 2f - (paint.ascent() + paint.descent()) / 2f;
            float rise = paint.getTextSize() * 0.5f;
            int alpha = paint.getAlpha();
            boolean moving = false;

            for (int i = leaving.size() - 1; i >= 0; i--) {
                Glyph glyph = leaving.get(i);
                long elapsed = now - glyph.start;
                if (elapsed >= 200) {
                    leaving.remove(i);
                    continue;
                }
                paint.setAlpha(Math.round(alpha * (1f - ease(elapsed, 140))));
                canvas.drawText(glyph.letter, glyph.x, baseline - rise * ease(elapsed, 200), paint);
                moving = true;
            }

            for (Glyph glyph : current) {
                glyph.moveTo(target, seconds);
                float advance = paint.measureText(glyph.letter);
                long elapsed = now - glyph.start;
                float scale = 0.6f + 0.4f * ease(elapsed, 280);
                int save = canvas.save();
                canvas.translate(0, rise * (1f - ease(elapsed, 300)));
                canvas.scale(scale, scale, glyph.x + advance / 2f, baseline);
                paint.setAlpha(Math.round(alpha * ease(elapsed, 220)));
                canvas.drawText(glyph.letter, glyph.x, baseline, paint);
                canvas.restoreToCount(save);
                moving |= elapsed < 300 || Math.abs(glyph.x - target) > 0.3f
                        || Math.abs(glyph.velocity) > 4f;
                target += advance;
            }
            paint.setAlpha(alpha);
            TextView view = host.get();
            if (moving && view != null) {
                view.postInvalidateOnAnimation();
            } else {
                frame = 0;
            }
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}