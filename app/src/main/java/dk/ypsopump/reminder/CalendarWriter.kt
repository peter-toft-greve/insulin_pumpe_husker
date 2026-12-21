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
    val syncEvents: Boolean,
    /** Falsk, når kalenderen er skjult (uden flueben) i Google Kalender-appen; så vises noterne ikke dér. */
    val visible: Boolean = true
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

/** Resultatet af at skrive en kalendernote. */
sealed interface NoteResult {
    /** [hidden]: kalenderen er skjult i Google Kalender-appen, så noten ikke kan ses dér. */
    data class Written(val eventId: Long, val calendarName: String, val hidden: Boolean) : NoteResult

    /** [reason] er en sætningsrest på dansk med lille begyndelsesbogstav, klar til en besked. */
    data class Failed(val reason: String) : NoteResult
}

/**
 * Skriver noter i en kalender gennem Androids kalenderudbyder. Når den valgte kalender hører til
 * en Google-konto, synkroniserer Android noten til Google Kalender (calendar.google.com), så der
 * ikke skal opsættes et Google Cloud-projekt eller OAuth.
 */
object CalendarWriter {
    private const val TAG = "CalendarWriter"

    val PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

    fun hasPermission(context: Context): Boolean = PERMISSIONS.all {
        context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Alle kalendere på telefonen: først dem, appen kan skrive i, og Google-kalendere før andre.
     * Kalendere med kun læseadgang kommer med, så Indstillinger kan vise, hvorfor de ikke kan vælges.
     */
    fun listCalendars(context: Context): List<DeviceCalendar> =
        queryCalendars(context, null, null).sortedWith(
            compareBy<DeviceCalendar> { !it.canWrite }
                .thenBy { !it.isGoogle }
                .thenBy { it.accountName }
                .thenBy { it.displayName }
        )

    /** Kalenderen med [id], eller null hvis den ikke (længere) findes på telefonen. */
    fun findCalendar(context: Context, id: Long): DeviceCalendar? =
        queryCalendars(context, "${CalendarContract.Calendars._ID} = ?", arrayOf(id.toString())).firstOrNull()

    private fun queryCalendars(context: Context, selection: String?, args: Array<String>?): List<DeviceCalendar> {
        if (!hasPermission(context)) return emptyList()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.SYNC_EVENTS,
            CalendarContract.Calendars.VISIBLE
        )
        val calendars = mutableListOf<DeviceCalendar>()
        try {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI, projection, selection, args, null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    calendars += DeviceCalendar(
                        id = cursor.getLong(0),
                        displayName = cursor.getString(1).orEmpty(),
                        accountName = cursor.getString(2).orEmpty(),
                        accountType = cursor.getString(3).orEmpty(),
                        accessLevel = cursor.getInt(4),
                        syncEvents = cursor.getInt(5) == 1,
                        visible = cursor.getInt(6) == 1
                    )
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Ingen adgang til kalenderen", e)
        }
        return calendars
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
            accounts.forEach { syncNow(it) }
            accounts.size
        } catch (e: Exception) {
            Log.w(TAG, "Kunne ikke starte synkronisering af kalendere", e)
            0
        }
    }

    /** Beder Android synkronisere kalenderne for [account] med det samme. */
    private fun syncNow(account: Account) {
        val extras = Bundle().apply {
            putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
            putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
        }
        try {
            ContentResolver.requestSync(account, CalendarContract.AUTHORITY, extras)
        } catch (e: Exception) {
            Log.w(TAG, "Kunne ikke starte synkronisering af ${account.type}", e)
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

    /**
     * Indsætter "ypso: ampul skiftet 02-12-2026 18:30" i kalenderen [calendarId] som en begivenhed
     * på [minutes] minutter, der starter på skiftetidspunktet. Kalenderen
     * tjekkes først, og noten slås op igen bagefter, så appen kun siger "noteret", når noten
     * faktisk ligger i kalenderen. Ellers fortæller resultatet hvorfor.
     */
    fun insertChangeNote(context: Context, calendarId: Long, part: PartState, minutes: Int): NoteResult {
        val start = part.lastChanged ?: return NoteResult.Failed("delen har ingen skiftedato.")
        if (!hasPermission(context)) {
            return NoteResult.Failed("appen har ikke adgang til kalenderen. Giv adgang under ☰ → Google Kalender.")
        }
        val calendar = findCalendar(context, calendarId)
            ?: return NoteResult.Failed(
                "den valgte kalender findes ikke længere på telefonen. Vælg en kalender igen under ☰ → Google Kalender."
            )
        if (!calendar.canWrite) {
            return NoteResult.Failed("appen må ikke skrive i »${calendar.displayName}« (kun læseadgang).")
        }
        if (calendar.isGoogle && !calendar.syncEvents) {
            return NoteResult.Failed(
                "»${calendar.displayName}« synkroniseres ikke. Slå »Synkroniser« til for kalenderen " +
                    "i Google Kalender-appen."
            )
        }
        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, calendarTitle(part))
            put(CalendarContract.Events.DESCRIPTION, calendarDescription(part))
            put(CalendarContract.Events.DTSTART, start.toEpochMilli())
            put(CalendarContract.Events.DTEND, start.plus(Duration.ofMinutes(minutes.toLong())).toEpochMilli())
            put(CalendarContract.Events.EVENT_TIMEZONE, ZoneId.systemDefault().id)
            put(CalendarContract.Events.HAS_ALARM, 0)
        }
        return try {
            val eventId = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
                ?.lastPathSegment
                ?.toLongOrNull()
                ?: return NoteResult.Failed("telefonens kalender afviste noten.")
            if (eventCalendar(context, eventId) != calendarId) {
                deleteEvent(context, eventId)
                return NoteResult.Failed("noten kunne ikke findes i »${calendar.displayName}« bagefter.")
            }
            // Send noten til Google med det samme i stedet for ved næste planlagte synkronisering.
            if (calendar.accountType != CalendarContract.ACCOUNT_TYPE_LOCAL && calendar.accountName.isNotBlank()) {
                syncNow(Account(calendar.accountName, calendar.accountType))
            }
            NoteResult.Written(eventId, calendar.displayName, hidden = calendar.isGoogle && !calendar.visible)
        } catch (e: Exception) {
            Log.w(TAG, "Kunne ikke skrive kalendernote", e)
            NoteResult.Failed("fejl fra telefonens kalender (${e.javaClass.simpleName}).")
        }
    }

    /** Id på kalenderen, som begivenheden [eventId] ligger i, eller null hvis den ikke findes. */
    private fun eventCalendar(context: Context, eventId: Long): Long? =
        context.contentResolver.query(
            ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
            arrayOf(CalendarContract.Events.CALENDAR_ID),
            null,
            null,
            null
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }

    fun deleteEvent(context: Context, eventId: Long) {
        try {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            context.contentResolver.delete(uri, null, null)
        } catch (e: Exception) {
            Log.w(TAG, "Kunne ikke slette kalendernote $eventId", e)
        }
    }
}
