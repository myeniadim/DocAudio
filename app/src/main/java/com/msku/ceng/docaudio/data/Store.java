package com.msku.ceng.docaudio.data;

import android.content.Context;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.MainThread;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.Source;
import com.google.firebase.firestore.WriteBatch;
import com.msku.ceng.docaudio.R;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutionException;

/**
 * The books, notes and mind maps of the signed-in user, in Firestore under users/{uid}.
 *
 * <p>Everything is read from the copy Firestore keeps on the phone, so the app works without internet. Changes
 * go to that copy at once and to the cloud when there is a connection; nobody waits for that. Reading still
 * takes a moment, so it is not for the main thread.
 */
public final class Store {

    private static final String TAG = "Store";
    private static final String BOOKS = "books";
    private static final String NOTES = "notes";
    private static final String IDEAS = "ideas";

    /** Stands in for the user when nobody is signed in: nothing is found there and nothing can be saved. */
    private static final String NOBODY = "nobody";
    /** Firestore takes up to 500 changes at a time. */
    private static final int BATCH_SIZE = 400;

    private static Store instance;
    private static final Set<Runnable> observers = new CopyOnWriteArraySet<>();

    private final Context app;
    private final String uid;
    private final FirebaseFirestore db;
    private final DocumentReference user;
    private final List<ListenerRegistration> listeners = new ArrayList<>();

    private Store(Context app, String uid) {
        this.app = app;
        this.uid = uid;
        db = FirebaseFirestore.getInstance();
        user = db.collection("users").document(uid);
        if (NOBODY.equals(uid)) return;
        // Keeps the copy on the phone up to date with the user's other phones.
        for (CollectionReference collection : collections()) {
            listeners.add(collection.addSnapshotListener((snapshot, error) -> {
                if (error != null) Log.w(TAG, "Not up to date any more", error);
                else for (Runnable observer : observers) observer.run();
            }));
        }
    }

    public static synchronized Store get(Context context) {
        FirebaseUser signedIn = FirebaseAuth.getInstance().getCurrentUser();
        String uid = signedIn == null ? NOBODY : signedIn.getUid();
        if (instance == null || !instance.uid.equals(uid)) {
            stopListening();
            instance = new Store(context.getApplicationContext(), uid);
        }
        return instance;
    }

    private static synchronized void stopListening() {
        if (instance == null) return;
        for (ListenerRegistration listener : instance.listeners) listener.remove();
        instance = null;
    }

    /** Calls the observer on the main thread whenever something changes, here or on another phone. */
    public static void observe(Runnable observer) {
        observers.add(observer);
    }

    public static void stopObserving(Runnable observer) {
        observers.remove(observer);
    }

    /** Fetches everything the user has in the cloud. Used once, after signing in. */
    public Task<?> download() {
        List<Task<?>> all = new ArrayList<>();
        for (CollectionReference collection : collections()) all.add(collection.get(Source.SERVER));
        return Tasks.whenAll(all);
    }

    /** Done when every change has reached the cloud, so at once when there is nothing left to send. */
    public Task<Void> whenSaved() {
        return db.waitForPendingWrites();
    }

    /** Signs out and removes the user's data from the phone. Changes that are not in the cloud yet are lost. */
    @MainThread
    public static Task<Void> signOut() {
        stopListening();
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        FirebaseAuth.getInstance().signOut();
        return db.terminate().continueWithTask(done -> db.clearPersistence());
    }

    private List<CollectionReference> collections() {
        return Arrays.asList(user.collection(BOOKS), user.collection(NOTES), user.collection(IDEAS));
    }

    // ---- Books ----

    /** Every book, the last opened one first. The two built-in samples are always there. */
    @WorkerThread
    public List<Book> books() {
        List<Book> books = read(user.collection(BOOKS), Book.class);
        for (String sample : new String[]{Book.SAMPLE_TURKISH, Book.SAMPLE_ENGLISH}) {
            boolean stored = false;
            for (Book book : books) stored |= sample.equals(book.docKey);
            if (!stored) books.add(sample(sample));
        }
        books.sort(Comparator.comparingLong((Book book) -> book.lastOpenedAt)
                .thenComparingLong(book -> book.addedAt).reversed());
        return books;
    }

