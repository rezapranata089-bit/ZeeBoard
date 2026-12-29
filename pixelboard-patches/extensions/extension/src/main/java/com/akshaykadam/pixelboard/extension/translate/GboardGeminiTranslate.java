package com.akshaykadam.pixelboard.extension.translate;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import com.akshaykadam.pixelboard.extension.settings.GboardPatchesSettings;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Gemini backend and settings storage for the Translate panel. */
public final class GboardGeminiTranslate {
    static final String PREF_FILE = "zeeboard_gemini";
    static final String KEY_ENABLED = "enabled";
    static final String KEY_API = "api_key";
    static final String KEY_MODEL = "model";
    static final String KEY_PROMPT = "prompt";
    static final String DEFAULT_PROMPT =
            "Terjemahkan ke bahasa Inggris dengan gaya natural.";
    private static final String BASE_URL = "https://generativelanguage.googleapis.com/v1beta/";
    private static final String OUTPUT_RULE =
            "\nBalas hanya hasil terjemahan, tanpa penjelasan dan tanpa tanda kutip.";

    private GboardGeminiTranslate() {
    }

    static SharedPreferences preferences(Context context) {
        Context application = context.getApplicationContext();
        return (application != null ? application : context)
                .getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
    }

    static boolean isActive() {
        try {
            Context context = GboardPatchesSettings.resolveApplicationContext();
            if (context == null) {
                return false;
            }
            SharedPreferences prefs = preferences(context);
            return prefs.getBoolean(KEY_ENABLED, false)
                    && !prefs.getString(KEY_API, "").isEmpty()
                    && !prefs.getString(KEY_MODEL, "").isEmpty();
        } catch (Throwable ignored) {
            return false;
        }
    }

    static String translate(String text) throws IOException, JSONException {
        Context context = GboardPatchesSettings.resolveApplicationContext();
        if (context == null) {
            throw new IOException("Aplikasi belum siap");
        }
        SharedPreferences prefs = preferences(context);
        String prompt = prefs.getString(KEY_PROMPT, DEFAULT_PROMPT) + OUTPUT_RULE;

        JSONObject body = new JSONObject()
                .put("systemInstruction", content(prompt))
                .put("contents", new JSONArray().put(content(text).put("role", "user")));

        JSONObject response = request(
                BASE_URL + prefs.getString(KEY_MODEL, "") + ":generateContent",
                prefs.getString(KEY_API, ""),
                body.toString());

        StringBuilder result = new StringBuilder();
        JSONArray candidates = response.optJSONArray("candidates");
        JSONObject first = candidates == null ? null : candidates.optJSONObject(0);
        JSONObject answer = first == null ? null : first.optJSONObject("content");
        JSONArray parts = answer == null ? null : answer.optJSONArray("parts");
        for (int i = 0; parts != null && i < parts.length(); i++) {
            JSONObject part = parts.getJSONObject(i);
            if (!part.optBoolean("thought")) {
                result.append(part.optString("text"));
            }
        }
        String translated = result.toString().trim();
        if (translated.isEmpty()) {
            throw new IOException("Gemini tidak mengembalikan teks");
        }
        return translated;
    }

    static List<String> listModels(String apiKey) throws IOException, JSONException {
        List<String> models = new ArrayList<>();
        String pageToken = "";
        do {
            String url = BASE_URL + "models?pageSize=1000";
            if (!pageToken.isEmpty()) {
                url += "&pageToken=" + URLEncoder.encode(pageToken, "UTF-8");
            }
            JSONObject response = request(url, apiKey, null);
            JSONArray items = response.optJSONArray("models");
            for (int i = 0; items != null && i < items.length(); i++) {
                JSONObject model = items.getJSONObject(i);
                JSONArray methods = model.optJSONArray("supportedGenerationMethods");
                for (int j = 0; methods != null && j < methods.length(); j++) {
                    if ("generateContent".equals(methods.getString(j))) {
                        models.add(model.getString("name"));
                        break;
                    }
                }
            }
            pageToken = response.optString("nextPageToken");
        } while (!pageToken.isEmpty());
        return models;
    }

    static void toast(String message) {
        new Handler(Looper.getMainLooper()).post(() -> {
            Context context = GboardPatchesSettings.resolveApplicationContext();
            if (context != null) {
                Toast.makeText(context, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private static JSONObject content(String text) throws JSONException {
        return new JSONObject()
                .put("parts", new JSONArray().put(new JSONObject().put("text", text)));
    }

    private static JSONObject request(String url, String apiKey, String body)
            throws IOException, JSONException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setRequestProperty("x-goog-api-key", apiKey);
            if (body != null) {
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            int code = connection.getResponseCode();
            String text = read(code < 400 ? connection.getInputStream() : connection.getErrorStream());
            if (code >= 400) {
                String message = "HTTP " + code;
                try {
                    message += ": " + new JSONObject(text).getJSONObject("error").getString("message");
                } catch (JSONException ignored) {
                    // The status code is enough when the body is not JSON.
                }
                throw new IOException(message);
            }
            return new JSONObject(text);
        } finally {
            connection.disconnect();
        }
    }

    private static String read(InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        try (InputStream input = stream) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}