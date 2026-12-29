package com.glowlauncher.service

object ServiceComponentMatcher {
    fun containsPackage(colonSeparatedComponents: String?, targetPackage: String): Boolean {
        if (colonSeparatedComponents.isNullOrBlank() || targetPackage.isBlank()) return false
        return colonSeparatedComponents
            .split(':')
            .any { entry ->
                val pkg = entry.trim().substringBefore('/', missingDelimiterValue = "")
                pkg == targetPackage
            }
    }
}
