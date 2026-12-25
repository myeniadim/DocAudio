package com.msku.ceng.docaudio.data;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

@Database(entities = {Note.class, Book.class, Chapter.class, Idea.class}, version = 6, exportSchema = false)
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

    // Version 3 adds the practice state of a note. Existing cards start in box 1 and are due at once.
    private static final Migration MIGRATION_2_3 = new Migration(2, 3) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE `notes` ADD COLUMN `practiceBox` INTEGER NOT NULL DEFAULT 1");
            db.execSQL("ALTER TABLE `notes` ADD COLUMN `practiceDueAt` INTEGER NOT NULL DEFAULT 0");
        }
    };

    // Version 4 remembers the reading language of a book.
    private static final Migration MIGRATION_3_4 = new Migration(3, 4) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE `books` ADD COLUMN `language` TEXT");
        }
    };

    // Version 5 adds the chapters of the books. They are filled in when a book is opened.
    private static final Migration MIGRATION_4_5 = new Migration(4, 5) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `chapters` ("
                    + "`docKey` TEXT NOT NULL, `position` INTEGER NOT NULL, `title` TEXT, "
                    + "`startOffset` INTEGER NOT NULL, `sentenceIndex` INTEGER NOT NULL, "
                    + "`page` INTEGER NOT NULL, PRIMARY KEY(`docKey`, `position`))");
        }
    };

    // Version 6 adds the ideas of the mind maps.
    private static final Migration MIGRATION_5_6 = new Migration(5, 6) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `ideas` ("
                    + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `docKey` TEXT NOT NULL, "
                    + "`parentId` INTEGER NOT NULL, `text` TEXT NOT NULL, "
                    + "`startOffset` INTEGER NOT NULL, `quote` TEXT)");
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_ideas_docKey` ON `ideas` (`docKey`)");
        }
    };

    private static volatile AppDatabase instance;

    public abstract NoteDao noteDao();

    public abstract BookDao bookDao();

    public abstract ChapterDao chapterDao();

    public abstract IdeaDao ideaDao();

    /** Removes a book together with its notes, highlights, chapters and mind map. */
    public void deleteBook(String docKey) {
        runInTransaction(() -> {
            noteDao().deleteForDocument(docKey);
            chapterDao().deleteForDocument(docKey);
            ideaDao().deleteForDocument(docKey);
            bookDao().delete(docKey);
        });
    }

    public static AppDatabase get(Context context) {
        if (instance == null) {
            synchronized (AppDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(context.getApplicationContext(),
                            AppDatabase.class, "docaudio.db")
                            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
                                    MIGRATION_5_6).build();
                }
            }
        }
        return instance;
    }
}
