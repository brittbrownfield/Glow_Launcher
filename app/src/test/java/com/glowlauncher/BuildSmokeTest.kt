package com.glowlauncher

import org.junit.Assert.assertEquals
import org.junit.Test

class BuildSmokeTest {
    @Test
    fun toolchainCompilesAndRunsUnitTests() {
        assertEquals("com.glowlauncher", BuildConfig.APPLICATION_ID)
    }
}
