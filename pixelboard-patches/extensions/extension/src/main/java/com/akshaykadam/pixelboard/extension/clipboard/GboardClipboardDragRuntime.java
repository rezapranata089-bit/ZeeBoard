package com.akshaykadam.pixelboard.extension.clipboard;

import android.graphics.Rect;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.PathInterpolator;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** Hold a pinned card, then move it to reorder. A hold without movement keeps Gboard's popup. */
final class GboardClipboardDragRuntime {

    private static final Map<View, Object> ITEMS = new WeakHashMap<>();
    private static final long LIFT_MS = 140L;
    private static final long SETTLE_MS = 280L;
    private static final float LIFT_SCALE = 1.06f;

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
        if (ITEMS.put(view, item) == null) {
            view.setOnTouchListener(new DragListener());
        }
    }

    private static void reset(View view) {
        view.animate().cancel();
        view.setTranslationX(0f);
        view.setTranslationY(0f);
        view.setTranslationZ(0f);
        view.setScaleX(1f);
        view.setScaleY(1f);
        view.setAlpha(1f);
    }

    /** Glides a card from its current offset into its slot. */
    private static void settle(View view) {
        view.animate()
                .translationX(0f)
                .translationY(0f)
                .translationZ(0f)
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(SETTLE_MS)
                .setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f))
                .start();
    }

    /** Reorders the data, then animates every card from its old place to its new one. */
    private static void reorder(ViewGroup parent, View dragged, Object item, Object destination) {
        Map<Object, int[]> before = new IdentityHashMap<>();
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            Object bound = ITEMS.get(child);
            if (bound != null && child.getVisibility() == View.VISIBLE) {
                int[] location = new int[2];
                child.getLocationOnScreen(location);
                before.put(bound, location);
            }
        }
        reset(dragged);
        GboardClipboardTabsRuntime.moveItem(parent.getContext(), item, destination);
        parent.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                parent.getViewTreeObserver().removeOnPreDrawListener(this);
                for (int i = 0; i < parent.getChildCount(); i++) {
                    View child = parent.getChildAt(i);
                    Object bound = ITEMS.get(child);
                    int[] old = bound == null ? null : before.get(bound);
                    if (old == null || child.getVisibility() != View.VISIBLE) {
                        continue;
                    }
                    reset(child);
                    int[] now = new int[2];
                    child.getLocationOnScreen(now);
                    child.setTranslationX(old[0] - now[0]);
                    child.setTranslationY(old[1] - now[1]);
                    if (bound == item) {
                        child.setTranslationZ(24f);
                        child.setScaleX(LIFT_SCALE);
                        child.setScaleY(LIFT_SCALE);
                    }
                    settle(child);
                }
                return true;
            }
        });
    }

    private static final class DragListener implements View.OnTouchListener {
        private float downX;
        private float downY;
        private boolean armed;
        private boolean dragging;
        private boolean swallow;
        private View target;
        private Runnable arm;

        @Override
        public boolean onTouch(View view, MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    reset(view);
                    downX = event.getRawX();
                    downY = event.getRawY();
                    armed = false;
                    dragging = false;
                    swallow = false;
                    // Claim the gesture up front so Gboard's swipe-to-delete cannot start.
                    allowParent(view, false);
                    view.setPressed(true);
                    arm = () -> {
                        armed = true;
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                        view.animate()
                                .translationZ(24f)
                                .scaleX(LIFT_SCALE)
                                .scaleY(LIFT_SCALE)
                                .setDuration(LIFT_MS)
                                .start();
                    };
                    view.postDelayed(arm, ViewConfiguration.getLongPressTimeout());
                    // Consuming DOWN keeps Gboard's long-press popup from opening mid-gesture.
                    return true;
                case MotionEvent.ACTION_MOVE:
                    return move(view, event.getRawX(), event.getRawY());
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    return finish(view, event.getActionMasked() == MotionEvent.ACTION_UP);
                default:
                    return true;
            }
        }

        private static void allowParent(View view, boolean allow) {
            if (view.getParent() != null) {
                view.getParent().requestDisallowInterceptTouchEvent(!allow);
            }
        }

        private boolean move(View view, float x, float y) {
            if (swallow) {
                return true;
            }
            float dx = x - downX;
            float dy = y - downY;
            if (!dragging) {
                int slop = ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
                if (Math.hypot(dx, dy) <= slop) {
                    return true;
                }
                if (!armed) {
                    view.removeCallbacks(arm);
                    view.setPressed(false);
                    swallow = true;
                    if (Math.abs(dy) > Math.abs(dx)) {
                        allowParent(view, true);
                    }
                    return true;
                }
                dragging = true;
                view.setPressed(false);
                view.setAlpha(0.96f);
            }
            view.setTranslationX(dx);
            view.setTranslationY(dy);
            highlight(findTarget(view, Math.round(x), Math.round(y)));
            return true;
        }

        private boolean finish(View view, boolean drop) {
            view.removeCallbacks(arm);
            view.setPressed(false);
            boolean held = armed;
            armed = false;
            if (!dragging) {
                boolean tapped = drop && !swallow;
                swallow = false;
                settle(view);
                if (tapped && held) {
                    view.performLongClick();
                } else if (tapped) {
                    view.performClick();
                }
                return true;
            }
            dragging = false;
            Object dragged = ITEMS.get(view);
            View destinationView = target;
            Object destination = drop && destinationView != null
                    ? ITEMS.get(destinationView)
                    : null;
            highlight(null);
            if (dragged != null && destination != null && view.getParent() instanceof ViewGroup) {
                reorder((ViewGroup) view.getParent(), view, dragged, destination);
            } else {
                settle(view);
            }
            return true;
        }

        private void highlight(View next) {
            if (target == next) {
                return;
            }
            if (target != null) {
                target.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(LIFT_MS).start();
            }
            target = next;
            if (next != null) {
                next.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                next.animate().scaleX(0.92f).scaleY(0.92f).alpha(0.6f).setDuration(LIFT_MS).start();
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
