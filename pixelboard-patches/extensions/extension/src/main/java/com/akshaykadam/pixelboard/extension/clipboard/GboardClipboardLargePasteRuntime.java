package com.akshaykadam.pixelboard.extension.clipboard;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.inputmethodservice.InputMethodService;
import android.util.Log;
import android.view.View;
import android.view.inputmethod.InputConnection;
import android.widget.Toast;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

/** Pastes large clips through the editor, because commitText cannot carry them over Binder. */
public final class GboardClipboardLargePasteRuntime {

    private static final String TAG = "PixelBoardClipboard";
    private static final int LARGE_TEXT_LENGTH = 100_000;

    private GboardClipboardLargePasteRuntime() {
    }

    /** Replaces Gboard's InputConnection.commitText calls, including the suggestion chip. */
    public static boolean commitText(InputConnection connection, CharSequence text, int cursor) {
        if (text != null && text.length() > LARGE_TEXT_LENGTH
                && paste(null, connection, text.toString())) {
            return true;
        }
        return connection.commitText(text, cursor);
    }

    /** Runs after Gboard's bind, which restores its own listener for ordinary clips. */
    static void bind(View view, Object item) {
        String text = textOf(item);
        if (text == null || text.length() <= LARGE_TEXT_LENGTH) {
            return;
        }
        view.post(() -> view.setOnClickListener(clicked -> {
            if (!paste(clicked.getContext(), null, text)) {
                Toast.makeText(clicked.getContext(), "Clip is too large to paste",
                        Toast.LENGTH_SHORT).show();
            }
        }));
    }

    private static String textOf(Object item) {
        if (item == null) {
            return null;
        }
        for (Class<?> c = item.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Method method = c.getDeclaredMethod("i");
                method.setAccessible(true);
                Object value = method.invoke(item);
                return value instanceof String ? (String) value : null;
            } catch (NoSuchMethodException ignored) {
            } catch (Throwable t) {
                Log.w(TAG, "Failed to read clip text", t);
                return null;
            }
        }
        return null;
    }

    private static boolean paste(Context context, InputConnection target, String text) {
        try {
            InputMethodService service = findService(context);
            InputConnection connection = target != null || service == null
                    ? target : service.getCurrentInputConnection();
            if (service == null || connection == null) {
                Log.w(TAG, "No input connection for large paste");
                return false;
            }
            ClipboardManager manager =
                    (ClipboardManager) service.getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData current = manager.getPrimaryClip();
            CharSequence copied = current == null || current.getItemCount() == 0
                    ? null
                    : current.getItemAt(0).getText();
            if (copied == null || !text.contentEquals(copied)) {
                manager.setPrimaryClip(ClipData.newPlainText("clip", text));
            }
            // Like commitText, replace any composing text or selection before inserting.
            connection.commitText("", 1);
            return connection.performContextMenuAction(android.R.id.paste);
        } catch (Throwable t) {
            Log.w(TAG, "Failed to paste large clip", t);
            return false;
        }
    }

    private static InputMethodService findService(Context context) throws Exception {
        for (Context c = context; c instanceof ContextWrapper; c = ((ContextWrapper) c).getBaseContext()) {
            if (c instanceof InputMethodService) {
                return (InputMethodService) c;
            }
        }
        Class<?> threadClass = Class.forName("android.app.ActivityThread");
        Object thread = threadClass.getMethod("currentActivityThread").invoke(null);
        Field servicesField = threadClass.getDeclaredField("mServices");
        servicesField.setAccessible(true);
        for (Object service : ((Map<?, ?>) servicesField.get(thread)).values()) {
            if (service instanceof InputMethodService) {
                return (InputMethodService) service;
            }
        }
        return null;
    }
}