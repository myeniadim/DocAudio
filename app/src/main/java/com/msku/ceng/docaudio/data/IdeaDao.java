package com.msku.ceng.docaudio.data;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao
public interface IdeaDao {

    @Insert
    long insert(Idea idea);

    @Query("UPDATE ideas SET text = :text, parentId = :parentId WHERE id = :id")
    void update(long id, String text, long parentId);

    /** The ideas of one document, oldest first. */
    @Query("SELECT * FROM ideas WHERE docKey = :docKey ORDER BY id")
    List<Idea> forDocument(String docKey);

    @Query("SELECT COUNT(*) FROM ideas WHERE docKey = :docKey")
    int countForDocument(String docKey);

    /** Deletes an idea together with the ideas under it. */
    @Query("DELETE FROM ideas WHERE id = :id OR parentId = :id")
    void deleteWithChildren(long id);

    @Query("DELETE FROM ideas WHERE docKey = :docKey")
    void deleteForDocument(String docKey);
}
