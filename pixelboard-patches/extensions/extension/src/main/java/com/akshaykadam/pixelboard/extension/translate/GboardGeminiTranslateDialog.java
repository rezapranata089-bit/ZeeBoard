package com.akshaykadam.pixelboard.extension.translate;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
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

/** Settings dialog for the Gemini translate backend. */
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
        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        Context context = builder.getContext();

        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(context, 16), dp(context, 20), dp(context, 16), dp(context, 4));
        panel.addView(text(context, "Gemini Translate", 22, colors[3], true));
        panel.addView(text(context, "Terjemahan dengan gaya pilihanmu", 13, colors[4], false));

        LinearLayout connection = card(context, panel, colors);
        Switch enabled = new Switch(context);
        enabled.setText("Aktifkan di panel Translate");
        enabled.setTextColor(colors[3]);
        enabled.setTextSize(15);
        enabled.setMinHeight(dp(context, 48));
        ColorStateList tint = new ColorStateList(
                new int[][] {{android.R.attr.state_checked}, {}},
                new int[] {colors[5], colors[4]});
        enabled.setThumbTintList(tint);
        enabled.setTrackTintList(tint);
        enabled.setChecked(prefs.getBoolean(GboardGeminiTranslate.KEY_ENABLED, false));
        connection.addView(enabled);

        connection.addView(text(context, "API key", 13, colors[4], false));
        EditText apiKey = new EditText(context);
        apiKey.setHint("API key Gemini, pisahkan dengan koma");
        apiKey.setSingleLine(true);
        apiKey.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        apiKey.setText(prefs.getString(GboardGeminiTranslate.KEY_API, ""));
        field(apiKey, colors);
        add(connection, apiKey, 4);

        TextView reveal = text(context, "Tampilkan key", 13, colors[5], true);
        reveal.setGravity(Gravity.END);
        reveal.setPadding(0, dp(context, 8), 0, dp(context, 8));
        reveal.setOnClickListener(view -> {
            boolean hidden = apiKey.getTransformationMethod() != null;
            apiKey.setTransformationMethod(
                    hidden ? null : PasswordTransformationMethod.getInstance());
            apiKey.setSelection(apiKey.length());
            reveal.setText(hidden ? "Sembunyikan key" : "Tampilkan key");
        });
        connection.addView(reveal);

        connection.addView(text(context, "Model", 13, colors[4], false));
        Button model = button(context, colors[6], colors[3], colors[2]);
        String savedModel = prefs.getString(GboardGeminiTranslate.KEY_MODEL, "");
        model.setTag(savedModel);
        model.setText(savedModel.isEmpty() ? "Pilih model" : savedModel);
        add(connection, model, 4);

        Button test = button(context, colors[1], colors[5], colors[5]);
        test.setText("Tes API");
        add(connection, test, 10);

        TextView testResult = text(context, "", 13, colors[4], false);
        testResult.setTextIsSelectable(true);
        add(connection, testResult, 6);

        LinearLayout providers = new LinearLayout(context);
        providers.setOrientation(LinearLayout.VERTICAL);
        add(panel, providers, 0);
        try {
            JSONArray saved = new JSONArray(
                    prefs.getString(GboardGeminiTranslate.KEY_PROVIDERS, "[]"));
            for (int i = 0; i < saved.length(); i++) {
                addProvider(providers, saved.getJSONObject(i), colors);
            }
        } catch (JSONException ignored) {
            // Start with an empty list when the saved value cannot be read.
        }
        boolean hasGemini = false;
        for (int i = 0; i < providers.getChildCount(); i++) {
            hasGemini |= ((EditText[]) providers.getChildAt(i).getTag()).length == 0;
        }
        if (!hasGemini) {
            JSONObject gemini = new JSONObject();
            try {
                gemini.put("gemini", true);
            } catch (JSONException ignored) {
                // A boolean is always a valid JSON value.
            }
            addProvider(providers, gemini, colors);
            move(providers, providers.getChildAt(providers.getChildCount() - 1),
                    -providers.getChildCount());
        }
        add(panel, text(context, "API dicoba dari urutan paling atas.", 12, colors[4], false), 8);
        Button addButton = button(context, colors[1], colors[5], colors[5]);
        addButton.setText("+ Tambah provider");
        addButton.setOnClickListener(
                view -> addProvider(providers, new JSONObject(), colors));
        add(panel, addButton, 12);

        LinearLayout styleCard = card(context, panel, colors);
        styleCard.addView(text(context, "Gaya terjemahan", 15, colors[3], true));

        EditText prompt = new EditText(context);
        prompt.setHint("Contoh: gaya santai seperti chat teman");
        prompt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        prompt.setMinLines(3);
        prompt.setGravity(Gravity.TOP | Gravity.START);
        prompt.setText(prefs.getString(
                GboardGeminiTranslate.KEY_PROMPT, GboardGeminiTranslate.DEFAULT_PROMPT));
        field(prompt, colors);

        LinearLayout presets = new LinearLayout(context);
        for (String[] preset : PRESETS) {
            Button chip = button(context, colors[6], colors[3], colors[2]);
            chip.setText(preset[0]);
            chip.setSingleLine(true);
            chip.setOnClickListener(view -> prompt.setText(preset[1]));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1f);
            params.setMargins(dp(context, 3), 0, dp(context, 3), 0);
            presets.addView(chip, params);
        }
        add(styleCard, presets, 10);
        add(styleCard, prompt, 10);

        add(panel, text(context, "Bahasa tujuan mengikuti panel Translate. "
                + "Teks dikirim ke Google, jadi jangan terjemahkan data rahasia.",
                12, colors[4], false), 12);

        model.setOnClickListener(view -> loadModels(activity, apiKey, model));
        test.setOnClickListener(view -> testApi(activity, apiKey.getText().toString().trim(),
                (String) model.getTag(), collect(providers),
                prompt.getText().toString().trim(), test, testResult));

        ScrollView scroll = new ScrollView(context);
        scroll.addView(panel);

        AlertDialog dialog = builder.setView(scroll)
                .setPositiveButton("Simpan", (ignored, which) -> {
                    String key = apiKey.getText().toString().trim();
                    String selected = (String) model.getTag();
                    prefs.edit()
                            .putBoolean(GboardGeminiTranslate.KEY_ENABLED, enabled.isChecked())
                            .putString(GboardGeminiTranslate.KEY_API, key)
                            .putString(GboardGeminiTranslate.KEY_PROVIDERS, collect(providers))
                            .putString(GboardGeminiTranslate.KEY_MODEL, selected)
                            .putString(GboardGeminiTranslate.KEY_PROMPT,
                                    prompt.getText().toString().trim())
                            .apply();
                    if (enabled.isChecked() && GboardGeminiTranslate.targets(
                            key, selected, collect(providers)).isEmpty()) {
                        Toast.makeText(activity, "Isi minimal satu API lengkap",
                                Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    rounded(context, colors[0], colors[2], 28));
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(colors[5]);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(colors[4]);
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static Drawable rounded(Context context, int fill, int stroke, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(context, radius));
        shape.setStroke(dp(context, 1), stroke);
        return shape;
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

    private static void add(LinearLayout parent, View child, int topMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(parent.getContext(), topMargin);
        parent.addView(child, params);
    }

    private static LinearLayout card(Context context, LinearLayout parent, int[] colors) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(context, colors[1], colors[2], 20));
        int padding = dp(context, 14);
        card.setPadding(padding, padding, padding, padding);
        add(parent, card, 14);
        return card;
    }

    private static void field(EditText input, int[] colors) {
        Context context = input.getContext();
        input.setTextColor(colors[3]);
        input.setHintTextColor(colors[4]);
        input.setTextSize(15);
        input.setBackground(rounded(context, colors[6], colors[2], 14));
        input.setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 12));
    }

    private static Button button(Context context, int fill, int textColor, int stroke) {
        Button button = new Button(context);
        button.setAllCaps(false);
        button.setTextColor(textColor);
        button.setStateListAnimator(null);
        button.setMinHeight(dp(context, 46));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x338AB4F8),
                rounded(context, fill, stroke, 23), null));
        return button;
    }

    private static void addProvider(LinearLayout list, JSONObject saved, int[] colors) {
        Context context = list.getContext();
        LinearLayout card = card(context, list, colors);
        boolean gemini = saved.optBoolean("gemini");
        card.addView(text(context, gemini ? "Gemini (key & model di atas)" : "Provider",
                15, colors[3], true));
        String[] names = {"endpoint", "model", "keys"};
        String[] hints = {"https://contoh.com/v1", "Nama model", "API key, pisahkan koma"};
        EditText[] inputs = new EditText[gemini ? 0 : names.length];
        for (int i = 0; i < inputs.length; i++) {
            EditText input = new EditText(context);
            input.setHint(hints[i]);
            input.setSingleLine(true);
            input.setInputType(InputType.TYPE_CLASS_TEXT | (i == 2
                    ? InputType.TYPE_TEXT_VARIATION_PASSWORD
                    : InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
            input.setText(saved.optString(names[i]));
            field(input, colors);
            add(card, input, 8);
            inputs[i] = input;
        }
        card.setTag(inputs);

        LinearLayout order = new LinearLayout(context);
        String[] labels = {"▲ Naik", "▼ Turun"};
        for (int i = 0; i < labels.length; i++) {
            int step = i == 0 ? -1 : 1;
            Button arrow = button(context, colors[6], colors[3], colors[2]);
            arrow.setText(labels[i]);
            arrow.setOnClickListener(view -> move(list, card, step));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1f);
            params.setMargins(dp(context, 3), 0, dp(context, 3), 0);
            order.addView(arrow, params);
        }
        add(card, order, 10);

        if (!gemini) {
            TextView remove = text(context, "Hapus provider", 13, 0xfff28b82, true);
            remove.setGravity(Gravity.END);
            remove.setPadding(0, dp(context, 10), 0, 0);
            remove.setOnClickListener(view -> list.removeView(card));
            card.addView(remove);
        }
    }

    private static void move(LinearLayout list, View card, int step) {
        int current = list.indexOfChild(card);
        int target = Math.max(0, Math.min(list.getChildCount() - 1, current + step));
        if (target != current) {
            list.removeViewAt(current);
            list.addView(card, target);
        }
    }

    private static String collect(LinearLayout list) {
        JSONArray result = new JSONArray();
        for (int i = 0; i < list.getChildCount(); i++) {
            EditText[] inputs = (EditText[]) list.getChildAt(i).getTag();
            try {
                if (inputs.length == 0) {
                    result.put(new JSONObject().put("gemini", true));
                    continue;
                }
                result.put(new JSONObject()
                        .put("endpoint", inputs[0].getText().toString().trim())
                        .put("model", inputs[1].getText().toString().trim())
                        .put("keys", inputs[2].getText().toString().trim()));
            } catch (JSONException ignored) {
                // Plain strings are always valid JSON values.
            }
        }
        return result.toString();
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

    private static void loadModels(Activity activity, EditText apiKey, Button model) {
        String key = apiKey.getText().toString().trim().split("[\\s,;]+")[0];
        if (key.isEmpty()) {
            Toast.makeText(activity, "Isi API key dulu", Toast.LENGTH_SHORT).show();
            return;
        }
        model.setEnabled(false);
        model.setText("Memuat model...");
        new Thread(() -> {
            try {
                List<String> models = GboardGeminiTranslate.listModels(key);
                activity.runOnUiThread(() -> {
                    restore(model);
                    if (activity.isFinishing() || models.isEmpty()) {
                        return;
                    }
                    String[] names = models.toArray(new String[0]);
                    new AlertDialog.Builder(activity)
                            .setTitle("Pilih model")
                            .setItems(names, (dialog, which) -> {
                                model.setTag(names[which]);
                                model.setText(names[which]);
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