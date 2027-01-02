package com.akshaykadam.pixelboard.extension.clipboard;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Splits the clipboard into Recent and Pinned sub-pages without touching adapter data. */
public final class GboardClipboardTabsRuntime {

    private static final String TAG = "PixelBoardClipboard";

    private static final Map<View, int[]> ORIGINAL_SIZE = new WeakHashMap<>();
    private static final Map<View, Boolean> HIDDEN = new WeakHashMap<>();
    private static final Map<View, Segment> SEGMENTS = new WeakHashMap<>();

    private static String itemsFieldName;
    private static String idFieldName;
    private static String isPinnedMethodName;
    private static String notifyMethodName;

    private static WeakReference<Object> adapterRef = new WeakReference<>(null);
    private static WeakReference<View> headerRef = new WeakReference<>(null);
    private static WeakReference<Object> keyboardRef = new WeakReference<>(null);
    private static final String ORDER_PREFS = "pixelboard_clipboard_order";
    private static final String ORDER_KEY = "pinned_ids";
    private static boolean showPinned;
    private static boolean normalMode = true;
    private static boolean bindHooked;

    private GboardClipboardTabsRuntime() {
    }

    static void setKeyboard(Object keyboard) {
        keyboardRef = new WeakReference<>(keyboard);
    }

    /** Closes Gboard's long-press popup once a drag starts. */
    static void dismissPopup() {
        Object keyboard = keyboardRef.get();
        if (keyboard == null) {
            return;
        }
        try {
            keyboard.getClass().getMethod("I").invoke(keyboard);
        } catch (Throwable t) {
            Log.w(TAG, "Failed to dismiss clipboard popup", t);
        }
    }

    @SuppressWarnings("unchecked")
    static void moveItem(Context context, Object dragged, Object destination) {
        Object adapter = adapterRef.get();
        if (adapter == null) {
            return;
        }
        try {
            List<Object> items = (List<Object>) readField(adapter, itemsFieldName);
            int from = items.indexOf(dragged);
            int to = items.indexOf(destination);
            if (from < 0 || to < 0 || from == to) {
                return;
            }
            items.remove(from);
            items.add(to, dragged);
            StringBuilder order = new StringBuilder();
            for (Object item : items) {
                if (isPinnedClip(item)) {
                    order.append(idOf(item)).append(',');
                }
            }
            context.getSharedPreferences(ORDER_PREFS, Context.MODE_PRIVATE)
                    .edit().putString(ORDER_KEY, order.toString()).apply();
            refresh();
        } catch (Throwable t) {
            Log.w(TAG, "Failed to move pinned clip", t);
        }
    }

    /** Restores the saved pinned order; newly pinned clips stay first. */
    @SuppressWarnings("unchecked")
    private static void applySavedOrder(Object adapter) {
        View header = headerRef.get();
        if (header == null || itemsFieldName == null) {
            return;
        }
        String saved = header.getContext()
                .getSharedPreferences(ORDER_PREFS, Context.MODE_PRIVATE)
                .getString(ORDER_KEY, "");
        if (saved.isEmpty()) {
            return;
        }
        try {
            List<String> order = Arrays.asList(saved.split(","));
            List<Object> items = (List<Object>) readField(adapter, itemsFieldName);
            List<Integer> slots = new ArrayList<>();
            List<Object> pinned = new ArrayList<>();
            for (int i = 0; i < items.size(); i++) {
                if (isPinnedClip(items.get(i))) {
                    slots.add(i);
                    pinned.add(items.get(i));
                }
            }
            pinned.sort((a, b) -> Integer.compare(rankOf(order, a), rankOf(order, b)));
            for (int i = 0; i < slots.size(); i++) {
                items.set(slots.get(i), pinned.get(i));
            }
        } catch (Throwable t) {
            Log.w(TAG, "Failed to restore pinned order", t);
        }
    }

    private static int rankOf(List<String> order, Object item) {
        try {
            return order.indexOf(Long.toString(idOf(item)));
        } catch (Exception e) {
            return -1;
        }
    }

    private static long idOf(Object item) throws Exception {
        return ((Number) readField(item, idFieldName)).longValue();
    }

    private static boolean isPinnedClip(Object item) throws Exception {
        return item != null && idOf(item) >= 0L && isPinned(item);
    }

    /** Gives hidden clips Gboard's cheap section-header view type instead of a full card. */
    public static int resolveViewType(int position, int viewType) {
        Object adapter = adapterRef.get();
        if (!showPinned || adapter == null || itemsFieldName == null) {
            return viewType;
        }
        try {
            Object rawItems = readField(adapter, itemsFieldName);
            if (!(rawItems instanceof List)) {
                return viewType;
            }
            List<?> items = (List<?>) rawItems;
            if (position < 0 || position >= items.size() || items.get(position) == null) {
                return viewType;
            }
            Object item = items.get(position);
            long id = ((Number) readField(item, idFieldName)).longValue();
            // 3 is a header holder; Gboard's bind does nothing when it receives a clip.
            return id >= 0L && !isPinned(item) ? 3 : viewType;
        } catch (Throwable t) {
            Log.w(TAG, "Failed to resolve clipboard view type", t);
            return viewType;
        }
    }

