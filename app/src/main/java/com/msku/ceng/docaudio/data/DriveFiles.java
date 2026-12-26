package com.msku.ceng.docaudio.data;

import android.net.Uri;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * The "DocAudio" folder in the user's Google Drive, through the Drive REST API. The app only has access to the
 * files it has put there itself. Every call uses the network, so none of this is for the main thread.
 */
final class DriveFiles {

    static final String SCOPE = "https://www.googleapis.com/auth/drive.file";

    private static final String SERVER = "https://www.googleapis.com";
    private static final String FILES = SERVER + "/drive/v3/files";
    private static final String UPLOAD = SERVER + "/upload/drive/v3/files?uploadType=resumable";
    private static final String FOLDER_NAME = "DocAudio";
    private static final String FOLDER_TYPE = "application/vnd.google-apps.folder";
    /** The property that says which book a file belongs to, see {@link Book#docKey}. */
    private static final String DOC_KEY = "docKey";
    private static final int TIMEOUT_MS = 30_000;

    /** An answer other than success. */
    static final class HttpException extends IOException {
        final int code;

        HttpException(int code, String message) {
            super(code + " " + message);
            this.code = code;
        }
    }

    interface Reader {
        /** @param length the size in bytes, or -1 when it is not known */
        void read(InputStream in, long length) throws IOException;
    }

    final String token;

    /** @param token an access token for {@link #SCOPE} */
    DriveFiles(String token) {
        this.token = token;
    }

    /** The id of the file of a book, or null when it is not there. */
    @Nullable
    String find(String docKey) throws IOException {
        return findFirst("appProperties has { key='" + DOC_KEY + "' and value='" + docKey + "' }");
    }

    /** Puts a book into the folder, unless it is there already, and returns the id of its file. */
    String upload(File file, String docKey, String name, String mimeType) throws IOException {
        String existing = find(docKey);
        if (existing != null) return existing;
        try {
            JSONObject about = new JSONObject()
                    .put("name", name)
                    .put("parents", new JSONArray().put(folder()))
                    .put("appProperties", new JSONObject().put(DOC_KEY, docKey));
            HttpURLConnection start = open("POST", UPLOAD);
            start.setRequestProperty("X-Upload-Content-Type", mimeType);
            start.setRequestProperty("X-Upload-Content-Length", String.valueOf(file.length()));
            sendJson(start, about);
            String session = start.getHeaderField("Location");
            if (session == null) throw new IOException("Drive gave no address for the upload");

            HttpURLConnection upload = open("PUT", session);
            upload.setRequestProperty("Content-Type", mimeType);
            upload.setDoOutput(true);
            upload.setFixedLengthStreamingMode(file.length());
            try (InputStream in = new FileInputStream(file); OutputStream out = upload.getOutputStream()) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            }
            return new JSONObject(answer(upload)).getString("id");
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    void download(String id, Reader reader) throws IOException {
        HttpURLConnection connection = open("GET", FILES + "/" + Uri.encode(id) + "?alt=media");
        // Without compression the size is known, which the progress bar needs.
        connection.setRequestProperty("Accept-Encoding", "identity");
        try {
            check(connection);
            try (InputStream in = connection.getInputStream()) {
                reader.read(in, connection.getContentLengthLong());
            }
        } finally {
            connection.disconnect();
        }
    }

    void delete(String id) throws IOException {
        try {
            answer(open("DELETE", FILES + "/" + Uri.encode(id)));
        } catch (HttpException e) {
            // The user has deleted it already.
            if (e.code != HttpURLConnection.HTTP_NOT_FOUND) throw e;
        }
    }

    private String folder() throws IOException, JSONException {
        String existing = findFirst("mimeType='" + FOLDER_TYPE + "'");
        if (existing != null) return existing;
        HttpURLConnection connection = open("POST", FILES);
        return new JSONObject(sendJson(connection, new JSONObject()
                .put("name", FOLDER_NAME).put("mimeType", FOLDER_TYPE))).getString("id");
    }

    @Nullable
    private String findFirst(String query) throws IOException {
        String answer = answer(open("GET", FILES + "?pageSize=1&fields=files(id)&q="
                + Uri.encode(query + " and trashed=false")));
        try {
            JSONArray files = new JSONObject(answer).getJSONArray("files");
            return files.length() == 0 ? null : files.getJSONObject(0).getString("id");
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    private HttpURLConnection open(String method, String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(TIMEOUT_MS);
        connection.setReadTimeout(TIMEOUT_MS);
        connection.setRequestProperty("Authorization", "Bearer " + token);
        return connection;
    }

    private static String sendJson(HttpURLConnection connection, JSONObject body) throws IOException {
        byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
        connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        connection.setDoOutput(true);
        connection.setFixedLengthStreamingMode(bytes.length);
        try (OutputStream out = connection.getOutputStream()) {
            out.write(bytes);
        }
        return answer(connection);
    }

    private static String answer(HttpURLConnection connection) throws IOException {
        try {
            check(connection);
            try (InputStream in = connection.getInputStream()) {
                return readAll(in);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static void check(HttpURLConnection connection) throws IOException {
        int code = connection.getResponseCode();
        if (code >= 200 && code < 300) return;
        InputStream error = connection.getErrorStream();
        throw new HttpException(code, error == null ? "" : readAll(error));
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8 * 1024];
        int read;
        while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
        return out.toString("UTF-8");
    }
}
