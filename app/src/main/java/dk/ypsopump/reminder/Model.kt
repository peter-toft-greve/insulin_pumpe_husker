package dk.ypsopump.reminder

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The five consumables that have to be replaced regularly. */
enum class PartType(val id: String, val displayName: String, val defaultIntervalDays: Int) {
    INFUSION_SET("infusion", "Infusionssæt", 3),
    AMPOULE("ampoule", "Ampul", 7),
    PUMP_BATTERY("battery", "Pumpebatteri", 30),
    BATTERY_CAP("cap", "Batterilåg", 90),
    SENSOR("sensor", "Sensor", 15);

    /** Lower-case name used in sentences and calendar notes, e.g. "ampul". */
    val noun: String get() = displayName.lowercase(DANISH)
}

enum class Urgency { UNKNOWN, OVERDUE, DUE_SOON, NORMAL, LATER }

data class PartState(
    val type: PartType,
    val intervalDays: Int,
    /** When the part was last replaced, or null if it has never been registered. */
    val lastChanged: Instant?
) {
    fun nextChange(zone: ZoneId = ZoneId.systemDefault()): Instant? =
        lastChanged?.atZone(zone)?.plusDays(intervalDays.toLong())?.toInstant()

    fun remaining(now: Instant): Duration? = nextChange()?.let { Duration.between(now, it) }

    fun urgency(now: Instant): Urgency {
        val left = remaining(now) ?: return Urgency.UNKNOWN
        return when {
            left.isNegative -> Urgency.OVERDUE
            left <= Duration.ofHours(24) -> Urgency.DUE_SOON
            left > Duration.ofDays(7) -> Urgency.LATER
            else -> Urgency.NORMAL
        }
    }

    /** 1.0 right after a replacement, falling to 0.0 when the part is due. */
    fun remainingFraction(now: Instant): Float {
        val last = lastChanged ?: return 0f
        val next = nextChange() ?: return 0f
        val total = Duration.between(last, next).toMillis().toFloat()
        if (total <= 0f) return 0f
        val left = Duration.between(now, next).toMillis().toFloat()
        return (left / total).coerceIn(0f, 1f)
    }
}

data class SelectedCalendar(val id: Long, val label: String)

data class AppState(
    val parts: List<PartState>,
    val calendar: SelectedCalendar?
)

/** Outcome of pressing "Skiftet", kept so the change can be undone. */
data class ChangeResult(
    val part: PartState,
    val previous: Instant?,
    val calendarEventId: Long?,
    val calendarFailed: Boolean
)

val DANISH: Locale = Locale.forLanguageTag("da-DK")

/** Upper limit for the "dag −1" button. */
const val MAX_DAYS_AGO = 365

/** The current time moved [daysAgo] calendar days back (same time of day). */
fun changedAt(daysAgo: Int, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): Instant =
    now.atZone(zone).minusDays(daysAgo.toLong()).toInstant()

private val calendarStampFormat = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm", DANISH)
private val friendlyFormat = DateTimeFormatter.ofPattern("EEE d. MMM 'kl.' HH:mm", DANISH)
private val friendlyFormatWithYear = DateTimeFormatter.ofPattern("EEE d. MMM yyyy 'kl.' HH:mm", DANISH)

/** "02-12-2026 18:30" */
fun formatStamp(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
    calendarStampFormat.format(instant.atZone(zone))

/** "tir. 9. dec. kl. 18:30" */
fun formatFriendly(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
    friendlyFormat.format(instant.atZone(zone))

fun formatFriendlyWithYear(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
    friendlyFormatWithYear.format(instant.atZone(zone))

/** "6 dage 23 t", "5 t 12 min", "40 min". Rounds up to whole minutes. */
fun formatDuration(duration: Duration): String {
    val totalMinutes = (duration.abs().seconds + 59) / 60
    val days = totalMinutes / (24 * 60)
    val hours = totalMinutes % (24 * 60) / 60
    val minutes = totalMinutes % 60
    val dayWord = if (days == 1L) "dag" else "dage"
    return when {
        days > 0 && hours > 0 -> "$days $dayWord $hours t"
        days > 0 -> "$days $dayWord"
        hours > 0 && minutes > 0 -> "$hours t $minutes min"
        hours > 0 -> "$hours t"
        else -> "$minutes min"
    }
}

fun countdownText(part: PartState, now: Instant): String {
    val left = part.remaining(now) ?: return "Ikke registreret"
    return if (left.isNegative) "${formatDuration(left)} for sent" else "om ${formatDuration(left)}"
}

fun detailText(part: PartState, now: Instant): String {
    val next = part.nextChange() ?: return "Tryk »Skiftet«, når du skifter"
    return if (part.urgency(now) == Urgency.OVERDUE) {
        "Skulle skiftes ${formatFriendly(next)}"
    } else {
        "Næste skift ${formatFriendly(next)}"
    }
}

/** Title of the calendar note, e.g. "ypso: ampul skiftet 02-12-2026 18:30". */
fun calendarTitle(part: PartState, zone: ZoneId = ZoneId.systemDefault()): String =
    "ypso: ${part.type.noun} skiftet ${part.lastChanged?.let { formatStamp(it, zone) } ?: ""}".trim()

fun calendarDescription(part: PartState): String {
    val next = part.nextChange()
    val nextLine = if (next != null) {
        "Næste skift af ${part.type.noun}: ${formatFriendlyWithYear(next)} (interval ${part.intervalDays} dage)."
    } else {
        ""
    }
    return "$nextLine\nOprettet af YpsoPump Reminder.".trim()
}
