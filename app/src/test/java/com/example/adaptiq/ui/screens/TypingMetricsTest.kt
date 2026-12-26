package com.example.adaptiq.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class TypingMetricsTest {
    @Test fun recordsMiddleReplacementWithoutCountingUnchangedSuffix() {
        assertEquals(TypingEdit(1, 1, 1, 0), measureTypingEdit("cet", "cat", "cat"))
    }

    @Test fun distinguishesDeletionFromInsertAndPaste() {
        assertEquals(TypingEdit(2, 0, 1, 0), measureTypingEdit("caat", "cat", "cat"))
        assertEquals(TypingEdit(0, 3, 0, 1), measureTypingEdit("", "bat", "cat"))
        assertEquals(TypingEdit(3, 1, 0, 1), measureTypingEdit("cat", "cats", "cat"))
    }
}
