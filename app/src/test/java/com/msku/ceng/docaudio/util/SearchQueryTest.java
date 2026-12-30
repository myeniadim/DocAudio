package com.msku.ceng.docaudio.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SearchQueryTest {

    @Test
    public void capitalsAndAccentsMakeNoDifference() {
        assertTrue(new SearchQuery("ogretmen").matches("Yaşlı Öğretmen"));
        assertTrue(new SearchQuery("ISTANBUL").matches("istanbul"));
        assertTrue(new SearchQuery("istanbul").matches("İSTANBUL"));
        assertTrue(new SearchQuery("ışık").matches("IŞIK"));
        assertTrue(new SearchQuery("isik").matches("Işık"));
    }

    @Test
    public void everyWordMustBeSomewhere() {
        SearchQuery query = new SearchQuery("  bohemia  scandal ");
        assertTrue(query.matches("A Scandal in Bohemia"));
        assertTrue(query.matches("Scandal", null, "Bohemia"));
        assertFalse(query.matches("A Scandal"));
    }

    @Test
    public void emptyQueryMatchesEverything() {
        SearchQuery query = new SearchQuery("  ");
        assertTrue(query.isEmpty());
        assertTrue(query.matches("anything"));
    }
}
