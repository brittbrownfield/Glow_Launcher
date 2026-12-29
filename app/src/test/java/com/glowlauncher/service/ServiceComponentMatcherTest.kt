package com.glowlauncher.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceComponentMatcherTest {

    @Test
    fun matchesExactPackageOnlyAndRejectsPrefixCollisions() {
        val enabled = "com.other.app/.Svc:com.glowlauncher.debug/com.glowlauncher.service.GlowNotificationService"
        assertFalse(ServiceComponentMatcher.containsPackage(enabled, "com.glowlauncher"))

        val exact = "com.other.app/.Svc:com.glowlauncher/com.glowlauncher.service.GlowNotificationService"
        assertTrue(ServiceComponentMatcher.containsPackage(exact, "com.glowlauncher"))
    }

    @Test
    fun handlesBlankAndMalformedEntriesSafely() {
        assertFalse(ServiceComponentMatcher.containsPackage("", "com.glowlauncher"))
        assertFalse(ServiceComponentMatcher.containsPackage(":::invalid::", "com.glowlauncher"))
    }
}
