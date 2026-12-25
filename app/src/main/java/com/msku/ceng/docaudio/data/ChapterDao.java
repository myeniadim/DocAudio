package com.msku.ceng.docaudio.data;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Transaction;

import java.util.List;

@Dao
public abstract class ChapterDao {

    @Query("SELECT * FROM chapters WHERE docKey = :docKey ORDER BY position")
    public abstract List<Chapter> forDocument(String docKey);

    @Query("DELETE FROM chapters WHERE docKey = :docKey")
    public abstract void deleteForDocument(String docKey);

    @Insert
    protected abstract void insert(List<Chapter> chapters);

    @Transaction
    public void replace(String docKey, List<Chapter> chapters) {
        deleteForDocument(docKey);
        insert(chapters);
    }
}
