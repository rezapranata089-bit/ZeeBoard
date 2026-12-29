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
        apiKey.setHint("Tempel API key Gemini");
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
                (String) model.getTag(), prompt.getText().toString().trim(), test, testResult));

        ScrollView scroll = new ScrollView(context);
        scroll.addView(panel);

        AlertDialog dialog = builder.setView(scroll)
                .setPositiveButton("Simpan", (ignored, which) -> {
                    String key = apiKey.getText().toString().trim();
                    String selected = (String) model.getTag();
                    prefs.edit()
                            .putBoolean(GboardGeminiTranslate.KEY_ENABLED, enabled.isChecked())
                            .putString(GboardGeminiTranslate.KEY_API, key)
                            .putString(GboardGeminiTranslate.KEY_MODEL, selected)
                            .putString(GboardGeminiTranslate.KEY_PROMPT,
                                    prompt.getText().toString().trim())
                            .apply();
                    if (enabled.isChecked() && (key.isEmpty() || selected.isEmpty())) {
                        Toast.makeText(activity, "API key dan model wajib diisi",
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

    private static void testApi(Activity activity, String key, String model, String style,
            Button test, TextView output) {
        if (key.isEmpty() || model.isEmpty()) {
            output.setText("Isi API key dan pilih model dulu.");
            return;
        }
        test.setEnabled(false);
        test.setText("Menguji…");
        output.setText("Menghubungi Gemini, mohon tunggu…");
        new Thread(() -> {
            long start = System.currentTimeMillis();
            String message;
            try {
                String translated = GboardGeminiTranslate.translate(
                        key, model, style, "Halo, apa kabar?");
                message = "✅ API berfungsi ("
                        + (System.currentTimeMillis() - start) + " ms)\nHasil: " + translated;
            } catch (Exception error) {
                message = "❌ " + GboardGeminiTranslate.describe(error);
            }
            String finalMessage = message;
            activity.runOnUiThread(() -> {
                test.setEnabled(true);
                test.setText("Tes API");
                output.setText(finalMessage);
            });
        }).start();
    }

    private static void loadModels(Activity activity, EditText apiKey, Button model) {
        String key = apiKey.getText().toString().trim();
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