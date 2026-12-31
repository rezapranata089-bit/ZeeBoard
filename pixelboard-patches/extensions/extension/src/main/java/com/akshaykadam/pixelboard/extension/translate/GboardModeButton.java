package com.akshaykadam.pixelboard.extension.translate;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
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
            // Follow the keyboard theme, which can differ from the system night mode.
            int textColor = field.getCurrentTextColor();
            boolean darkKeyboard = Color.red(textColor) + Color.green(textColor)
                    + Color.blue(textColor) > 382;
            Icon icon = new Icon(context, darkKeyboard);
            icon.setContentDescription("Ganti mode terjemahan AI atau Gboard");
            icon.setOnClickListener(view -> toggle(icon));
            ZenithGlass.press(icon);
            popup = new PopupWindow(icon, dp(context, 34), dp(context, 34), false);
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
        int size = dp(context, 34);
        // Mirror the back button on the left side of the language row.
        int x = editor.getRootView().getWidth() - size - dp(context, 6);
        int y = location[1] - dp(context, 30) - size / 2;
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

        Icon(Context context, boolean darkKeyboard) {
            super(context);
            dark = darkKeyboard;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            boolean ai = GboardGeminiTranslate.isActive();
            int[] accent = {0xff4285f4, 0xff9b72cb, 0xffd96570};
            GradientDrawable circle = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    ai ? accent : new int[] {
                            dark ? 0xff2e2e2e : 0xffe3e3e3,
                            dark ? 0xff2e2e2e : 0xffe3e3e3});
            circle.setShape(GradientDrawable.OVAL);
            circle.setBounds(0, 0, getWidth(), getHeight());
            circle.draw(canvas);

            float unit = getWidth() / 24f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            paint.setShader(ai ? null : new LinearGradient(
                    5f * unit, 5f * unit, 19f * unit, 19f * unit,
                    accent, null, Shader.TileMode.CLAMP));
            sparkle(canvas, 11f * unit, 13f * unit, 7f * unit);
            sparkle(canvas, 17f * unit, 7f * unit, 3f * unit);
        }

        private void sparkle(Canvas canvas, float x, float y, float r) {
            Path path = new Path();
            float c = r * 0.16f;
            path.moveTo(x, y - r);
            path.quadTo(x + c, y - c, x + r, y);
            path.quadTo(x + c, y + c, x, y + r);
            path.quadTo(x - c, y + c, x - r, y);
            path.quadTo(x - c, y - c, x, y - r);
            path.close();
            canvas.drawPath(path, paint);
        }
    }
}