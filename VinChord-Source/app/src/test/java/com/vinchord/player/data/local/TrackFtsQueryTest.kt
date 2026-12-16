package com.vinchord.player.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackFtsQueryTest {

    @Test
    fun buildsPrefixQueryForMultiWordInput() {
        assertEquals("charlie* puth*", TrackFtsQuery.buildPrefixQuery("  charlie   puth "))
    }

    @Test
    fun stripsFtsOperatorsAndDangerousPunctuation() {
        assertEquals("don* t* talk* anymore* foo*", TrackFtsQuery.buildPrefixQuery("\"don't\" talk* (anymore) OR NOT -foo"))
        assertEquals("rock* roll*", TrackFtsQuery.buildPrefixQuery("rock AND roll"))
    }

    @Test
    fun preservesUnicodeAndIndicScripts() {
        assertEquals("अरिजीत* सिंह*", TrackFtsQuery.buildPrefixQuery("अरिजीत सिंह"))
        assertEquals("米津玄師*", TrackFtsQuery.buildPrefixQuery("米津玄師"))
    }

    @Test
    fun blankOrPunctuationOnlyReturnsEmpty() {
        assertEquals("", TrackFtsQuery.buildPrefixQuery("   "))
        assertEquals("", TrackFtsQuery.buildPrefixQuery("*** \"\"\" ---"))
    }
}
