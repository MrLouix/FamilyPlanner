package com.familyplanner.ui.common

import org.junit.Assert.assertEquals
import org.junit.Test

class AboutDialogTest {
    @Test
    fun `la version affiche le nom et la révision`() {
        assertEquals("1.0.2 (révision 3)", versionLabel("1.0.2", 3))
    }
}
