package com.glowlauncher.domain

/** Chooses which of an app's shortcuts fit in its hold menu. */
object ShortcutPicker {
    const val MAX = 4
    private const val LIVE_ROOM = 2

    /**
     * Fixed shortcuts ("New message") come first, then the app's changing ones ("Chat with Sam"). When an app has
     * plenty of both, the changing ones keep [LIVE_ROOM] places.
     */
    fun <T> pick(all: List<T>, isFixed: (T) -> Boolean, rank: (T) -> Int): List<T> {
        val (fixed, live) = all.sortedBy(rank).partition(isFixed)
        val fixedRoom = MAX - minOf(live.size, LIVE_ROOM)
        val shownFixed = fixed.take(fixedRoom)
        return shownFixed + live.take(MAX - shownFixed.size)
    }
}
