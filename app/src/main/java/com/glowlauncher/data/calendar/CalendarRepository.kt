package com.glowlauncher.data.calendar

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class CalendarEvent(
    val eventId: Long,
    val title: String,
    val location: String,
    val startMs: Long,
    val endMs: Long,
    val allDay: Boolean,
    val colorArgb: Int,
    val calendarName: String
)

/**
 * Reads upcoming events from the phone's calendar (Google Calendar, Outlook sync, ...).
 * Needs READ_CALENDAR; without it the list just stays empty.
 */
object CalendarRepository {

    private const val LOOKAHEAD_MS = 7L * 24 * 3_600_000L

    private val _events = MutableStateFlow<List<CalendarEvent>>(emptyList())
    val eventsFlow: StateFlow<List<CalendarEvent>> = _events.asStateFlow()

    fun clear() { _events.value = emptyList() }

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    suspend fun refresh(context: Context, nowMs: Long = System.currentTimeMillis()) {
        if (!hasPermission(context)) {
            _events.value = emptyList()
            return
        }
        val loaded = withContext(Dispatchers.IO) {
            runCatching { query(context, nowMs) }.getOrNull()
        } ?: return
        _events.value = loaded
    }

    private fun query(context: Context, nowMs: Long): List<CalendarEvent> {
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, nowMs - 12L * 3_600_000L)
            ContentUris.appendId(it, nowMs + LOOKAHEAD_MS)
        }.build()
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.DISPLAY_COLOR,
            CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
            CalendarContract.Instances.SELF_ATTENDEE_STATUS,
            CalendarContract.Instances.STATUS
        )
        val selection = "${CalendarContract.Instances.VISIBLE} = 1"
        val out = mutableListOf<CalendarEvent>()
        context.contentResolver.query(uri, projection, selection, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
            while (c.moveToNext()) {
                val attendee = c.getInt(8)
                val status = c.getInt(9)
                if (attendee == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                if (status == CalendarContract.Instances.STATUS_CANCELED) continue
                val allDay = c.getInt(5) == 1
                var begin = c.getLong(3)
                var end = c.getLong(4)
                if (allDay) {
                    // All-day events are stored in UTC midnights; shift them to local days.
                    val zone = ZoneId.systemDefault()
                    begin = Instant.ofEpochMilli(begin).atZone(ZoneId.of("UTC")).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
                    end = Instant.ofEpochMilli(end).atZone(ZoneId.of("UTC")).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
                }
                if (end <= nowMs) continue
                out += CalendarEvent(
                    eventId = c.getLong(0),
                    title = c.getString(1)?.trim().orEmpty().ifEmpty { "(No title)" },
                    location = c.getString(2)?.trim().orEmpty(),
                    startMs = begin,
                    endMs = end,
                    allDay = allDay,
                    colorArgb = c.getInt(6),
                    calendarName = c.getString(7).orEmpty()
                )
            }
        }
        return out.distinctBy { "${it.eventId}_${it.startMs}" }
    }

    fun openIntent(event: CalendarEvent): Intent =
        Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.eventId))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.startMs)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.endMs)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** The next timed event worth flagging on the home pill (ongoing or starting within 3 hours). */
    fun pillEvent(events: List<CalendarEvent>, nowMs: Long): CalendarEvent? =
        events.firstOrNull { !it.allDay && it.endMs > nowMs && it.startMs - nowMs <= 3L * 3_600_000L }

    /** "Standup in 15 min", "Now · Standup until 10:30", "Dentist at 2:00 PM". */
    fun formatPill(event: CalendarEvent, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val untilStart = event.startMs - nowMs
        val time = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
        return when {
            untilStart <= 0 -> "Now · ${event.title} until ${time.format(Instant.ofEpochMilli(event.endMs).atZone(zone))}"
            untilStart < 60_000L -> "${event.title} starting now"
            untilStart < 60L * 60_000L -> "${event.title} in ${(untilStart + 59_999L) / 60_000L} min"
            else -> "${event.title} at ${time.format(Instant.ofEpochMilli(event.startMs).atZone(zone))}"
        }
    }

    /** "Today · 2:00 – 3:00 PM", "Tomorrow · All day", "Fri, Jan 2 · 9:00 AM". */
    fun formatWhen(event: CalendarEvent, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val start = Instant.ofEpochMilli(event.startMs).atZone(zone)
        val end = Instant.ofEpochMilli(event.endMs).atZone(zone)
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val day = when (start.toLocalDate()) {
            today -> "Today"
            today.plusDays(1) -> "Tomorrow"
            else -> DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US).format(start)
        }
        if (event.allDay) return "$day · All day"
        val t = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
        val ongoing = event.startMs <= nowMs
        return if (ongoing) "Now · until ${t.format(end)}" else "$day · ${t.format(start)} – ${t.format(end)}"
    }

    fun isTodayOrTomorrowMorning(event: CalendarEvent, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val start = Instant.ofEpochMilli(event.startMs).atZone(zone)
        val today: LocalDate = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        return start.toLocalDate() <= today || (start.toLocalDate() == today.plusDays(1) && start.hour < 12)
    }
}