    /** The book, or null when it is not in the library (any more). */
    @Nullable
    @WorkerThread
    public Book book(String docKey) {
        for (Book book : books()) {
            if (book.docKey.equals(docKey)) return book;
        }
        return null;
    }

    /** Adds a book. If the user has it already, its reading position and language stay. */
    public void addBook(Book book) {
        Map<String, Object> values = new HashMap<>();
        values.put("docKey", book.docKey);
        values.put("title", book.title);
        values.put("kind", book.kind);
        values.put("addedAt", book.addedAt);
        values.put("lastOpenedAt", book.lastOpenedAt);
        report(user.collection(BOOKS).document(book.docKey).set(values, SetOptions.merge()));
    }

    public void saveProgress(String docKey, int sentenceIndex, int sentenceCount) {
        Map<String, Object> values = new HashMap<>();
        values.put("sentenceIndex", sentenceIndex);
        values.put("sentenceCount", sentenceCount);
        values.put("lastOpenedAt", System.currentTimeMillis());
        // A finished book is back at its first sentence. It is only being read again once it moves on.
        if (sentenceIndex > 0) values.put("finished", false);
        updateBook(docKey, values);
    }

    /** The book was read to the end. */
    public void setFinished(String docKey) {
        Map<String, Object> values = new HashMap<>();
        values.put("finished", true);
        updateBook(docKey, values);
    }

    public void setLanguage(String docKey, String language) {
        Map<String, Object> values = new HashMap<>();
        values.put("language", language);
        updateBook(docKey, values);
    }

    /** @param driveId null when the file is not in Drive any more */
    void setDriveId(String docKey, @Nullable String driveId) {
        Map<String, Object> values = new HashMap<>();
        values.put("driveId", driveId);
        updateBook(docKey, values);
    }

    /** Saves the contents of a book when they are new or have changed. */
    @WorkerThread
    public void setChapters(String docKey, List<Chapter> chapters) {
        Book book = book(docKey);
        if (book == null || Chapter.sameList(book.chapters, chapters)) return;
        Map<String, Object> values = new HashMap<>();
        values.put("chapters", chapters);
        updateBook(docKey, values);
    }

    // A book that has been removed stays away: only the samples are created by a change.
    private void updateBook(String docKey, Map<String, Object> values) {
        DocumentReference book = user.collection(BOOKS).document(docKey);
        if (Book.isSample(docKey)) {
            values.put("docKey", docKey);
            values.put("kind", Book.KIND_SAMPLE);
            report(book.set(values, SetOptions.merge()));
        } else {
            report(book.update(values));
        }
    }

    /** Removes a book together with its notes, highlights and mind map. */
    @WorkerThread
    public void deleteBook(String docKey) {
        List<DocumentReference> all = new ArrayList<>();
        all.add(user.collection(BOOKS).document(docKey));
        for (String collection : new String[]{NOTES, IDEAS}) {
            for (DocumentSnapshot found : find(user.collection(collection).whereEqualTo("docKey", docKey))) {
                all.add(found.getReference());
            }
        }
        delete(all);
    }

    private Book sample(String docKey) {
        Book book = new Book();
        book.docKey = docKey;
        book.kind = Book.KIND_SAMPLE;
        nameSample(book);
        return book;
    }

    // The samples are named by the app, not by what was saved.
    private void nameSample(Book book) {
        book.title = app.getString(Book.SAMPLE_ENGLISH.equals(book.docKey)
                ? R.string.library_sample_english : R.string.library_sample_turkish);
    }

    // ---- Notes ----

    /** The notes and highlights of every document, by document and place in the text. */
    @WorkerThread
    public List<Note> notes() {
        List<Note> notes = read(user.collection(NOTES), Note.class);
        notes.sort(Comparator.comparing((Note note) -> note.docKey).thenComparingInt(note -> note.startOffset));
        return notes;
    }

