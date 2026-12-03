package dk.ypsopump.reminder

import android.Manifest
import android.accounts.Account
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.util.Log
import java.time.Duration
import java.time.ZoneId

/** En kalender på telefonen, fx en kalender under en Google-konto. */
data class DeviceCalendar(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val accountType: String,
    /** Androids adgangsniveau, fx CalendarContract.Calendars.CAL_ACCESS_OWNER. */
    val accessLevel: Int,
    /** Falsk, når kalenderen ikke synkroniseres; så når noterne ikke frem til calendar.google.com. */
    val syncEvents: Boolean
) {
    val isGoogle: Boolean get() = accountType == GOOGLE_ACCOUNT_TYPE

    /** Falsk for kalendere, man kun må se, fx en kalender man abonnerer på eller har fået delt til læsning. */
    val canWrite: Boolean get() = accessLevel >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR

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

    /**
     * Alle kalendere på telefonen: først dem, appen kan skrive i, og Google-kalendere før andre.
     * Kalendere med kun læseadgang kommer med, så Indstillinger kan vise, hvorfor de ikke kan vælges.
     */
    fun listCalendars(context: Context): List<DeviceCalendar> {
        if (!hasPermission(context)) return emptyList()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.SYNC_EVENTS
        )
        val calendars = mutableListOf<DeviceCalendar>()
        try {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI, projection, null, null, null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    calendars += DeviceCalendar(
                        id = cursor.getLong(0),
                        displayName = cursor.getString(1).orEmpty(),
                        accountName = cursor.getString(2).orEmpty(),
                        accountType = cursor.getString(3).orEmpty(),
                        accessLevel = cursor.getInt(4),
                        syncEvents = cursor.getInt(5) == 1
                    )
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Ingen adgang til kalenderen", e)
        }
        return calendars.sortedWith(
            compareBy<DeviceCalendar> { !it.canWrite }
                .thenBy { !it.isGoogle }
                .thenBy { it.accountName }
                .thenBy { it.displayName }
        )
    }

    /**
     * Beder Android synkronisere kalenderne for alle konti på telefonen med det samme, så fx en
     * ny Google-kalender kommer med. Synkroniseringen kører i baggrunden; brug [observeChanges]
     * for at se, når den er færdig. Returnerer antallet af konti, der blev bedt om synkronisering.
     */
    fun requestSync(context: Context): Int {
        if (!hasPermission(context)) return 0
        val accounts = mutableSetOf<Account>()
        return try {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.ACCOUNT_TYPE),
                null,
                null,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0)
                    val type = cursor.getString(1)
                    if (!name.isNullOrBlank() && !type.isNullOrBlank() && type != CalendarContract.ACCOUNT_TYPE_LOCAL) {
                        accounts += Account(name, type)
                    }
                }
            }
            val extras = Bundle().apply {
                putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
                putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
            }
            accounts.forEach { ContentResolver.requestSync(it, CalendarContract.AUTHORITY, extras) }
            accounts.size
        } catch (e: Exception) {
            Log.w(TAG, "Kunne ikke starte synkronisering af kalendere", e)
            0
        }
    }

    /**
     * Kalder [listener], hver gang kalenderdatabasen ændres, fx når en synkronisering har hentet
     * en ny kalender. Returnerer en funktion, der stopper overvågningen igen.
     */
    fun observeChanges(context: Context, listener: () -> Unit): () -> Unit {
        if (!hasPermission(context)) return {}
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                listener()
            }
        }
        return try {
            context.contentResolver.registerContentObserver(CalendarContract.Calendars.CONTENT_URI, true, observer)
            val stop: () -> Unit = { context.contentResolver.unregisterContentObserver(observer) }
            stop
        } catch (e: SecurityException) {
            Log.w(TAG, "Kunne ikke overvåge kalenderne", e)
            val noOp: () -> Unit = {}
            noOp
        }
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
