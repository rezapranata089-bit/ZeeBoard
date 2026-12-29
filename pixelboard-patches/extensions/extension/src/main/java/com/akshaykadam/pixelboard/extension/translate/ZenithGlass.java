package com.akshaykadam.pixelboard.extension.translate;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.widget.Switch;

/** Java port of the Zenith liquid glass edge, sheet, switch and press feel. */
final class ZenithGlass {
    private ZenithGlass() {
    }

    static Drawable surface(Context context, int fill, int radiusDp) {
        float density = context.getResources().getDisplayMetrics().density;
        return new Glass(fill, radiusDp * density, density);
    }

    static void sheet(Dialog dialog, int color) {
        Window window = dialog.getWindow();
        if (window == null) {
            return;
        }
        Context context = dialog.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        boolean blur = Build.VERSION.SDK_INT >= 31
                && context.getSystemService(WindowManager.class).isCrossWindowBlurEnabled();
        int alpha = blur ? 0xc4 : 0xfa;
        window.setBackgroundDrawable(surface(context, (color & 0x00ffffff) | (alpha << 24), 32));
        if (blur) {
            window.setBackgroundBlurRadius(Math.round(40 * density));
        }
        window.setDimAmount(0.4f);
        window.setGravity(Gravity.BOTTOM);
        window.setWindowAnimations(android.R.style.Animation_InputMethod);
        window.setLayout(-1, -2);
    }

    static void press(View view) {
        view.setOnTouchListener((target, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                target.animate().scaleX(0.95f).scaleY(0.95f).setDuration(90).start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                target.animate().scaleX(1f).scaleY(1f).setDuration(320)
                        .setInterpolator(new OvershootInterpolator(3f)).start();
            }
            return false;
        });
    }

    static void iosSwitch(Switch toggle, int accent) {
        float density = toggle.getResources().getDisplayMetrics().density;
        StateListDrawable track = new StateListDrawable();
        track.addState(new int[] {android.R.attr.state_checked}, pill(accent, density));
        track.addState(new int[0], pill(0x66787880, density));
        GradientDrawable thumb = pill(Color.WHITE, density);
        thumb.setSize(Math.round(28 * density), Math.round(28 * density));
        toggle.setThumbTintList((ColorStateList) null);
        toggle.setTrackTintList((ColorStateList) null);
        toggle.setTrackDrawable(track);
        toggle.setThumbDrawable(new InsetDrawable(thumb, Math.round(2 * density)));
        toggle.setSwitchMinWidth(Math.round(54 * density));
    }

    private static GradientDrawable pill(int color, float density) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(100 * density);
        shape.setSize(Math.round(54 * density), Math.round(32 * density));
        return shape;
    }

    private static final class Glass extends Drawable {
        private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint contact = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final float radius;
        private final float density;

        Glass(int fill, float radius, float density) {
            this.radius = radius;
            this.density = density;
            body.setColor(fill);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(density);
            contact.setStyle(Paint.Style.STROKE);
            contact.setStrokeWidth(0.5f * density);
            contact.setColor(0x40000000);
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            edge.setShader(new LinearGradient(0, bounds.top, 0, bounds.bottom,
                    new int[] {0x66ffffff, 0x14ffffff, 0x0a000000, 0x14ffffff, 0x33ffffff},
                    new float[] {0f, 0.14f, 0.5f, 0.86f, 1f}, Shader.TileMode.CLAMP));
        }

        @Override
        public void draw(Canvas canvas) {
            rect.set(getBounds());
            float corner = Math.min(radius, rect.height() / 2);
            canvas.drawRoundRect(rect, corner, corner, body);
            rect.inset(0.25f * density, 0.25f * density);
            canvas.drawRoundRect(rect, corner, corner, contact);
            rect.inset(0.6f * density, 0.6f * density);
            canvas.drawRoundRect(rect, corner, corner, edge);
        }

        @Override
        public void getOutline(Outline outline) {
            outline.setRoundRect(getBounds(),
                    Math.min(radius, getBounds().height() / 2f));
        }

        @Override public void setAlpha(int alpha) { body.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { body.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}