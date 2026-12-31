package com.akshaykadam.pixelboard.extension.translate;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Full screen settings for the AI translate backends. */
public final class GboardGeminiTranslateDialog {
    private static final String[][] PRESETS = {
            {"Santai", "Gunakan gaya santai seperti chat teman."},
            {"Formal", "Gunakan gaya formal dan sopan."},
            {"Gen Z", "Gunakan gaya gaul Gen Z yang natural."},
    };

    private GboardGeminiTranslateDialog() {
    }

    /** colors: dialog, card, stroke, primary text, secondary text, accent, field. */
    public static void show(Activity activity, int[] colors) {
        SharedPreferences prefs = GboardGeminiTranslate.preferences(activity);
        Dialog dialog = new Dialog(activity, android.R.style.Theme_DeviceDefault_DayNight);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Context context = dialog.getContext();
        String[] gemini = {
                prefs.getString(GboardGeminiTranslate.KEY_API, ""),
                prefs.getString(GboardGeminiTranslate.KEY_MODEL, "")};

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(colors[6]);
        root.setFitsSystemWindows(true);

        LinearLayout bar = new LinearLayout(context);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(context, 4), dp(context, 8), dp(context, 16), dp(context, 8));
        TextView back = text(context, "←", 24, colors[3], false);
        back.setContentDescription("Kembali");
        back.setGravity(Gravity.CENTER);
        back.setOnClickListener(view -> dialog.dismiss());
        bar.addView(back, new LinearLayout.LayoutParams(dp(context, 48), dp(context, 48)));
        bar.addView(text(context, "AI Translate", 22, colors[3], false),
                new LinearLayout.LayoutParams(0, -2, 1f));
        Button save = button(context, "Simpan", colors[5], colors[6], colors[5]);
        bar.addView(save);
        root.addView(bar);

