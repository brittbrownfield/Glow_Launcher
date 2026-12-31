package com.glowlauncher.service

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.core.graphics.drawable.toBitmap
import com.glowlauncher.domain.LiveActivityRules
import com.glowlauncher.domain.LiveFacts
import com.glowlauncher.model.LiveAction
import com.glowlauncher.model.LiveActivity
import com.glowlauncher.model.LiveClock
import com.glowlauncher.model.LiveKind
import kotlin.math.roundToInt

/** Turns the shade's ongoing notifications into [LiveActivity] items. Main thread only. */
internal class LiveActivityReader(private val context: Context) {

    private var last: Map<String, LiveActivity> = emptyMap()

    /** Apps that have asked Android for a status bar bubble of their own. */
    val bubbleApps = mutableSetOf<String>()

    fun read(active: Array<StatusBarNotification>): List<LiveActivity> {
        // One odd notification shouldn't cost the rest.
        val found = active.mapNotNull { runCatching { read(it) }.getOrNull() }
        last = found.associateBy { it.key }
        return found.sortedBy { it.kind }
    }

    private fun read(sbn: StatusBarNotification): LiveActivity? {
        val n = sbn.notification ?: return null
        // The request stays when someone turns the app's bubble off, and is just as good a sign.
        val promoted = n.flags and FLAG_PROMOTED_ONGOING != 0 || n.extras.getBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, false)
        val ongoing = sbn.isOngoing || n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0
        if ((!ongoing && !promoted) || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        if (sbn.packageName == context.packageName) return null

        if (promoted) bubbleApps += sbn.packageName

        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val endless = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        val clock = clockOf(sbn, n, title, text)
        val kind = LiveActivityRules.kindOf(
            LiveFacts(
                packageName = sbn.packageName,
                category = n.category,
                style = extras.getString(Notification.EXTRA_TEMPLATE).orEmpty(),
                callType = extras.getInt(Notification.EXTRA_CALL_TYPE, 0),
                hasClock = clock != null,
                hasProgress = max > 0 || endless,
                isPromoted = promoted
            )
        ) ?: return null

        val progress = if (max > 0 && !endless) (extras.getInt(Notification.EXTRA_PROGRESS, 0).toFloat() / max).coerceIn(0f, 1f) else null
        val short = extras.getCharSequence(EXTRA_SHORT_CRITICAL_TEXT)?.toString()?.trim().orEmpty()
        val value = when {
            kind == LiveKind.NAVIGATION -> LiveActivityRules.distanceIn(title, text).ifEmpty { short }
            short.isNotEmpty() -> short
            progress != null -> "${(progress * 100).roundToInt()}%"
            else -> ""
        }
        return LiveActivity(
            key = sbn.key,
            packageName = sbn.packageName,
            kind = kind,
            title = title,
            text = text,
            value = value,
            clock = clock,
            progress = progress,
            icon = if (kind == LiveKind.PROGRESS || kind == LiveKind.TIMER) null else iconOf(sbn.key, n),
            actions = n.actions.orEmpty()
                .filter { it.actionIntent != null && it.remoteInputs.isNullOrEmpty() && !it.title.isNullOrBlank() }
                .take(3).map { LiveAction(it.title.toString().trim(), it.actionIntent) },
            open = n.contentIntent
        )
    }

