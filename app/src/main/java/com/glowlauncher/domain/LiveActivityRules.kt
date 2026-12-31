package com.glowlauncher.domain

import com.glowlauncher.model.LiveKind
import kotlin.math.abs

/** What an ongoing notification says about itself, free of Android types so it can be tested. */
data class LiveFacts(
    val packageName: String,
    val category: String? = null,
    val style: String = "",
    /** From a call notification: 1 ringing, 2 in a call, 3 being screened. */
    val callType: Int = 0,
    val hasClock: Boolean = false,
    val hasProgress: Boolean = false,
    /** Android 16's own mark for "keep this in sight". */
    val isPromoted: Boolean = false
)

object LiveActivityRules {

    /** Null for the many ongoing notifications that are only housekeeping: VPNs, syncing, "app is running". */
    fun kindOf(facts: LiveFacts): LiveKind? = when {
        facts.category == "transport" -> null
        facts.style.endsWith("CallStyle") -> if (facts.callType == CALL_ONGOING) LiveKind.CALL else null
        facts.category == "call" -> if (facts.hasClock) LiveKind.CALL else null
        facts.category == "navigation" -> LiveKind.NAVIGATION
        isClockApp(facts.packageName) || facts.category == "stopwatch" -> if (facts.hasClock || facts.isPromoted) LiveKind.TIMER else null
        facts.isPromoted || facts.style.endsWith("ProgressStyle") || facts.category == "workout" -> LiveKind.OTHER
        facts.hasProgress -> LiveKind.PROGRESS
        facts.hasClock -> LiveKind.OTHER
        else -> null
    }

    fun isClockApp(packageName: String): Boolean =
        packageName.contains("deskclock") || packageName.contains("clockpackage") || packageName.endsWith(".clock")

    /** "Turn right in 0.2 mi" gives "0.2 mi". */
    fun distanceIn(vararg texts: String): String =
        texts.firstNotNullOfOrNull { DISTANCE.find(it)?.value }.orEmpty()

    /** "4:32" as milliseconds, for clocks that only write the time out. */
    fun timeIn(vararg texts: String): Long? = texts.firstNotNullOfOrNull { TIME.find(it) }?.let { match ->
        match.value.split(':').fold(0L) { total, part -> total * 60 + part.toLong() } * 1000L
    }

    fun clockText(ms: Long): String {
        val total = abs(ms) / 1000L
        val sign = if (ms <= -1000L) "−" else ""
        val h = total / 3600
        val m = total % 3600 / 60
        val s = total % 60
        return sign + if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    private const val CALL_ONGOING = 2
    private val DISTANCE = Regex("\\d+(?:[.,]\\d+)?[\\s\\u00A0]?(?:mi|ft|yd|km|m)\\b")
    private val TIME = Regex("\\d{1,2}(?::\\d{2}){1,2}")
}
