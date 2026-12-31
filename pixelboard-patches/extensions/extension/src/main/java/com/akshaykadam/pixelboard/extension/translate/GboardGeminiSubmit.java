package com.akshaykadam.pixelboard.extension.translate;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

/** Sends Gemini requests only on Enter and shows progress on the Translate pill. */
final class GboardGeminiSubmit {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable TIMEOUT = () -> fail("Tidak ada hasil setelah 90 detik.");
    private static final Runnable HIDE = GboardGeminiSubmit::clearEffects;

    private static EditText editor;
    private static boolean preview;
    private static TextWatcher watcher;
    private static String pendingQuery;
    private static Runnable pendingJob;
    private static String submitted;
    private static String dispatched;
    private static String completed;
    private static boolean running;
    private static Shine shine;
    private static PopupWindow bubble;
    // Overlay drawables scroll with the text, so follow the scroll position before each frame.
    private static final android.view.ViewTreeObserver.OnPreDrawListener PIN_SHINE = () -> {
        pinShine();
        return true;
    };

    static void attach(EditText field, boolean hasPreview) {
        preview = hasPreview;
        if (field == editor || !GboardGeminiTranslate.isActive()) {
            return;
        }
        detach();
        editor = field;
        watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void afterTextChanged(Editable text) {
                int newline = text.toString().indexOf('\n');
                if (newline >= 0) {
                    text.delete(newline, newline + 1);
                    submit();
                } else if (submitted != null && !submitted.equals(text.toString())) {
                    reset();
                }
            }
        };
        field.addTextChangedListener(watcher);
        field.post(() -> {
            if (editor != field) {
                return;
            }
            field.setOnEditorActionListener((view, action, event) ->
                    (event == null || event.getAction() == KeyEvent.ACTION_DOWN) && submit());
            field.setOnKeyListener((view, code, event) -> code == KeyEvent.KEYCODE_ENTER
                    && event.getAction() == KeyEvent.ACTION_DOWN && submit());
        });
    }

    static void detach() {
        reset();
        if (editor != null) {
            editor.removeTextChangedListener(watcher);
            editor.setOnEditorActionListener(null);
            editor.setOnKeyListener(null);
        }
        editor = null;
        pendingQuery = null;
        pendingJob = null;
    }

    /** Called by the Translate hook. Holds the request until the user presses Enter. */
    static void offer(String query, Runnable job) {
        pendingQuery = query;
        pendingJob = job;
        GboardGeminiTranslate.trace(query, "Tekan Enter untuk menerjemahkan");
        if (running && query.trim().equals(submitted.trim())) {
            dispatched = query;
            job.run();
        }
    }

    /** True only once the request for this query has really been started. */
    static boolean isDispatched(String query) {
        return running && query.equals(dispatched);
    }

    static boolean isRunning(String query) {
        return running && query.equals(submitted);
    }

    private static boolean submit() {
        if (editor == null || !GboardGeminiTranslate.isActive()) {
            return false;
        }
        String text = editor.getText().toString();
        if (text.trim().isEmpty() || text.equals(completed)) {
            return false;
        }
        if (isRunning(text)) {
            return true;
        }
        reset();
        GboardGeminiTranslate.lastError = null;
        submitted = text;
        running = true;
        if (!preview) {
            shine = new Shine();
            showShine();
        }
        MAIN.postDelayed(TIMEOUT, 90000);
        if (pendingQuery != null && text.trim().equals(pendingQuery.trim())) {
            dispatched = pendingQuery;
            pendingJob.run();
        }
        return true;
    }

    static void done() {
        if (running) {
            String text = submitted;
            reset();
            completed = text;
            submitted = text;
        }
    }

    static void fail(String reason) {
        MAIN.post(() -> {
            if (!running) {
                return;
            }
            running = false;
            MAIN.removeCallbacks(TIMEOUT);
            GboardGeminiTranslate.lastError = reason;
            if (!preview && editor != null && editor.isAttachedToWindow()) {
                if (shine != null) {
                    shine.failed();
                }
                showBubble(reason);
                MAIN.postDelayed(HIDE, 6000);
            }
        });
    }

    private static void reset() {
        running = false;
        submitted = null;
        dispatched = null;
        completed = null;
        MAIN.removeCallbacks(TIMEOUT);
        clearEffects();
    }

    private static void clearEffects() {
        MAIN.removeCallbacks(HIDE);
        if (shine != null) {
            shine.animator.cancel();
            if (editor != null) {
                editor.getViewTreeObserver().removeOnPreDrawListener(PIN_SHINE);
                editor.getOverlay().remove(shine);
            }
            shine = null;
        }
        if (bubble != null) {
            bubble.dismiss();
            bubble = null;
        }
    }

    private static void showShine() {
        pinShine();
        editor.getOverlay().add(shine);
        editor.getViewTreeObserver().addOnPreDrawListener(PIN_SHINE);
        shine.animator.start();
    }

    private static void pinShine() {
        if (editor == null || shine == null) {
            return;
        }
        int x = editor.getScrollX();
        int y = editor.getScrollY();
        shine.setBounds(x, y, x + editor.getWidth(), y + editor.getHeight());
    }

    private static void showBubble(String reason) {
        Context context = editor.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        int pad = Math.round(12 * density);
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xff303134);
        background.setCornerRadius(14 * density);
        background.setStroke(Math.round(density), 0xfff28b82);

        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(pad, pad, pad, 0);
        panel.setBackground(ZenithGlass.surface(context, 0xf2262628, 22));
        TextView message = label(context, reason, Color.WHITE, 0);
        message.setMaxLines(4);
        panel.addView(message);

        LinearLayout actions = new LinearLayout(context);
        actions.setGravity(Gravity.END);
        TextView retry = label(context, "Coba lagi", 0xff8ab4f8, pad);
        retry.setOnClickListener(view -> submit());
        TextView close = label(context, "Tutup", Color.WHITE, pad);
        close.setOnClickListener(view -> clearEffects());
        actions.addView(close);
        actions.addView(retry);
        panel.addView(actions, new LinearLayout.LayoutParams(-1, -2));

        int[] location = new int[2];
        editor.getLocationInWindow(location);
        int height = Math.round(150 * density);
        bubble = new PopupWindow(panel, editor.getWidth(), height, false);
        bubble.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        bubble.setClippingEnabled(false);
        try {
            bubble.showAtLocation(editor, Gravity.NO_GRAVITY,
                    location[0], location[1] - height - Math.round(64 * density));
        } catch (RuntimeException ignored) {
            bubble = null;
        }
    }

    private static TextView label(Context context, String text, int color, int padding) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(14);
        view.setTextColor(color);
        view.setPadding(padding, padding, padding, padding);
        return view;
    }

    private static final class Shine extends Drawable {
        final ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean error;

        Shine() {
            animator.setDuration(2400);
            animator.setInterpolator(new android.view.animation.LinearInterpolator());
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.addUpdateListener(value -> invalidateSelf());
        }

        void failed() {
            error = true;
            animator.cancel();
            invalidateSelf();
        }

        @Override
        public void draw(Canvas canvas) {
            RectF rect = new RectF(getBounds());
            rect.inset(3, 3);
            float radius = rect.height() / 2;
            if (error) {
                paint.setShader(null);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(5);
                paint.setColor(0xfff28b82);
                canvas.drawRoundRect(rect, radius, radius, paint);
                return;
            }
            double phase = 2 * Math.PI * (float) animator.getAnimatedValue();
            int[] colors = {0x4285f4, 0xea4335, 0xfbbc04, 0x34a853};
            Path pill = new Path();
            pill.addRoundRect(rect, radius, radius, Path.Direction.CW);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            int save = canvas.save();
            canvas.clipPath(pill);

            // Soft color waves rising from the bottom edge.
            float spread = rect.width() * 0.22f;
            for (int i = 0; i < colors.length; i++) {
                double wave = phase + i * Math.PI / 2;
                float x = rect.left + rect.width() * (0.14f + 0.24f * i)
                        + (float) Math.sin(wave) * rect.width() * 0.08f;
                float rise = rect.height() * (0.55f + 0.2f * (float) Math.sin(wave * 2));
                paint.setShader(new RadialGradient(0, 0, spread,
                        new int[] {0xb0000000 | colors[i], 0x40000000 | colors[i], colors[i]},
                        new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                int layer = canvas.save();
                canvas.translate(x, rect.bottom);
                canvas.scale(1f, rise / spread);
                canvas.drawCircle(0, 0, spread, paint);
                canvas.restoreToCount(layer);
            }

            // Bright flowing line along the bottom.
            float shift = rect.width() * (float) animator.getAnimatedValue();
            paint.setShader(new LinearGradient(rect.left + shift, 0,
                    rect.left + shift + rect.width(), 0,
                    new int[] {0xff4285f4, 0xffea4335, 0xfffbbc04, 0xff34a853, 0xff4285f4},
                    null, Shader.TileMode.REPEAT));
            canvas.drawRect(rect.left, rect.bottom - rect.height() * 0.05f,
                    rect.right, rect.bottom, paint);
            canvas.restoreToCount(save);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}