package com.msku.ceng.docaudio.data;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

@Database(entities = {Note.class, Book.class}, version = 2, exportSchema = false)
public abstract class AppDatabase extends RoomDatabase {

    // Version 2 adds the library (books table). Existing notes are kept.
    private static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `books` ("
                    + "`docKey` TEXT NOT NULL, `title` TEXT, `kind` TEXT NOT NULL, "
                    + "`sentenceIndex` INTEGER NOT NULL, `sentenceCount` INTEGER NOT NULL, "
                    + "`lastOpenedAt` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`docKey`))");
        }
    };

    private static volatile AppDatabase instance;

    public abstract NoteDao noteDao();

    public abstract BookDao bookDao();

    /** Removes a book together with its notes and highlights. */
    public void deleteBook(String docKey) {
        runInTransaction(() -> {
            noteDao().deleteForDocument(docKey);
            bookDao().delete(docKey);
        });
    }

    public static AppDatabase get(Context context) {
        if (instance == null) {
            synchronized (AppDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(context.getApplicationContext(),
                            AppDatabase.class, "docaudio.db").addMigrations(MIGRATION_1_2).build();
                }
            }
        }
        return instance;
    }
}