    /** Gboard offsets the popup by column; middle columns would push its buttons off screen. */
    public static void alignPopupColumn(Object popup) {
        try {
            Field countField = popup.getClass().getField("d");
            Field columnField = popup.getClass().getField("e");
            int count = countField.getInt(popup);
            int column = columnField.getInt(popup);
            if (count > 2 && column > 0 && column < count - 1) {
                columnField.setInt(popup, 0);
            }
        } catch (Throwable t) {
            Log.w(TAG, "Failed to align clipboard popup", t);
        }
    }

    public static int resolveColumnCount(int columns) {
        return Math.max(columns, 3);
    }

    static void configure(String items, String id, String isPinned, String notifyChanged) {
        itemsFieldName = items;
        idFieldName = id;
        isPinnedMethodName = isPinned;
        notifyMethodName = notifyChanged;
    }

    static void attach(View header, Object adapter) {
        headerRef = new WeakReference<>(header);
        adapterRef = new WeakReference<>(adapter);
        showPinned = false;
        normalMode = true;
        header.post(() -> {
            ensureSegment();
            refresh();
        });
    }

    static void setNormalMode(boolean normal) {
        normalMode = normal;
        ensureSegment();
    }

    static void onDataChanged() {
        View header = headerRef.get();
        if (header != null && bindHooked) {
            header.post(GboardClipboardTabsRuntime::refresh);
        }
    }

    public static void onItemBound(Object adapter, Object holder, int position) {
        if (adapter == null || holder == null || itemsFieldName == null) {
            return;
        }
        try {
            View itemView = findItemView(holder);
            Object rawItems = readField(adapter, itemsFieldName);
            if (itemView == null || !(rawItems instanceof List)) {
                return;
            }
            adapterRef = new WeakReference<>(adapter);
            List<?> items = (List<?>) rawItems;
            boolean hide = false;
            if (position >= 0 && position < items.size() && items.get(position) != null) {
                Object item = items.get(position);
                long id = ((Number) readField(item, idFieldName)).longValue();
                // Negative ids are Gboard's own section headers, replaced by the segments.
                hide = id < 0L || isPinned(item) != showPinned;
            }
            HIDDEN.put(itemView, hide);
            GboardClipboardLargePasteRuntime.bind(itemView,
                    position >= 0 && position < items.size() ? items.get(position) : null);
            GboardClipboardDragRuntime.bind(itemView,
                    showPinned && !hide && position >= 0 && position < items.size()
                            ? items.get(position)
                            : null);
            if (itemView.getLayoutParams() != null) {
                applyVisibility(itemView);
            } else {
                itemView.post(() -> applyVisibility(itemView));
            }
            if (!bindHooked) {
                bindHooked = true;
                itemView.post(GboardClipboardTabsRuntime::ensureSegment);
            }
        } catch (Throwable t) {
            Log.w(TAG, "Failed to filter clipboard item", t);
        }
    }