    private fun clockOf(sbn: StatusBarNotification, n: Notification, title: String, text: String): LiveClock? {
        val now = SystemClock.elapsedRealtime()
        val clock = metricClock(n, now, last[sbn.key]?.clock) ?: if (n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) && n.`when` > 0L) {
            LiveClock(
                baseMs = n.`when` - System.currentTimeMillis() + now,
                countDown = n.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false)
            ).steady(last[sbn.key]?.clock)
        } else if (LiveActivityRules.isClockApp(sbn.packageName)) {
            // Clock apps draw their own notification, so the time has to come from the clock inside it.
            @Suppress("DEPRECATION")
            chronometerIn(n.contentView) ?: @Suppress("DEPRECATION") chronometerIn(n.bigContentView)
                ?: LiveActivityRules.timeIn(title, text)?.let { LiveClock(0L, countDown = true, frozenMs = it) }
        } else null
        if (clock == null || !clock.isRunning) return clock
        val paused = LiveActivityRules.isClockApp(sbn.packageName) && n.actions.orEmpty().any {
            it.title?.toString()?.trim()?.lowercase() in RESUME_WORDS
        }
        if (!paused) return clock
        // Stopped at whatever it read when the app last posted it.
        last[sbn.key]?.clock?.takeIf { !it.isRunning }?.let { return it }
        val postedAt = sbn.postTime - System.currentTimeMillis() + now
        return clock.copy(frozenMs = clock.millis(postedAt))
    }

    /** The two system clocks drift by a few milliseconds; that isn't a change worth redrawing. */
    private fun LiveClock.steady(before: LiveClock?): LiveClock = before?.takeIf {
        it.isRunning && it.countDown == countDown && kotlin.math.abs(it.baseMs - baseMs) < 500L
    } ?: this

    /** Android 17's figures (Notification.MetricStyle), the one the app calls most important first. */
    private fun metrics(n: Notification): List<Bundle> {
        val all = n.extras.getParcelableArrayList(EXTRA_METRICS, Bundle::class.java).orEmpty().mapNotNull { it?.getBundle("value") }
        val first = all.getOrNull(n.extras.getInt(EXTRA_METRICS_CRITICAL_INDEX, 0)) ?: return all
        return listOf(first) + all.filter { it !== first }
    }

    /** How the Clock app has shown timers and stopwatches since version 9. */
    private fun metricClock(n: Notification, now: Long, before: LiveClock?): LiveClock? = metrics(n).firstNotNullOfOrNull { m ->
        val countDown = m.getBoolean("countDown")
        when {
            m.getInt("_type") != METRIC_TIME -> null
            m.containsKey("pausedDuration") -> LiveClock(0L, countDown, frozenMs = m.getLong("pausedDuration"))
            m.containsKey("zeroElapsedRealtime") -> LiveClock(m.getLong("zeroElapsedRealtime"), countDown)
            m.containsKey("zeroTime") ->
                LiveClock(m.getLong("zeroTime") - System.currentTimeMillis() + now, countDown).steady(before)
            else -> null
        }
    }

    private fun chronometerIn(views: RemoteViews?): LiveClock? = runCatching {
        val root = views?.apply(context, FrameLayout(context)) ?: return null
        findChronometer(root)?.let { LiveClock(it.base, it.isCountDown) }
    }.getOrNull()

    private fun findChronometer(view: View): Chronometer? = when {
        view.visibility != View.VISIBLE -> null
        view is Chronometer -> view
        view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findChronometer(view.getChildAt(it)) }
        else -> null
    }

    /** The turn arrow, caller or driver picture. Keeps the old bitmap when the new one looks the same. */
    private fun iconOf(key: String, n: Notification): Bitmap? {
        val fresh = runCatching { n.getLargeIcon()?.loadDrawable(context)?.toBitmap(128, 128) }.getOrNull() ?: return null
        return last[key]?.icon?.takeIf { it.sameAs(fresh) } ?: fresh
    }

    private companion object {
        /** Android 16 names, spelled out because the app builds against 15. */
        const val FLAG_PROMOTED_ONGOING = 0x40000
        const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
        const val EXTRA_SHORT_CRITICAL_TEXT = "android.shortCriticalText"
        const val EXTRA_METRICS = "android.metrics"
        const val EXTRA_METRICS_CRITICAL_INDEX = "android.metrics.criticalIndex"
        const val METRIC_TIME = 1
        val RESUME_WORDS = setOf("resume", "start")
    }
}
