package com.akshaykadam.pixelboard.extension.translate;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputType;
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
            {"Santai", "Terjemahkan ke bahasa Inggris dengan gaya santai seperti chat teman."},
            {"Formal", "Terjemahkan ke bahasa Inggris dengan gaya formal dan sopan."},
            {"Indonesia", "Terjemahkan ke bahasa Indonesia yang natural."},
    };

    private GboardGeminiTranslateDialog() {
    }

    public static void show(Activity activity) {
        SharedPreferences prefs = GboardGeminiTranslate.preferences(activity);
        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        Context context = builder.getContext();
        int padding = Math.round(20 * context.getResources().getDisplayMetrics().density);

        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(padding, padding / 2, padding, 0);

        Switch enabled = new Switch(context);
        enabled.setText("Pakai Gemini di panel Translate");
        enabled.setChecked(prefs.getBoolean(GboardGeminiTranslate.KEY_ENABLED, false));
        panel.addView(enabled);

        EditText apiKey = new EditText(context);
        apiKey.setHint("API key Gemini");
        apiKey.setSingleLine(true);
        apiKey.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        apiKey.setText(prefs.getString(GboardGeminiTranslate.KEY_API, ""));
        panel.addView(apiKey);

        Button model = new Button(context);
        model.setAllCaps(false);
        String savedModel = prefs.getString(GboardGeminiTranslate.KEY_MODEL, "");
        model.setTag(savedModel);
        model.setText(savedModel.isEmpty() ? "Pilih model" : savedModel);
        panel.addView(model);

        Button test = new Button(context);
        test.setAllCaps(false);
        test.setText("Tes API");
        panel.addView(test);

        TextView testResult = new TextView(context);
        testResult.setTextIsSelectable(true);
        panel.addView(testResult);

        EditText prompt = new EditText(context);
        prompt.setHint("Prompt gaya terjemahan");
        prompt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        prompt.setMinLines(3);
        prompt.setText(prefs.getString(
                GboardGeminiTranslate.KEY_PROMPT, GboardGeminiTranslate.DEFAULT_PROMPT));

        LinearLayout presets = new LinearLayout(context);
        for (String[] preset : PRESETS) {
            Button button = new Button(context);
            button.setAllCaps(false);
            button.setText(preset[0]);
            button.setOnClickListener(view -> prompt.setText(preset[1]));
            presets.addView(button, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        panel.addView(presets);
        panel.addView(prompt);

        TextView note = new TextView(context);
        note.setText("Bahasa tujuan mengikuti prompt, bukan pilihan bahasa di panel. "
                + "Teks dikirim ke Google, jadi jangan terjemahkan data rahasia.");
        panel.addView(note);

        model.setOnClickListener(view -> loadModels(activity, apiKey, model));
        test.setOnClickListener(view -> testApi(activity, apiKey.getText().toString().trim(),
                (String) model.getTag(), prompt.getText().toString().trim(), test, testResult));

        ScrollView scroll = new ScrollView(context);
        scroll.addView(panel);

        builder.setTitle("Gemini Translate")
                .setView(scroll)
                .setPositiveButton("Simpan", (dialog, which) -> {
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