        LinearLayout page = new LinearLayout(context);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(context, 16), dp(context, 8), dp(context, 16), dp(context, 32));

        Switch enabled = new Switch(context);
        enabled.setText("Aktifkan AI Translate\nTampil di panel Translate");
        enabled.setTextColor(colors[3]);
        enabled.setTextSize(15);
        enabled.setPadding(dp(context, 16), dp(context, 16), dp(context, 16), dp(context, 16));
        enabled.setBackground(shape(context, colors[1], 0, 28));
        materialSwitch(enabled, colors);
        enabled.setChecked(prefs.getBoolean(GboardGeminiTranslate.KEY_ENABLED, false));
        add(page, enabled, 0);

        section(page, "Urutan provider", colors);
        add(page, text(context, "Geser ≡ untuk mengurutkan. Yang teratas dicoba lebih dulu, "
                + "sisanya jadi cadangan. Ketuk untuk mengubah.", 13, colors[4], false), 4);

        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackground(shape(context, colors[1], 0, 16));
        GradientDrawable divider = shape(context, colors[2], 0, 0);
        divider.setSize(1, dp(context, 1));
        list.setDividerDrawable(divider);
        list.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        add(page, list, 12);

        boolean hasGemini = false;
        try {
            JSONArray saved = new JSONArray(
                    prefs.getString(GboardGeminiTranslate.KEY_PROVIDERS, "[]"));
            for (int i = 0; i < saved.length(); i++) {
                JSONObject item = saved.getJSONObject(i);
                hasGemini |= item.optBoolean("gemini");
                addRow(activity, list, item, gemini, colors);
            }
        } catch (JSONException ignored) {
            // Start with an empty list when the saved value cannot be read.
        }
        if (!hasGemini) {
            JSONObject item = new JSONObject();
            try {
                item.put("gemini", true);
            } catch (JSONException ignored) {
                // A boolean is always a valid JSON value.
            }
            View row = addRow(activity, list, item, gemini, colors);
            list.removeView(row);
            list.addView(row, 0);
        }
        refresh(list, gemini);

        Button addProvider = button(context, "+ Tambah provider", colors[6], colors[5], colors[2]);
        addProvider.setOnClickListener(
                view -> edit(activity, list, null, gemini, colors));
        add(page, addProvider, 12);

        section(page, "Gaya terjemahan", colors);
        EditText prompt = input(context, "Contoh: santai seperti chat teman",
                prefs.getString(GboardGeminiTranslate.KEY_PROMPT,
                        GboardGeminiTranslate.DEFAULT_PROMPT), colors);
        prompt.setSingleLine(false);
        prompt.setMinLines(3);
        prompt.setGravity(Gravity.TOP | Gravity.START);

        LinearLayout segments = new LinearLayout(context);
        segments.setPadding(dp(context, 1), dp(context, 1), dp(context, 1), dp(context, 1));
        segments.setBackground(shape(context, 0, colors[2], 24));
        TextView[] options = new TextView[PRESETS.length];
        Runnable highlight = () -> {
            for (int i = 0; i < options.length; i++) {
                boolean selected = PRESETS[i][1].contentEquals(prompt.getText());
                options[i].setText((selected ? "✓ " : "") + PRESETS[i][0]);
                options[i].setBackground(shape(context,
                        selected ? (colors[5] & 0x00ffffff) | 0x40000000 : 0, 0, 23));
            }
        };
        for (int i = 0; i < PRESETS.length; i++) {
            String value = PRESETS[i][1];
            options[i] = text(context, PRESETS[i][0], 14, colors[3], true);
            options[i].setGravity(Gravity.CENTER);
            options[i].setOnClickListener(view -> prompt.setText(value));
            segments.addView(options[i],
                    new LinearLayout.LayoutParams(0, dp(context, 44), 1f));
        }
        prompt.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence value, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence value, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable value) {
                highlight.run();
            }
        });
        highlight.run();
        add(page, segments, 12);
        add(page, prompt, 12);

        Button test = button(context, "Tes API", colors[1], colors[5], colors[1]);
        add(page, test, 24);
        TextView result = text(context, "", 13, colors[4], false);
        result.setTextIsSelectable(true);
        add(page, result, 8);
        test.setOnClickListener(view -> testApi(activity, gemini[0], gemini[1],
                collect(list), prompt.getText().toString().trim(), test, result));

        add(page, text(context, "Bahasa tujuan mengikuti panel Translate. Teks dikirim ke "
                + "provider AI, jadi jangan terjemahkan data rahasia.",
                12, colors[4], false), 16);

        save.setOnClickListener(view -> {
            String providers = collect(list);
            prefs.edit()
                    .putBoolean(GboardGeminiTranslate.KEY_ENABLED, enabled.isChecked())
                    .putString(GboardGeminiTranslate.KEY_API, gemini[0])
                    .putString(GboardGeminiTranslate.KEY_PROVIDERS, providers)
                    .putString(GboardGeminiTranslate.KEY_MODEL, gemini[1])
                    .putString(GboardGeminiTranslate.KEY_PROMPT,
                            prompt.getText().toString().trim())
                    .apply();
            boolean empty = GboardGeminiTranslate.targets(
                    gemini[0], gemini[1], providers).isEmpty();
            Toast.makeText(activity, enabled.isChecked() && empty
                    ? "Isi minimal satu provider lengkap" : "Pengaturan disimpan",
                    Toast.LENGTH_SHORT).show();
            dialog.dismiss();
        });

        ScrollView scroll = new ScrollView(context);
        scroll.addView(page);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        dialog.setContentView(root);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(-1, -1);
            window.setBackgroundDrawable(new ColorDrawable(colors[6]));
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }

    private static View addRow(Activity activity, LinearLayout list, JSONObject item,
            String[] gemini, int[] colors) {
        Context context = list.getContext();
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 72));
        row.setPadding(dp(context, 16), dp(context, 8), dp(context, 4), dp(context, 8));
        row.setTag(item);
        row.setBackground(ripple(context, colors[1], 0, colors[5], 16));
        row.setOnClickListener(view -> edit(activity, list, row, gemini, colors));

        TextView number = text(context, "", 14, colors[5], true);
        row.addView(number, new LinearLayout.LayoutParams(dp(context, 28), -2));
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(text(context, "", 16, colors[3], false));
        labels.addView(text(context, "", 13, colors[4], false));
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView handle = text(context, "≡", 24, colors[4], false);
        handle.setContentDescription("Geser untuk mengurutkan");
        handle.setGravity(Gravity.CENTER);
        float[] startY = {0};
        handle.setOnTouchListener((view, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                startY[0] = event.getRawY();
                list.requestDisallowInterceptTouchEvent(true);
                row.setTranslationZ(dp(context, 8));
            } else if (action == MotionEvent.ACTION_MOVE) {
                float moved = event.getRawY() - startY[0];
                int index = list.indexOfChild(row);
                int next = index + (moved > 0 ? 1 : -1);
                View other = list.getChildAt(next);
                if (other != null && Math.abs(moved) > other.getHeight() / 2f) {
                    // Move the neighbour, because detaching the dragged row ends the gesture.
                    list.removeViewAt(next);
                    list.addView(other, index);
                    float shift = moved > 0 ? other.getHeight() : -other.getHeight();
                    startY[0] += shift;
                    moved -= shift;
                    refresh(list, gemini);
                }
                row.setTranslationY(moved);
            } else if (action == MotionEvent.ACTION_UP
                    || action == MotionEvent.ACTION_CANCEL) {
                row.setTranslationY(0);
                row.setTranslationZ(0);
            }
            return true;
        });
        row.addView(handle, new LinearLayout.LayoutParams(dp(context, 48), dp(context, 48)));
        list.addView(row);
        return row;
    }

    private static void refresh(LinearLayout list, String[] gemini) {
        for (int i = 0; i < list.getChildCount(); i++) {
            LinearLayout row = (LinearLayout) list.getChildAt(i);
            JSONObject item = (JSONObject) row.getTag();
            boolean isGemini = item.optBoolean("gemini");
            String keys = isGemini ? gemini[0] : item.optString("keys");
            String model = isGemini ? gemini[1] : item.optString("model");
            String endpoint = item.optString("endpoint");
            String host = Uri.parse(endpoint).getHost();
            int count = 0;
            for (String key : keys.split("[\\s,;]+")) {
                if (!key.isEmpty()) {
                    count++;
                }
            }
            boolean ready = count > 0 && !model.isEmpty()
                    && (isGemini || !endpoint.isEmpty());
            LinearLayout labels = (LinearLayout) row.getChildAt(1);
            ((TextView) row.getChildAt(0)).setText(String.valueOf(i + 1));
            ((TextView) labels.getChildAt(0)).setText(
                    isGemini ? "Google Gemini" : host != null ? host : "Provider kustom");
            ((TextView) labels.getChildAt(1)).setText(ready
                    ? model.replace("models/", "") + " • " + count + " key"
                    : "Belum lengkap");
        }
    }

    private static void edit(Activity activity, LinearLayout list, View row,
            String[] gemini, int[] colors) {
        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        Context context = builder.getContext();
        JSONObject item = row == null ? new JSONObject() : (JSONObject) row.getTag();
        boolean isGemini = item.optBoolean("gemini");

        LinearLayout form = new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(context, 24), dp(context, 8), dp(context, 24), 0);

        EditText endpoint = input(context, "https://contoh.com/v1",
                item.optString("endpoint"), colors);
        EditText modelName = input(context, "Nama model", item.optString("model"), colors);
        EditText keys = input(context, "Pisahkan dengan koma",
                isGemini ? gemini[0] : item.optString("keys"), colors);
        keys.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        Button picker = button(context, gemini[1].isEmpty() ? "Pilih model" : gemini[1],
                colors[1], colors[3], colors[2]);
        picker.setTag(gemini[1]);
        picker.setOnClickListener(view -> loadModels(activity, null, keys, picker, null));
        Button fetch = button(context, "Pilih model", colors[1], colors[5], colors[2]);
        fetch.setTag("");
        fetch.setOnClickListener(
                view -> loadModels(activity, endpoint, keys, fetch, modelName));

        if (!isGemini) {
            add(form, text(context, "Base URL", 13, colors[4], false), 8);
            add(form, endpoint, 4);
        }
        add(form, text(context, "API key", 13, colors[4], false), 12);
        add(form, keys, 4);
        CheckBox reveal = new CheckBox(context);
        reveal.setText("Tampilkan key");
        reveal.setOnCheckedChangeListener((view, checked) -> {
            keys.setInputType(InputType.TYPE_CLASS_TEXT | (checked
                    ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    : InputType.TYPE_TEXT_VARIATION_PASSWORD));
            keys.setSelection(keys.length());
        });
        add(form, reveal, 4);
        add(form, text(context, "Model", 13, colors[4], false), 12);
        add(form, isGemini ? picker : modelName, 4);
        if (!isGemini) {
            add(form, fetch, 8);
        }
        CheckBox first = new CheckBox(context);
        first.setText("Jadikan prioritas pertama");
        add(form, first, 8);

        ScrollView scroll = new ScrollView(context);
        scroll.addView(form);
        builder.setTitle(isGemini ? "Google Gemini"
                        : row == null ? "Tambah provider" : "Ubah provider")
                .setView(scroll)
                .setNegativeButton("Batal", null)
                .setPositiveButton("Selesai", (dialog, which) -> {
                    String key = keys.getText().toString().trim();
                    View target = row;
                    if (isGemini) {
                        gemini[0] = key;
                        gemini[1] = (String) picker.getTag();
                    } else {
                        String url = endpoint.getText().toString().trim();
                        String model = modelName.getText().toString().trim();
                        if (row == null && (url + model + key).isEmpty()) {
                            return;
                        }
                        try {
                            item.put("endpoint", url).put("model", model).put("keys", key);
                        } catch (JSONException ignored) {
                            // Plain strings are always valid JSON values.
                        }
                        if (target == null) {
                            target = addRow(activity, list, item, gemini, colors);
                        }
                    }
                    if (first.isChecked()) {
                        list.removeView(target);
                        list.addView(target, 0);
                    }
                    refresh(list, gemini);
                });
        if (!isGemini && row != null) {
            builder.setNeutralButton("Hapus", (dialog, which) -> {
                list.removeView(row);
                refresh(list, gemini);
            });
        }
        AlertDialog popup = builder.show();
        Window window = popup.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(shape(context, colors[6], 0, 28));
        }
        int[] buttons = {AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE,
                AlertDialog.BUTTON_NEUTRAL};
        for (int which : buttons) {
            Button action = popup.getButton(which);
            if (action != null) {
                action.setTextColor(colors[5]);
            }
        }
    }

    private static String collect(LinearLayout list) {
        JSONArray result = new JSONArray();
        for (int i = 0; i < list.getChildCount(); i++) {
            result.put((JSONObject) list.getChildAt(i).getTag());
        }
        return result.toString();
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static GradientDrawable shape(Context context, int fill, int stroke, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(context, radius));
        if (stroke != 0) {
            shape.setStroke(dp(context, 1), stroke);
        }
        return shape;
    }

    private static RippleDrawable ripple(Context context, int fill, int stroke, int accent,
            int radius) {
        return new RippleDrawable(
                ColorStateList.valueOf((accent & 0x00ffffff) | 0x33000000),
                shape(context, fill, stroke, radius), shape(context, -1, 0, radius));
    }

    private static void materialSwitch(Switch toggle, int[] colors) {
        Context context = toggle.getContext();
        StateListDrawable track = new StateListDrawable();
        StateListDrawable thumb = new StateListDrawable();
        int[][] states = {{android.R.attr.state_checked}, {}};
        for (int i = 0; i < states.length; i++) {
            boolean on = i == 0;
            GradientDrawable pill = shape(context, on ? colors[5] : colors[6],
                    on ? colors[5] : colors[4], 16);
            pill.setSize(dp(context, 52), dp(context, 32));
            track.addState(states[i], pill);
            GradientDrawable dot = shape(context, on ? colors[6] : colors[4], 0, 16);
            dot.setSize(dp(context, on ? 24 : 16), dp(context, on ? 24 : 16));
            thumb.addState(states[i], new InsetDrawable(dot, dp(context, on ? 4 : 8)));
        }
        toggle.setThumbTintList(null);
        toggle.setTrackTintList(null);
        toggle.setTrackDrawable(track);
        toggle.setThumbDrawable(thumb);
        toggle.setSwitchMinWidth(dp(context, 52));
    }

    private static TextView text(Context context, String value, int size, int color,
            boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return view;
    }

    private static void section(LinearLayout page, String title, int[] colors) {
        add(page, text(page.getContext(), title, 14, colors[5], true), 28);
    }

    private static void add(LinearLayout parent, View child, int topMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(parent.getContext(), topMargin);
        parent.addView(child, params);
    }

    private static EditText input(Context context, String hint, String value, int[] colors) {
        EditText input = new EditText(context);
        input.setHint(hint);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setText(value);
        input.setTextColor(colors[3]);
        input.setHintTextColor(colors[4]);
        input.setTextSize(15);
        input.setBackground(shape(context, colors[1], colors[2], 8));
        input.setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 14));
        return input;
    }

    private static Button button(Context context, String label, int fill, int textColor,
            int stroke) {
        Button button = new Button(context);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(textColor);
        button.setStateListAnimator(null);
        button.setMinHeight(dp(context, 48));
        button.setPadding(dp(context, 24), 0, dp(context, 24), 0);
        button.setBackground(ripple(context, fill, stroke, textColor, 24));
        return button;
    }

    private static void testApi(Activity activity, String keys, String model, String providers,
            String style, Button test, TextView output) {
        List<GboardGeminiTranslate.Target> targets =
                GboardGeminiTranslate.targets(keys, model, providers);
        if (targets.isEmpty()) {
            output.setText("Isi minimal satu API lengkap dulu.");
            return;
        }
        test.setEnabled(false);
        test.setText("Menguji…");
        output.setText("Menguji " + targets.size() + " API…");
        new Thread(() -> {
            StringBuilder report = new StringBuilder();
            for (GboardGeminiTranslate.Target target : targets) {
                long start = System.currentTimeMillis();
                try {
                    target.translate(style, "Halo, apa kabar?");
                    report.append("✅ ").append(target.label).append(" (")
                            .append(System.currentTimeMillis() - start).append(" ms)\n");
                } catch (Exception error) {
                    report.append("❌ ").append(target.label).append(": ")
                            .append(GboardGeminiTranslate.describe(error)).append('\n');
                }
                String progress = report.toString();
                activity.runOnUiThread(() -> output.setText(progress));
            }
            activity.runOnUiThread(() -> {
                test.setEnabled(true);
                test.setText("Tes API");
            });
        }).start();
    }

    private static void loadModels(Activity activity, EditText endpoint, EditText apiKey,
            Button model, EditText target) {
        String key = apiKey.getText().toString().trim().split("[\\s,;]+", 2)[0];
        String url = endpoint == null ? null : endpoint.getText().toString().trim();
        if (key.isEmpty() || (url != null && url.isEmpty())) {
            Toast.makeText(activity, url == null ? "Isi API key dulu"
                    : "Isi Base URL dan API key dulu", Toast.LENGTH_SHORT).show();
            return;
        }
        model.setEnabled(false);
        model.setText("Memuat model...");
        new Thread(() -> {
            try {
                List<String> models = url == null
                        ? GboardGeminiTranslate.listModels(key)
                        : GboardGeminiTranslate.listProviderModels(url, key);
                activity.runOnUiThread(() -> {
                    restore(model);
                    if (activity.isFinishing()) {
                        return;
                    }
                    if (models.isEmpty()) {
                        Toast.makeText(activity, "Daftar model kosong",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String[] names = models.toArray(new String[0]);
                    new AlertDialog.Builder(activity)
                            .setTitle("Pilih model")
                            .setItems(names, (dialog, which) -> {
                                if (target != null) {
                                    target.setText(names[which]);
                                } else {
                                    model.setTag(names[which]);
                                    model.setText(names[which]);
                                }
                            })
                            .show();
                });
            } catch (Exception error) {
                activity.runOnUiThread(() -> restore(model));
                GboardGeminiTranslate.toast(
                        "Gagal memuat model. " + GboardGeminiTranslate.describe(error));
            }
        }).start();
    }

    private static void restore(Button model) {
        String selected = (String) model.getTag();
        model.setEnabled(true);
        model.setText(selected.isEmpty() ? "Pilih model" : selected);
    }
}
