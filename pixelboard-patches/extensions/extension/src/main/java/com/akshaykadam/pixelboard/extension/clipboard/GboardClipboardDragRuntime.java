package com.akshaykadam.pixelboard.extension.clipboard;

import android.graphics.Rect;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import java.util.Map;
import java.util.WeakHashMap;

/** Hold a pinned card, then move it to reorder. A hold without movement keeps Gboard's popup. */
final class GboardClipboardDragRuntime {

    private static final Map<View, Object> ITEMS = new WeakHashMap<>();

    private GboardClipboardDragRuntime() {
    }

    static void bind(View view, Object item) {
        if (item == null) {
            if (ITEMS.remove(view) != null) {
                view.setOnTouchListener(null);
                reset(view);
            }
            return;
        }
        ITEMS.put(view, item);
        view.setOnTouchListener(new DragListener());
    }

    private static void reset(View view) {
        view.setTranslationX(0f);
        view.setTranslationY(0f);
        view.setTranslationZ(0f);
        view.setScaleX(1f);
        view.setScaleY(1f);
    }

    private static final class DragListener implements View.OnTouchListener {
        private float downX;
        private float downY;
        private boolean armed;
        private boolean dragging;
        private View target;
        private Runnable arm;

        @Override
        public boolean onTouch(View view, MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getRawX();
                    downY = event.getRawY();
                    armed = false;
                    dragging = false;
                    arm = () -> {
                        armed = true;
                        if (view.getParent() != null) {
                            view.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                    };
                    view.postDelayed(arm, ViewConfiguration.getLongPressTimeout());
                    return false;
                case MotionEvent.ACTION_MOVE:
                    return move(view, event.getRawX(), event.getRawY());
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    return finish(view, event.getActionMasked() == MotionEvent.ACTION_UP);
                default:
                    return dragging;
            }
        }

        private boolean move(View view, float x, float y) {
            float dx = x - downX;
            float dy = y - downY;
            if (!dragging) {
                int slop = ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
                if (Math.hypot(dx, dy) <= slop) {
                    return false;
                }
                if (!armed) {
                    view.removeCallbacks(arm);
                    return false;
                }
                dragging = true;
                view.setPressed(false);
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                GboardClipboardTabsRuntime.dismissPopup();
                view.setTranslationZ(24f);
                view.setScaleX(1.05f);
                view.setScaleY(1.05f);
            }
            view.setTranslationX(dx);
            view.setTranslationY(dy);
            highlight(findTarget(view, Math.round(x), Math.round(y)));
            return true;
        }

        private boolean finish(View view, boolean drop) {
            view.removeCallbacks(arm);
            armed = false;
            if (!dragging) {
                return false;
            }
            dragging = false;
            Object dragged = ITEMS.get(view);
            Object destination = drop && target != null ? ITEMS.get(target) : null;
            highlight(null);
            reset(view);
            if (dragged != null && destination != null) {
                GboardClipboardTabsRuntime.moveItem(view.getContext(), dragged, destination);
            }
            return true;
        }

        private void highlight(View next) {
            if (target == next) {
                return;
            }
            if (target != null) {
                target.setScaleX(1f);
                target.setScaleY(1f);
            }
            target = next;
            if (next != null) {
                next.setScaleX(0.94f);
                next.setScaleY(0.94f);
            }
        }

        private static View findTarget(View dragged, int x, int y) {
            if (!(dragged.getParent() instanceof ViewGroup)) {
                return null;
            }
            ViewGroup parent = (ViewGroup) dragged.getParent();
            Rect bounds = new Rect();
            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                if (child == dragged || child.getVisibility() != View.VISIBLE
                        || !ITEMS.containsKey(child)) {
                    continue;
                }
                int[] location = new int[2];
                child.getLocationOnScreen(location);
                bounds.set(location[0], location[1],
                        location[0] + child.getWidth(), location[1] + child.getHeight());
                if (bounds.contains(x, y)) {
                    return child;
                }
            }
            return null;
        }
    }
}