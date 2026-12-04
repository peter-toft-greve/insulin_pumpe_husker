package dk.ypsopump.reminder

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** De fem forbrugsdele, der skal skiftes med faste mellemrum. */
enum class PartType(val id: String, val displayName: String, val defaultIntervalDays: Int) {
    INFUSION_SET("infusion", "Infusionssæt", 3),
    AMPOULE("ampoule", "Ampul", 7),
    PUMP_BATTERY("battery", "Pumpebatteri", 30),
    BATTERY_CAP("cap", "Batterilåg", 90),
    SENSOR("sensor", "Sensor", 15);

    /** Navnet med små bogstaver til brug i sætninger og kalendernoter, fx "ampul". */
    val noun: String get() = displayName.lowercase(DANISH)
}

enum class Urgency { UNKNOWN, OVERDUE, DUE_SOON, NORMAL, LATER }

data class PartState(
    val type: PartType,
    val intervalDays: Int,
    /** Hvornår delen sidst blev skiftet, eller null hvis det aldrig er registreret. */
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

    /** 1,0 lige efter et skift, falder til 0,0 når delen skal skiftes. */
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

/** Resultatet af et tryk på "Skift", gemt så skiftet kan fortrydes. */
data class ChangeResult(
    val part: PartState,
    val previous: Instant?,
    /** Kalendernotens id, når den er skrevet og fundet igen i kalenderen. */
    val calendarEventId: Long? = null,
    /** Navnet på kalenderen, noten blev skrevet i. */
    val calendarName: String? = null,
    /** Kalenderen er skjult i Google Kalender-appen, så noten ikke kan ses dér. */
    val calendarHidden: Boolean = false,
    /** Hvorfor noten ikke blev skrevet, når der er valgt en kalender. */
    val calendarError: String? = null
)

val DANISH: Locale = Locale.forLanguageTag("da-DK")

/** Øvre grænse for "dag −1" i topbjælken og for "Til næste skift" i Indstillinger. */
const val MAX_DAYS_AGO = 365

/** Største interval, der kan vælges i Indstillinger (feltet har plads til tre cifre). */
const val MAX_INTERVAL_DAYS = 999

/** Tidspunktet nu flyttet [daysAgo] kalenderdage tilbage (samme klokkeslæt). */
fun changedAt(daysAgo: Int, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): Instant =
    now.atZone(zone).minusDays(daysAgo.toLong()).toInstant()

/**
 * Flytter [lastChanged] [days] kalenderdage, så næste skift kommer tilsvarende senere (positiv)
 * eller tidligere (negativ). Bruges af +/− ved "Til næste skift" i Indstillinger.
 * En del, der aldrig er registreret, regnes som skiftet nu. Resultatet holdes mellem
 * [MAX_DAYS_AGO] dage siden og nu, så et skift aldrig kommer til at ligge i fremtiden.
 */
fun shiftLastChanged(
    lastChanged: Instant?,
    days: Int,
    now: Instant = Instant.now(),
    zone: ZoneId = ZoneId.systemDefault()
): Instant {
    val base = lastChanged ?: now
    val shifted = base.atZone(zone).plusDays(days.toLong()).toInstant()
    return shifted.coerceIn(changedAt(MAX_DAYS_AGO, now, zone), now)
}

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

private const val SECONDS_PER_HOUR = 60L * 60
private const val SECONDS_PER_DAY = 24 * SECONDS_PER_HOUR

/**
 * Grov nedtælling med én enhed: hele dage, når der er mere end et døgn tilbage ("3 dage"),
 * ellers hele timer ("5 timer"), og "under 1 time" i den sidste time.
 * Dage og timer rundes til nærmeste hele tal.
 */
fun formatDuration(duration: Duration): String {
    val seconds = duration.abs().seconds
    return when {
        seconds > SECONDS_PER_DAY -> {
            val days = (seconds + SECONDS_PER_DAY / 2) / SECONDS_PER_DAY
            if (days == 1L) "1 dag" else "$days dage"
        }
        seconds >= SECONDS_PER_HOUR -> {
            val hours = (seconds + SECONDS_PER_HOUR / 2) / SECONDS_PER_HOUR
            if (hours == 1L) "1 time" else "$hours timer"
        }
        else -> "under 1 time"
    }
}

fun countdownText(part: PartState, now: Instant): String {
    val left = part.remaining(now) ?: return "Ikke registreret"
    return if (left.isNegative) "${formatDuration(left)} for sent" else "om ${formatDuration(left)}"
}

fun detailText(part: PartState, now: Instant): String {
    val next = part.nextChange() ?: return "Tryk »Skift«, når du skifter"
    return if (part.urgency(now) == Urgency.OVERDUE) {
        "Skulle skiftes ${formatFriendly(next)}"
    } else {
        "Næste skift ${formatFriendly(next)}"
    }
}

/** Titlen på kalendernoten, fx "ypso: ampul skiftet 02-12-2026 18:30". */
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
