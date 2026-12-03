package dk.ypsopump.reminder

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.util.Log
import java.time.Duration
import java.time.ZoneId

/** En kalender på telefonen, som appen må skrive i, fx en kalender under en Google-konto. */
data class DeviceCalendar(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val accountType: String
) {
    val isGoogle: Boolean get() = accountType == GOOGLE_ACCOUNT_TYPE

    val label: String
        get() = if (displayName == accountName || accountName.isBlank()) displayName else "$displayName ($accountName)"

    companion object {
        const val GOOGLE_ACCOUNT_TYPE = "com.google"
    }
}

/**
 * Skriver noter i en kalender gennem Androids kalenderudbyder. Når den valgte kalender hører til
 * en Google-konto, synkroniserer Android noten til Google Kalender (calendar.google.com), så der
 * ikke skal opsættes et Google Cloud-projekt eller OAuth.
 */
object CalendarWriter {
    private const val TAG = "CalendarWriter"
    private val NOTE_LENGTH: Duration = Duration.ofMinutes(15)

    val PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

    fun hasPermission(context: Context): Boolean = PERMISSIONS.all {
        context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    /** Kalendere, som brugeren må tilføje begivenheder til, med Google-kalendere først. */
    fun listWritableCalendars(context: Context): List<DeviceCalendar> {
        if (!hasPermission(context)) return emptyList()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE
        )
        val selection = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?"
        val selectionArgs = arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())
        val calendars = mutableListOf<DeviceCalendar>()
        try {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI, projection, selection, selectionArgs, null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    calendars += DeviceCalendar(
                        id = cursor.getLong(0),
                        displayName = cursor.getString(1).orEmpty(),
                        accountName = cursor.getString(2).orEmpty(),
                        accountType = cursor.getString(3).orEmpty()
                    )
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Ingen adgang til kalenderen", e)
        }
        return calendars.sortedWith(
            compareBy<DeviceCalendar> { !it.isGoogle }.thenBy { it.accountName }.thenBy { it.displayName }
        )
    }

    /** Indsætter "ypso: ampul skiftet 02-12-2026 18:30" og returnerer begivenhedens id, eller null ved fejl. */
    fun insertChangeNote(context: Context, calendarId: Long, part: PartState): Long? {
        val start = part.lastChanged ?: return null
        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, calendarTitle(part))
            put(CalendarContract.Events.DESCRIPTION, calendarDescription(part))
            put(CalendarContract.Events.DTSTART, start.toEpochMilli())
            put(CalendarContract.Events.DTEND, start.plus(NOTE_LENGTH).toEpochMilli())
            put(CalendarContract.Events.EVENT_TIMEZONE, ZoneId.systemDefault().id)
            put(CalendarContract.Events.HAS_ALARM, 0)
        }
        return try {
            context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
                ?.lastPathSegment
                ?.toLongOrNull()
        } catch (e: Exception) {
            Log.w(TAG, "Kunne ikke skrive kalendernote", e)
            null
        }
    }

    fun deleteEvent(context: Context, eventId: Long) {
        try {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            context.contentResolver.delete(uri, null, null)
        } catch (e: Exception) {
            Log.w(TAG, "Kunne ikke slette kalendernote $eventId", e)
        }
    }
}
