package com.msku.ceng.docaudio.data;

import android.accounts.Account;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.WorkerThread;

import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.ClearTokenRequest;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.Scope;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.msku.ceng.docaudio.util.Documents;

import java.io.File;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Keeps the files of the books in the user's Google Drive. A book that could not be uploaded still works on
 * this phone, and is tried again the next time the app opens.
 */
public final class BookSync {

    public enum State {
        /** On this phone and in Drive, or a built-in sample. */
        SAVED,
        UPLOADING,
        /** Not in Drive: there is no connection or no permission, or Drive is full. */
        ONLY_HERE,
        /** Not on this phone; {@link #download} gets it. */
        NOT_HERE,
        DOWNLOADING,
        /** It could not be downloaded for now. */
        FAILED,
        /** Neither on this phone nor in Drive. */
        MISSING
    }

    private static final String TAG = "BookSync";
    private static final String PREFS = "bookSync";
    private static final String KEY_ASKED = "asked";
    /** The Drive ids of removed books whose files are still to be deleted. */
    private static final String KEY_TO_DELETE = "toDelete";
    private static final int AUTHORIZE_SECONDS = 30;

    // A download does not have to wait for a large upload.
    private static final ExecutorService uploads = Executors.newSingleThreadExecutor();
    private static final ExecutorService downloads = Executors.newSingleThreadExecutor();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Set<Runnable> observers = new CopyOnWriteArraySet<>();

    // By docKey. The value of a download is its percentage.
    private static final Set<String> uploading = ConcurrentHashMap.newKeySet();
    private static final Map<String, Integer> downloading = new ConcurrentHashMap<>();
    private static final Set<String> failed = ConcurrentHashMap.newKeySet();
    private static final Set<String> missing = ConcurrentHashMap.newKeySet();

    // Goes up when the user signs out. Work that was started before belongs to nobody any more.
    private static volatile int session;

    private BookSync() { }

    private static boolean isOver(int startedIn) {
        return startedIn != session || FirebaseAuth.getInstance().getCurrentUser() == null;
    }

    /** Calls the observer on the main thread when the state of a book or the progress of a download changes. */
    public static void observe(Runnable observer) {
        observers.add(observer);
    }

    public static void stopObserving(Runnable observer) {
        observers.remove(observer);
    }

    private static void changed() {
        main.post(() -> {
            for (Runnable observer : observers) observer.run();
        });
    }

    public static State stateOf(Context context, Book book) {
        if (book.isSample()) return State.SAVED;
        if (BookFiles.find(context, book.docKey) != null) {
            if (book.driveId != null) return State.SAVED;
            return uploading.contains(book.docKey) ? State.UPLOADING : State.ONLY_HERE;
        }
        if (downloading.containsKey(book.docKey)) return State.DOWNLOADING;
        if (failed.contains(book.docKey)) return State.FAILED;
        return missing.contains(book.docKey) ? State.MISSING : State.NOT_HERE;
    }

    /** How much of a book has been downloaded, from 0 to 100. */
    public static int percentOf(String docKey) {
        Integer percent = downloading.get(docKey);
        return percent == null ? 0 : percent;
    }

    // ---- Permission ----