    private static boolean isPinned(Object item) throws Exception {
        for (Class<?> c = item.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Method method = c.getDeclaredMethod(isPinnedMethodName);
                method.setAccessible(true);
                return Boolean.TRUE.equals(method.invoke(item));
            } catch (NoSuchMethodException ignored) {
            }
        }
        return false;
    }

    private static Object readField(Object target, String name) throws Exception {
        for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field field = c.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static View findItemView(Object holder) throws IllegalAccessException {
        View found = null;
        for (Class<?> c = holder.getClass(); c != null; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                int modifiers = field.getModifiers();
                if (field.getType() == View.class
                        && Modifier.isPublic(modifiers)
                        && !Modifier.isStatic(modifiers)) {
                    found = (View) field.get(holder);
                }
            }
        }
        return found;
    }

    private static void applyVisibility(View view) {
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (params == null) {
            return;
        }
        ViewGroup.MarginLayoutParams margins = params instanceof ViewGroup.MarginLayoutParams
                ? (ViewGroup.MarginLayoutParams) params
                : null;
        int[] original = ORIGINAL_SIZE.get(view);
        if (Boolean.TRUE.equals(HIDDEN.get(view))) {
            if (original != null && params.height == 0 && view.getVisibility() == View.INVISIBLE) {
                return;
            }
            if (original == null) {
                ORIGINAL_SIZE.put(view, new int[] {
                        params.height,
                        view.getMinimumHeight(),
                        margins == null ? 0 : margins.topMargin,
                        margins == null ? 0 : margins.bottomMargin,
                });
            }
            params.height = 0;
            view.setMinimumHeight(0);
            if (margins != null) {
                margins.topMargin = 0;
                margins.bottomMargin = 0;
            }
            view.setVisibility(View.INVISIBLE);
        } else if (original != null) {
            params.height = original[0];
            view.setMinimumHeight(original[1]);
            if (margins != null) {
                margins.topMargin = original[2];
                margins.bottomMargin = original[3];
            }
            view.setVisibility(View.VISIBLE);
            ORIGINAL_SIZE.remove(view);
        } else {
            return;
        }
        view.setLayoutParams(params);
    }

    private static void refresh() {
        Object adapter = adapterRef.get();
        if (adapter == null || notifyMethodName == null || !bindHooked) {
            return;
        }
        applySavedOrder(adapter);
        for (Class<?> c = adapter.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Method method = c.getDeclaredMethod(notifyMethodName);
                method.setAccessible(true);
                method.invoke(adapter);
                return;
            } catch (NoSuchMethodException ignored) {
            } catch (Throwable t) {
                Log.w(TAG, "Failed to refresh clipboard tabs", t);
                return;
            }
        }
    }

    private static void ensureSegment() {
        View header = headerRef.get();
        if (header == null || !bindHooked) {
            return;
        }
        Segment segment = SEGMENTS.get(header);
        if (segment == null) {
            TextView title = findTitle(header);
            if (title == null || !(title.getParent() instanceof ViewGroup)) {
                return;
            }
            segment = createSegment(header.getContext(), title);
            ViewGroup parent = (ViewGroup) title.getParent();
            ViewGroup.LayoutParams trackParams = title.getLayoutParams();
            if (parent instanceof FrameLayout) {
                float density = parent.getResources().getDisplayMetrics().density;
                FrameLayout.LayoutParams centered = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        Math.round(36 * density),
                        Gravity.CENTER_VERTICAL);
                centered.setMarginStart(Math.round(8 * density));
                centered.setMarginEnd(Math.round(8 * density));
                trackParams = centered;
            }
            parent.addView(segment.track, parent.indexOfChild(title) + 1, trackParams);
            SEGMENTS.put(header, segment);
        }
        segment.title.setVisibility(normalMode ? View.GONE : View.VISIBLE);
        segment.track.setVisibility(normalMode ? View.VISIBLE : View.GONE);
        styleTabs(segment);
    }

    private static Segment createSegment(Context context, TextView title) {
        LinearLayout track = new LinearLayout(context);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setGravity(Gravity.CENTER_VERTICAL);
        int inset = Math.round(3 * context.getResources().getDisplayMetrics().density);
        track.setPadding(inset, inset, inset, inset);
        Segment segment = new Segment(
                track, title, createTab(context, "Recent"), createTab(context, "Pinned"));
        segment.recent.setOnClickListener(view -> select(segment, false));
        segment.pinned.setOnClickListener(view -> select(segment, true));
        track.addView(segment.recent,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        track.addView(segment.pinned,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        return segment;
    }

    private static TextView createTab(Context context, String label) {
        TextView tab = new TextView(context);
        tab.setText(label);
        tab.setGravity(Gravity.CENTER);
        tab.setSingleLine(true);
        tab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tab.setIncludeFontPadding(false);
        return tab;
    }

    private static void select(Segment segment, boolean pinned) {
        if (showPinned == pinned) {
            return;
        }
        showPinned = pinned;
        styleTabs(segment);
        refresh();
    }

    private static void styleTabs(Segment segment) {
        int color = segment.title.getCurrentTextColor();
        float radius = 100 * segment.track.getResources().getDisplayMetrics().density;
        segment.track.setBackground(pill((color & 0x00FFFFFF) | 0x14000000, radius));
        styleTab(segment.recent, !showPinned, color, radius);
        styleTab(segment.pinned, showPinned, color, radius);
    }

    private static void styleTab(TextView tab, boolean selected, int color, float radius) {
        tab.setTextColor(selected ? color : (color & 0x00FFFFFF) | 0x99000000);
        tab.setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
        tab.setBackground(selected ? pill((color & 0x00FFFFFF) | 0x2E000000, radius) : null);
        tab.setSelected(selected);
    }

    private static GradientDrawable pill(int color, float radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private static TextView findTitle(View root) {
        if (root instanceof TextView) {
            return (TextView) root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findTitle(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static final class Segment {
        final LinearLayout track;
        final TextView title;
        final TextView recent;
        final TextView pinned;

        Segment(LinearLayout track, TextView title, TextView recent, TextView pinned) {
            this.track = track;
            this.title = title;
            this.recent = recent;
            this.pinned = pinned;
        }
    }
}