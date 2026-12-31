package com.akshaykadam.pixelboard.extension.translate;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.PopupWindow;
import android.widget.Toast;

/** Round shortcut on the Translate header that switches between AI and stock Gboard. */
final class GboardModeButton {
    private static EditText editor;
    private static PopupWindow popup;
    private static boolean preview;
    private static int lastX;
    private static int lastY;

    private static final ViewTreeObserver.OnPreDrawListener FOLLOW = () -> {
        place();
        return true;
    };

    private static final View.OnAttachStateChangeListener DETACH =
            new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View view) {}
                @Override public void onViewDetachedFromWindow(View view) { hide(); }
            };

    private GboardModeButton() {
    }

    static void show(EditText field, boolean hasPreview) {
        preview = hasPreview;
        if (field == editor) {
            return;
        }
        hide();
        editor = field;
        field.addOnAttachStateChangeListener(DETACH);
        field.post(() -> {
            if (editor != field || !field.isAttachedToWindow()) {
                return;
            }
            Context context = field.getContext();
            Icon icon = new Icon(context);
            icon.setContentDescription("Ganti mode terjemahan AI atau Gboard");
            icon.setOnClickListener(view -> toggle(icon));
            ZenithGlass.press(icon);
            popup = new PopupWindow(icon, dp(context, 36), dp(context, 36), false);
            popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
            popup.setClippingEnabled(false);
            lastX = Integer.MIN_VALUE;
            field.getViewTreeObserver().addOnPreDrawListener(FOLLOW);
            place();
        });
    }

    static void hide() {
        if (editor != null) {
            editor.removeOnAttachStateChangeListener(DETACH);
            editor.getViewTreeObserver().removeOnPreDrawListener(FOLLOW);
        }
        if (popup != null) {
            popup.dismiss();
            popup = null;
        }
        editor = null;
    }

    private static void place() {
        if (editor == null || popup == null || editor.getWidth() == 0) {
            return;
        }
        if (!editor.isShown()) {
            popup.dismiss();
            return;
        }
        Context context = editor.getContext();
        int[] location = new int[2];
        editor.getLocationInWindow(location);
        int size = dp(context, 36);
        // The language row sits just above the input field.
        int x = editor.getRootView().getWidth() - size - dp(context, 20);
        int y = location[1] - dp(context, 33) - size / 2;
        try {
            if (!popup.isShowing()) {
                popup.showAtLocation(editor, Gravity.NO_GRAVITY, x, y);
            } else if (x != lastX || y != lastY) {
                popup.update(x, y, -1, -1);
            }
            lastX = x;
            lastY = y;
        } catch (RuntimeException ignored) {
            // The keyboard window is not ready yet, so the next frame tries again.
        }
    }

    private static void toggle(View icon) {
        EditText field = editor;
        if (field == null) {
            return;
        }
        Context context = field.getContext();
        SharedPreferences prefs = GboardGeminiTranslate.preferences(context);
        boolean useAi = !GboardGeminiTranslate.isActive();
        if (useAi && GboardGeminiTranslate.targets(
                prefs.getString(GboardGeminiTranslate.KEY_API, ""),
                prefs.getString(GboardGeminiTranslate.KEY_MODEL, ""),
                prefs.getString(GboardGeminiTranslate.KEY_PROVIDERS, "[]")).isEmpty()) {
            Toast.makeText(context, "Atur provider AI dulu di pengaturan",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        prefs.edit().putBoolean(GboardGeminiTranslate.KEY_ENABLED, useAi).apply();
        if (useAi) {
            GboardGeminiSubmit.attach(field, preview);
        } else {
            GboardGeminiSubmit.detach();
        }
        icon.invalidate();
        Toast.makeText(context, useAi ? "Mode AI, tekan Enter" : "Mode Gboard",
                Toast.LENGTH_SHORT).show();
        String text = field.getText().toString();
        if (!text.isEmpty()) {
            // Retype the text so Translate runs again with the new mode.
            field.setText("");
            field.setText(text);
            field.setSelection(field.length());
        }
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static final class Icon extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean dark;

        Icon(Context context) {
            super(context);
            dark = (context.getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            boolean ai = GboardGeminiTranslate.isActive();
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(ai ? 0xffa8c7fa : dark ? 0xff2e2e2e : 0xffe3e3e3);
            circle.setBounds(0, 0, getWidth(), getHeight());
            circle.draw(canvas);

            float unit = getWidth() / 24f;
            paint.setColor(ai ? 0xff062e6f : dark ? Color.WHITE : 0xff202124);
            paint.setStyle(ai ? Paint.Style.FILL : Paint.Style.STROKE);
            paint.setStrokeWidth(unit);
            paint.setStrokeJoin(Paint.Join.ROUND);
            sparkle(canvas, 10.5f * unit, 13f * unit, 6.5f * unit);
            sparkle(canvas, 17f * unit, 7.5f * unit, 3f * unit);
        }

        private void sparkle(Canvas canvas, float x, float y, float r) {
            Path path = new Path();
            path.moveTo(x, y - r);
            path.quadTo(x, y, x + r, y);
            path.quadTo(x, y, x, y + r);
            path.quadTo(x, y, x - r, y);
            path.quadTo(x, y, x, y - r);
            path.close();
            canvas.drawPath(path, paint);
        }
    }
}