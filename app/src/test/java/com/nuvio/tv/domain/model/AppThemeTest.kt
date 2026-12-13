package com.nuvio.tv.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppThemeTest {
    @Test
    fun defaultThemeIsJarvis() {
        assertEquals("Jarvis", AppTheme.JARVIS.displayName)
        assertEquals(AppTheme.JARVIS, AppTheme.fromStoredName("JARVIS"))
    }

    @Test
    fun preRenameStoredNameStillResolvesToDefaultTheme() {
        // Installs from before the rename persisted the old enum name.
        assertEquals(AppTheme.JARVIS, AppTheme.fromStoredName("NUVIOFY"))
    }

    @Test
    fun unknownOrMissingStoredNameIsNull() {
        assertNull(AppTheme.fromStoredName(null))
        assertNull(AppTheme.fromStoredName("NOPE"))
        assertEquals(AppTheme.GOLD, AppTheme.fromStoredName("GOLD"))
    }
}
