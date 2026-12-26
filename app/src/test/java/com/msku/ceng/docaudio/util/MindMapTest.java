package com.msku.ceng.docaudio.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.msku.ceng.docaudio.data.Idea;
import com.msku.ceng.docaudio.data.Note;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class MindMapTest {

    private static Idea idea(String id, String parentId, String text) {
        Idea idea = new Idea();
        idea.id = id;
        idea.parentId = parentId;
        idea.text = text;
        return idea;
    }

    @Test
    public void putsIdeasUnderTheirMainIdea() {
        // Idea 1 was moved under 2, which was added later.
        List<MindMap.Branch> branches = MindMap.branches(Arrays.asList(idea("1", "2", "letters"),
                idea("2", Idea.BOOK, "mother"), idea("3", Idea.BOOK, "house"), idea("4", "2", "silence")));

        assertEquals(2, branches.size());
        assertEquals("mother", branches.get(0).idea.text);
        assertEquals("letters", branches.get(0).children.get(0).text);
        assertEquals("silence", branches.get(0).children.get(1).text);
        assertTrue(branches.get(1).children.isEmpty());
    }

    @Test
    public void takesTheWordOfAWordNote() {
        Note note = new Note();
        note.title = "eşik";
        note.body = "threshold";
        assertEquals("eşik", MindMap.textOf(note));
    }

    @Test
    public void shortensALongNoteToOneLine() {
        Note note = new Note();
        note.title = "";
        note.body = "first line\nsecond line " + "word ".repeat(30);
        String text = MindMap.textOf(note);
        assertTrue(text.startsWith("first line second line word"));
        assertTrue(text.endsWith("…"));
        assertTrue(text.length() <= MindMap.MAX_LENGTH);
    }
}
