package com.msku.ceng.docaudio.data;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface NoteDao {

    @Insert
    long insert(Note note);

    @Update
    void update(Note note);

    @Delete
    void delete(Note note);

    /** Deletes every note and highlight of one document. */
    @Query("DELETE FROM notes WHERE docKey = :docKey")
    void deleteForDocument(String docKey);

    @Query("SELECT * FROM notes WHERE docKey = :docKey ORDER BY startOffset")
    List<Note> forDocument(String docKey);

    @Query("SELECT * FROM notes ORDER BY createdAt DESC")
    List<Note> all();

    /** Notes with text of their own, for every document (highlights are not counted). */
    @Query("SELECT * FROM notes WHERE type != 'HIGHLIGHT' ORDER BY docKey, startOffset")
    List<Note> allWithText();

    @Query("SELECT docKey AS docKey, COUNT(*) AS count FROM notes WHERE type != 'HIGHLIGHT' GROUP BY docKey")
    List<DocCount> countsPerDocument();

    @Query("SELECT * FROM notes WHERE addToPractice = 1 AND type != 'HIGHLIGHT'")
    List<Note> practiceNotes();

    /** Moves a practice card to a box and sets when it is due again. */
    @Query("UPDATE notes SET practiceBox = :box, practiceDueAt = :dueAt WHERE id = :id")
    void schedulePractice(long id, int box, long dueAt);
}