    /** Asks for access to Drive. The result has a resolution to show when the user has not given it yet. */
    public static Task<AuthorizationResult> authorize(Context context) {
        AuthorizationRequest.Builder request = AuthorizationRequest.builder()
                .setRequestedScopes(Collections.singletonList(new Scope(DriveFiles.SCOPE)));
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user != null && user.getEmail() != null) request.setAccount(new Account(user.getEmail(), "com.google"));
        return Identity.getAuthorizationClient(context).authorize(request.build());
    }

    /** Whether the user has already said yes or no. After a no, only the book's own screen asks again. */
    public static boolean hasAsked(Context context) {
        return prefs(context).getBoolean(KEY_ASKED, false);
    }

    public static void setAsked(Context context) {
        prefs(context).edit().putBoolean(KEY_ASKED, true).apply();
    }

    // Works without the user, so it fails when they have not given access.
    private static DriveFiles connect(Context app) throws IOException {
        try {
            AuthorizationResult result = Tasks.await(authorize(app), AUTHORIZE_SECONDS, TimeUnit.SECONDS);
            if (result.hasResolution() || result.getAccessToken() == null) throw new IOException("No access to Drive");
            return new DriveFiles(result.getAccessToken());
        } catch (ExecutionException | TimeoutException e) {
            throw new IOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }

    // A token that Drive refuses has to be thrown away, or the next try would get the same one.
    private static void onProblem(Context app, DriveFiles drive, Exception e) {
        Log.w(TAG, "Drive", e);
        if (drive != null && e instanceof DriveFiles.HttpException
                && ((DriveFiles.HttpException) e).code == HttpURLConnection.HTTP_UNAUTHORIZED) {
            Identity.getAuthorizationClient(app)
                    .clearToken(ClearTokenRequest.builder().setToken(drive.token).build());
        }
    }

    // ---- To Drive ----

    /** Uploads the books that are only on this phone, and deletes the files of removed books. */
    public static void sync(Context context) {
        final Context app = context.getApplicationContext();
        final int startedIn = session;
        uploads.execute(() -> {
            DriveFiles drive = null;
            List<Book> waiting = new ArrayList<>();
            try {
                waiting.addAll(onlyHere(app));
                Set<String> toDelete = toDelete(app);
                if (waiting.isEmpty() && toDelete.isEmpty()) return;
                for (Book book : waiting) uploading.add(book.docKey);
                changed();
                drive = connect(app);
                for (String id : toDelete) {
                    if (isOver(startedIn)) return;
                    drive.delete(id);
                    setToDelete(app, id, false);
                }
                for (Book book : waiting) {
                    if (isOver(startedIn)) return;
                    upload(app, drive, book, startedIn);
                }
            } catch (IOException | RuntimeException e) {
                onProblem(app, drive, e);
            } finally {
                for (Book book : waiting) uploading.remove(book.docKey);
                changed();
            }
        });
    }

    private static void upload(Context app, DriveFiles drive, Book book, int startedIn) throws IOException {
        File file = BookFiles.find(app, book.docKey);
        if (file == null) return;
        String id = drive.upload(file, book.docKey, book.title + "." + book.kind.toLowerCase(Locale.ROOT),
                Documents.mimeTypeOf(book.kind));
        boolean removed = Store.get(app).book(book.docKey) == null;
        // After signing out no book is found any more. The file in Drive has to stay then.
        if (isOver(startedIn)) return;
        // The user may have removed the book in the meantime.
        if (removed) drive.delete(id);
        else Store.get(app).setDriveId(book.docKey, id);
    }

    /** The books whose file would be lost with this phone. */
    @WorkerThread
    public static List<Book> onlyHere(Context context) {
        List<Book> books = new ArrayList<>();
        for (Book book : Store.get(context).books()) {
            if (!book.isSample() && book.driveId == null && BookFiles.find(context, book.docKey) != null) {
                books.add(book);
            }
        }
        return books;
    }

    /** Deletes the files of a book that has been removed from the library, here and in Drive. */
    public static void delete(Context context, Book book) {
        BookFiles.delete(context, book.docKey);
        if (book.driveId == null) return;
        setToDelete(context, book.driveId, true);
        sync(context);
    }

    private static Set<String> toDelete(Context context) {
        return new HashSet<>(prefs(context).getStringSet(KEY_TO_DELETE, Collections.emptySet()));
    }

    private static synchronized void setToDelete(Context context, String id, boolean wanted) {
        Set<String> ids = toDelete(context);
        if (wanted) ids.add(id);
        else ids.remove(id);
        prefs(context).edit().putStringSet(KEY_TO_DELETE, ids).apply();
    }

    // ---- From Drive ----

    /** Gets the file of a book that is not on this phone. */
    public static void download(Context context, Book book) {
        final Context app = context.getApplicationContext();
        final String docKey = book.docKey;
        final int startedIn = session;
        if (downloading.putIfAbsent(docKey, 0) != null) return;
        failed.remove(docKey);
        missing.remove(docKey);
        changed();
        downloads.execute(() -> {
            DriveFiles drive = null;
            try {
                drive = connect(app);
                String id = book.driveId != null ? book.driveId : drive.find(docKey);
                if (id == null) {
                    missing.add(docKey);
                    return;
                }
                drive.download(id, (in, length) -> BookFiles.save(app, docKey, book.kind, in, bytes -> {
                    if (isOver(startedIn)) throw new IllegalStateException("Signed out");
                    int percent = length <= 0 ? 0 : (int) (bytes * 100 / length);
                    if (!Integer.valueOf(percent).equals(downloading.put(docKey, percent))) changed();
                }));
                if (isOver(startedIn)) {
                    BookFiles.delete(app, docKey);
                    return;
                }
                if (book.driveId == null) Store.get(app).setDriveId(docKey, id);
            } catch (IOException | RuntimeException e) {
                if (isOver(startedIn)) return;
                onProblem(app, drive, e);
                boolean gone = e instanceof BookFiles.OtherFileException || e instanceof DriveFiles.HttpException
                        && ((DriveFiles.HttpException) e).code == HttpURLConnection.HTTP_NOT_FOUND;
                (gone ? missing : failed).add(docKey);
                // The file is uploaded again once the user has chosen it.
                if (gone) Store.get(app).setDriveId(docKey, null);
            } finally {
                downloading.remove(docKey);
                changed();
            }
        });
    }

    /** Forgets everything about the user who signs out, and removes their books from the phone. */
    public static void reset(Context context) {
        session++;
        prefs(context).edit().clear().apply();
        failed.clear();
        missing.clear();
        BookFiles.deleteAll(context);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
