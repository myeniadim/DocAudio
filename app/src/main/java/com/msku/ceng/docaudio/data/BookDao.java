package com.msku.ceng.docaudio.data;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface BookDao {

    /** Adds the book unless one with the same docKey exists already. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insertIfMissing(Book book);

    @Query("UPDATE books SET lastOpenedAt = :time WHERE docKey = :docKey")
    void touch(String docKey, long time);

    @Query("UPDATE books SET sentenceIndex = :index, sentenceCount = :count, lastOpenedAt = :time WHERE docKey = :docKey")
    void saveProgress(String docKey, int index, int count, long time);

    /** The book, or null when it is not in the library (any more). */
    @Query("SELECT * FROM books WHERE docKey = :docKey")
    Book find(String docKey);

    @Query("SELECT language FROM books WHERE docKey = :docKey")
    String language(String docKey);

    @Query("UPDATE books SET language = :language WHERE docKey = :docKey")
    void setLanguage(String docKey, String language);

    @Query("DELETE FROM books WHERE docKey = :docKey")
    void delete(String docKey);

    @Query("SELECT * FROM books ORDER BY lastOpenedAt DESC, addedAt DESC")
    List<Book> all();
}
