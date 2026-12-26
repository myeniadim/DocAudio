package com.msku.ceng.docaudio.util;

import com.msku.ceng.docaudio.data.Idea;
import com.msku.ceng.docaudio.data.Note;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Arranges the ideas of a book: the book, its main ideas, and the ideas under each of them. */
public final class MindMap {

    /** Longest text that still reads well in a box. */
    public static final int MAX_LENGTH = 80;

    /** A main idea with the ideas under it. */
    public static class Branch {
        public final Idea idea;
        public final List<Idea> children = new ArrayList<>();

        Branch(Idea idea) {
            this.idea = idea;
        }
    }

    private MindMap() { }

    /** The branches in the order the ideas were added. */
    public static List<Branch> branches(List<Idea> ideas) {
        Map<String, Branch> branches = new LinkedHashMap<>();
        for (Idea idea : ideas) {
            if (Idea.BOOK.equals(idea.parentId)) branches.put(idea.id, new Branch(idea));
        }
        for (Idea idea : ideas) {
            Branch branch = branches.get(idea.parentId);
            if (branch != null) branch.children.add(idea);
        }
        return new ArrayList<>(branches.values());
    }

    /** The text a note starts with on the map: its word or question, otherwise the note itself. */
    public static String textOf(Note note) {
        String text = note.title != null && !note.title.isEmpty() ? note.title : note.body == null ? "" : note.body;
        text = oneLine(text);
        return text.length() <= MAX_LENGTH ? text : text.substring(0, MAX_LENGTH - 1).trim() + "…";
    }

    public static String oneLine(String text) {
        return text.trim().replaceAll("\\s+", " ");
    }
}