    /** The notes and highlights of one document, by place in the text. */
    @WorkerThread
    public List<Note> notes(String docKey) {
        List<Note> notes = read(user.collection(NOTES).whereEqualTo("docKey", docKey), Note.class);
        notes.sort(Comparator.comparingInt(note -> note.startOffset));
        return notes;
    }

    /** The notes with text of their own; highlights have none. */
    @WorkerThread
    public List<Note> notesWithText() {
        List<Note> notes = notes();
        notes.removeIf(note -> Note.TYPE_HIGHLIGHT.equals(note.type));
        return notes;
    }

    /** The practice cards, oldest first. */
    @WorkerThread
    public List<Note> practiceNotes() {
        List<Note> notes = notesWithText();
        notes.removeIf(note -> !note.addToPractice);
        notes.sort(Comparator.comparingLong(note -> note.createdAt));
        return notes;
    }

    /** Saves a new note and gives it its id. */
    public void addNote(Note note) {
        DocumentReference document = user.collection(NOTES).document();
        note.id = document.getId();
        report(document.set(note));
    }

    public void deleteNote(Note note) {
        report(user.collection(NOTES).document(note.id).delete());
    }

    /** Moves a practice card to a box and sets when it is due again. */
    public void schedulePractice(Note note) {
        report(user.collection(NOTES).document(note.id)
                .update("practiceBox", note.practiceBox, "practiceDueAt", note.practiceDueAt));
    }

    // ---- Mind maps ----

    /** The ideas of one document, oldest first. */
    @WorkerThread
    public List<Idea> ideas(String docKey) {
        List<Idea> ideas = read(user.collection(IDEAS).whereEqualTo("docKey", docKey), Idea.class);
        ideas.sort(Comparator.comparingLong(idea -> idea.createdAt));
        return ideas;
    }

    /** Saves a new idea and gives it its id. */
    public void addIdea(Idea idea) {
        DocumentReference document = user.collection(IDEAS).document();
        idea.id = document.getId();
        idea.createdAt = System.currentTimeMillis();
        report(document.set(idea));
    }

    /** Saves the text of an idea and where it is connected. */
    public void updateIdea(Idea idea) {
        report(user.collection(IDEAS).document(idea.id).update("text", idea.text, "parentId", idea.parentId));
    }

    /** Deletes an idea together with the ideas under it. */
    @WorkerThread
    public void deleteIdea(String id) {
        List<DocumentReference> all = new ArrayList<>();
        all.add(user.collection(IDEAS).document(id));
        for (DocumentSnapshot child : find(user.collection(IDEAS).whereEqualTo("parentId", id))) {
            all.add(child.getReference());
        }
        delete(all);
    }

    // ---- Firestore ----

    private <T> List<T> read(Query query, Class<T> type) {
        List<T> items = new ArrayList<>();
        for (DocumentSnapshot document : find(query)) {
            T item = document.toObject(type);
            if (item instanceof Book && ((Book) item).isSample()) nameSample((Book) item);
            items.add(item);
        }
        return items;
    }

    private List<DocumentSnapshot> find(Query query) {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("Not on the main thread");
        if (NOBODY.equals(uid)) return new ArrayList<>();
        try {
            return Tasks.await(query.get(Source.CACHE)).getDocuments();
        } catch (ExecutionException e) {
            Log.e(TAG, "Could not read", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return new ArrayList<>();
    }

    private void delete(List<DocumentReference> documents) {
        for (int start = 0; start < documents.size(); start += BATCH_SIZE) {
            WriteBatch batch = db.batch();
            int end = Math.min(documents.size(), start + BATCH_SIZE);
            for (DocumentReference document : documents.subList(start, end)) batch.delete(document);
            report(batch.commit());
        }
    }

    // The task only ends once the cloud has answered, which can take days, so it is not waited for.
    private static void report(Task<Void> change) {
        change.addOnFailureListener(e -> Log.e(TAG, "The cloud refused a change", e));
    }
}
