package com.msku.ceng.docaudio.ai;

import android.os.Handler;
import android.os.Looper;

import com.msku.ceng.docaudio.BuildConfig;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Asks an AI model (Gemini, through its OpenAI compatible API) for the meaning of a word in the user's language, using the
 * sentence the word sits in and the sentences around it as context.
 */
public final class WordTranslator {

    public enum Error { NO_KEY, NETWORK, FAILED }

    public interface Callback {
        /** Called on the main thread with the translation. */
        void onResult(String translation);

        /** Called on the main thread when no translation could be made. */
        void onError(Error error);
    }

    private static final String ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions";
    private static final String SYSTEM_PROMPT = "You translate one word into %1$s, as it is used in its "
            + "sentence. Answer with the %1$s translation only: one to three short options separated by "
            + "commas, no explanation. If the word is already %1$s, give a short %1$s meaning instead.";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    // Repeated requests for the same word in the same sentence are answered without the network.
    private static final Map<String, String> CACHE = new HashMap<>();

    private WordTranslator() { }

    public static boolean isConfigured() {
        return !BuildConfig.GEMINI_API_KEY.isEmpty();
    }

    /** @param language English name of the language to translate into, for example "Turkish" */
    public static void translate(String word, String previous, String sentence, String next, String language,
                                 Callback callback) {
        if (!isConfigured()) {
            callback.onError(Error.NO_KEY);
            return;
        }
        final String cacheKey = language + "\n" + word + "\n" + sentence;
        synchronized (CACHE) {
            String cached = CACHE.get(cacheKey);
            if (cached != null) {
                callback.onResult(cached);
                return;
            }
        }
        EXECUTOR.execute(() -> {
            try {
                String result = request(word, previous, sentence, next, language);
                synchronized (CACHE) {
                    CACHE.put(cacheKey, result);
                }
                MAIN.post(() -> callback.onResult(result));
            } catch (IOException e) {
                MAIN.post(() -> callback.onError(Error.NETWORK));
            } catch (JSONException | RuntimeException e) {
                MAIN.post(() -> callback.onError(Error.FAILED));
            }
        });
    }

    private static String request(String word, String previous, String sentence, String next, String language)
            throws IOException, JSONException {
        StringBuilder prompt = new StringBuilder();
        if (previous != null && !previous.isEmpty()) prompt.append("Previous sentence: ").append(previous).append('\n');
        prompt.append("Sentence: ").append(sentence).append('\n');
        if (next != null && !next.isEmpty()) prompt.append("Next sentence: ").append(next).append('\n');
        prompt.append("Word: ").append(word).append('\n');
        prompt.append(language).append(" translation of the word as used here:");

        JSONObject body = new JSONObject();
        body.put("model", BuildConfig.GEMINI_MODEL);
        body.put("temperature", 0.2);
        // Leaves room for thinking, which Gemini may count as part of the answer.
        body.put("max_tokens", 500);
        body.put("reasoning_effort", "minimal");
        body.put("messages", new JSONArray()
                .put(new JSONObject().put("role", "system").put("content", String.format(SYSTEM_PROMPT, language)))
                .put(new JSONObject().put("role", "user").put("content", prompt.toString())));

        String response;
        try {
            response = post(body.toString());
        } catch (BadRequestException e) {
            // Some models do not accept this reasoning_effort; try again without it.
            body.remove("reasoning_effort");
            response = post(body.toString());
        }
        JSONObject message = new JSONObject(response).getJSONArray("choices").getJSONObject(0).getJSONObject("message");
        String translation = message.isNull("content") ? "" : clean(message.getString("content"));
        if (translation.isEmpty()) throw new JSONException("Empty answer");
        return translation;
    }

    private static class BadRequestException extends IOException { }

    private static String post(String json) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(ENDPOINT).openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setRequestProperty("Authorization", "Bearer " + BuildConfig.GEMINI_API_KEY);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(json.getBytes(StandardCharsets.UTF_8));
            }
            int code = connection.getResponseCode();
            if (code == 400) throw new BadRequestException();
            if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
            return read(connection.getInputStream());
        } finally {
            connection.disconnect();
        }
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        while ((count = in.read(buffer)) != -1) {
            out.write(buffer, 0, count);
        }
        return out.toString("UTF-8");
    }

    // Drops a reasoning block some models add, and the quotes or full stop around the answer.
    private static String clean(String content) {
        String text = content.replaceAll("(?s)<think>.*?</think>", "").trim();
        text = text.replaceAll("^[\"'“”‘’]+|[\"'“”‘’.]+$", "");
        return text.trim();
    }
}
