package com.glowlauncher.domain

/** The policy shown in the app. docs/privacy-policy.md is the public copy; a test keeps the two the same. */
object PrivacyPolicy {
    const val UPDATED = "December 31, 2026"

    data class Section(val title: String, val body: String)

    val sections = listOf(
        Section(
            "The short version",
            "Glow Launcher has no accounts, no ads and no tracking, and the developer never receives anything about you. Almost everything stays on your phone. The exceptions are what it takes to fetch your weather, scores and news, listed below."
        ),
        Section(
            "Notifications",
            "If you allow notification access, Glow reads your notifications to show unread glows, Catch Up, music, calls, timers and messages on the island. Catch Up keeps the last 24 hours on your phone, then deletes them. Notifications are never sent anywhere."
        ),
        Section(
            "Accessibility",
            "If you turn on Glow's accessibility service, it opens your notifications when you swipe down, turns the screen off when you double-tap, draws the island, and handles the volume buttons if you ask it to. It sees which app is open so the island doesn't repeat it. It doesn't read what's on your screen or what you type, and it saves and sends nothing."
        ),
        Section(
            "Contacts and calendar",
            "If you allow them, contacts are used to find people in search and your calendar is used to show upcoming events. Both are read on your phone and never sent anywhere."
        ),
        Section(
            "Apps you use",
            "Glow sees your installed apps because a launcher has to show them. It counts how often you open each one from Glow to suggest apps. If you allow usage access, it also uses Android's own record of recent apps. This stays on your phone."
        ),
        Section(
            "Location",
            "If you allow location, your approximate location is sent to Open-Meteo to get your forecast. You can pick a city instead, and then only that city is sent. Glow keeps the latest forecast on your phone and doesn't keep a history of where you've been."
        ),
        Section(
            "What goes online",
            "Glow connects directly to these services, only for features you use: Open-Meteo for weather, ESPN for the teams you follow, and Google News and the feeds you add for news, including your topics and local news city. Like any website, they can see your internet address, and their own privacy policies apply."
        ),
        Section(
            "Backups",
            "A Glow backup file holds your settings and home screen layout, including your city, teams, news topics and app names. It's saved only where you choose. If you use Android's own backup, the same setup, your app open counts and the latest forecast are included. Notifications are never in either one."
        ),
        Section(
            "Deleting your data",
            "Uninstalling Glow, or clearing its storage in Android settings, deletes everything it keeps on your phone. You can turn off any permission in Android settings at any time."
        ),
        Section(
            "Children",
            "Glow is a general tool, is not aimed at children, and doesn't knowingly collect anything from them."
        ),
        Section(
            "Questions and changes",
            "Contact the developer through the email address on Glow Launcher's Google Play page. If this policy changes, the new version will appear here with a new date."
        )
    )
}
