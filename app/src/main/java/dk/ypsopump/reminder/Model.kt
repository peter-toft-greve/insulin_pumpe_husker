package dk.ypsopump.reminder

import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/**
 * De fem forbrugsdele, der skal skiftes med faste mellemrum, og [ORDER], bestillingen af nye
 * dele. Bestillingen tæller ned og registreres som de andre, men »Bestil« åbner også
 * bestillingsformularen.
 */
enum class PartType(val id: String, val displayName: String, val defaultIntervalDays: Int) {
    INFUSION_SET("infusion", "Infusionssæt", 3),
    AMPOULE("ampoule", "Ampul", 7),
    PUMP_BATTERY("battery", "Pumpebatteri", 30),
    BATTERY_CAP("cap", "Batterilåg", 90),
    SENSOR("sensor", "Sensor", 15),
    ORDER("order", "Bestil nye dele", 30);

    val isOrder: Boolean get() = this == ORDER

    /** Navnet med små bogstaver til brug i sætninger, fx "ampul" eller "bestilling af nye dele". */
    val noun: String get() = if (isOrder) "bestilling af nye dele" else displayName.lowercase(DANISH)

    /** Knappen på forsiden: "Skift", eller "Bestil" for bestillingen. */
    val actionLabel: String get() = if (isOrder) "Bestil" else "Skift"

    /** Begyndelsen på beskeden efter et tryk på knappen: "Ampul skiftet", "Nye dele bestilt". */
    val doneText: String get() = if (isOrder) "Nye dele bestilt" else "$displayName skiftet"

    /** "Næste skift", eller "Næste bestilling" for bestillingen. */
    val nextLabel: String get() = if (isOrder) "Næste bestilling" else "Næste skift"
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

/**
 * Daglig påmindelse: højst én besked om dagen, på klokkeslættet [minuteOfDay] (minutter efter
 * midnat). Så kommer der aldrig beskeder om natten, medmindre man selv vælger et natligt klokkeslæt.
 */
data class ReminderSettings(
    val enabled: Boolean = false,
    val minuteOfDay: Int = DEFAULT_REMINDER_MINUTE
) {
    val time: LocalTime get() = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)

    /** Klokkeslættet flyttet [minutes] minutter, rundt om midnat. */
    fun shifted(minutes: Int): ReminderSettings =
        copy(minuteOfDay = (minuteOfDay + minutes).mod(MINUTES_PER_DAY))
}

/** Standardklokkeslæt for påmindelsen: kl. 08:00. */
const val DEFAULT_REMINDER_MINUTE = 8 * 60

/** Hvor meget −/+ flytter påmindelsens klokkeslæt i Indstillinger. */
const val REMINDER_STEP_MINUTES = 30

private const val MINUTES_PER_DAY = 24 * 60

/** De varigheder, en kalendernote kan have, i minutter. */
val NOTE_MINUTES_CHOICES = listOf(1, 15, 60)

/** Standardvarighed for en kalendernote: 1 minut, så den kun markerer tidspunktet. */
const val DEFAULT_NOTE_MINUTES = 1

/** [minutes], hvis det er et af valgene i [NOTE_MINUTES_CHOICES], ellers standardvarigheden. */
fun noteMinutesOrDefault(minutes: Int?): Int =
    minutes?.takeIf { it in NOTE_MINUTES_CHOICES } ?: DEFAULT_NOTE_MINUTES

data class AppState(
    val parts: List<PartState>,
    val calendar: SelectedCalendar?,
    val reminder: ReminderSettings = ReminderSettings(),
    /** Kalendernotens varighed i minutter, et af [NOTE_MINUTES_CHOICES]. */
    val noteMinutes: Int = DEFAULT_NOTE_MINUTES,
    /** Oplysningerne, der udfyldes i bestillingsformularen. */
    val order: OrderInfo = OrderInfo(),
    /**
     * Den højeste Android-version, som YpsoPump-appen understøtter, fx 15, valgt i Indstillinger.
     * Null, når den ikke er valgt.
     */
    val maxAndroidVersion: Int? = null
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

/**
 * Antal dage fra feltet »Skiftet for … dage siden« i Indstillinger: 0 (i dag) til
 * [MAX_DAYS_AGO]. Null, når feltet er tomt eller tallet er for stort.
 */
fun parseDaysAgo(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 0..MAX_DAYS_AGO }

/** Delene, der aldrig er registreret som skiftet, i fast rækkefølge. */
fun partsMissingDate(parts: List<PartState>): List<PartType> =
    parts.filter { it.lastChanged == null }.map { it.type }.sortedBy { it.ordinal }

/** "ampul", "ampul og sensor", "infusionssæt, ampul og sensor" */
fun danishList(words: List<String>): String = when (words.size) {
    0 -> ""
    1 -> words.single()
    else -> words.dropLast(1).joinToString(", ") + " og " + words.last()
}

/** Delene, der mangler skiftedato, til en sætning: "ampul og sensor", eller "alle dele", når ingen har én. */
fun missingDateNames(missing: List<PartType>): String =
    if (missing.size == PartType.entries.size) "alle dele" else danishList(missing.map { it.noun })

private val calendarStampFormat = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm", DANISH)
private val weekdayFormat = DateTimeFormatter.ofPattern("EEEE", DANISH)
private val shortMonthFormat = DateTimeFormatter.ofPattern("MMM", DANISH)
private val friendlyFormatWithYear = DateTimeFormatter.ofPattern("EEE d. MMM yyyy 'kl.' HH:mm", DANISH)

/** "02-12-2026 18:30" */
fun formatStamp(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
    calendarStampFormat.format(instant.atZone(zone))

/** Datoen uden klokkeslæt, fx "fredag den 11. dec" (månedens forkortelse uden punktum). */
fun formatDay(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
    val date = instant.atZone(zone)
    val month = shortMonthFormat.format(date).trimEnd('.')
    return "${weekdayFormat.format(date)} den ${date.dayOfMonth}. $month"
}

fun formatFriendlyWithYear(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
    friendlyFormatWithYear.format(instant.atZone(zone))

private const val SECONDS_PER_HOUR = 60L * 60
private const val SECONDS_PER_DAY = 24 * SECONDS_PER_HOUR

/**
 * Grov nedtælling med én enhed for tiden mellem [from] og [to] (i vilkårlig rækkefølge).
 * Er der mere end et døgn imellem, vises antal kalenderdage mellem de to datoer ("3 dage"), så
 * tallet passer med datoen for næste skift, uanset hvornår på dagen delen blev skiftet: skal den
 * skiftes i morgen aften, står der "1 dag", også selv om der er 38 timer til.
 * Ellers vises hele timer, rundet til nærmeste hele time ("5 timer"), og "under 1 time" i den
 * sidste time.
 */
fun formatTimeBetween(from: Instant, to: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
    val seconds = Duration.between(from, to).abs().seconds
    return when {
        seconds > SECONDS_PER_DAY -> {
            val dates = listOf(from, to).map { it.atZone(zone).toLocalDate() }
            // Mindst 1: ved skift til vintertid kan et døgn og lidt til falde på samme dato.
            val days = abs(ChronoUnit.DAYS.between(dates[0], dates[1])).coerceAtLeast(1)
            if (days == 1L) "1 dag" else "$days dage"
        }
        seconds >= SECONDS_PER_HOUR -> {
            val hours = (seconds + SECONDS_PER_HOUR / 2) / SECONDS_PER_HOUR
            if (hours == 1L) "1 time" else "$hours timer"
        }
        else -> "under 1 time"
    }
}

fun countdownText(part: PartState, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
    val next = part.nextChange(zone) ?: return "Skiftedato mangler"
    val left = formatTimeBetween(now, next, zone)
    return if (next.isBefore(now)) "$left for sent" else "om $left"
}

fun detailText(part: PartState, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
    val type = part.type
    val next = part.nextChange(zone) ?: return "Tryk »${type.actionLabel}«, når du ${if (type.isOrder) "bestiller" else "skifter"}"
    return if (next.isBefore(now)) {
        "${if (type.isOrder) "Skulle bestilles" else "Skulle skiftes"} ${formatDay(next, zone)}"
    } else {
        "${type.nextLabel} ${formatDay(next, zone)}"
    }
}

/**
 * Titlen på kalendernoten, fx "ypso: ampul skiftet 02-12-2026 18:30", eller
 * "ypso: nye dele bestilt 02-12-2026 18:30" for bestillingen.
 */
fun calendarTitle(part: PartState, zone: ZoneId = ZoneId.systemDefault()): String =
    "ypso: ${part.type.doneText.lowercase(DANISH)} ${part.lastChanged?.let { formatStamp(it, zone) } ?: ""}".trim()

fun calendarDescription(part: PartState, zone: ZoneId = ZoneId.systemDefault()): String {
    val next = part.nextChange(zone)
    val what = if (part.type.isOrder) "nye dele" else part.type.noun
    val nextLine = if (next != null) {
        "${part.type.nextLabel} af $what: ${formatFriendlyWithYear(next, zone)} (interval ${part.intervalDays} dage)."
    } else {
        ""
    }
    return "$nextLine\nOprettet af YpsoPump Reminder.".trim()
}

/**
 * Overskriften på påmindelsen: "Husk at skifte ampul", "Husk at bestille nye dele",
 * "Husk at skifte 2 dele" eller "Husk at skifte ampul og bestille nye dele".
 */
fun reminderTitle(parts: List<PartState>): String {
    val changes = parts.filterNot { it.type.isOrder }
    val order = if (parts.any { it.type.isOrder }) "bestille nye dele" else null
    val change = when (changes.size) {
        0 -> null
        1 -> "skifte ${changes.single().type.noun}"
        else -> "skifte ${changes.size} dele"
    }
    return "Husk at " + listOfNotNull(change, order).joinToString(" og ")
}

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm", DANISH)

/** "08:00" */
fun formatClock(time: LocalTime): String = clockFormat.format(time)

/** Det første tidspunkt efter [now], hvor klokken er [time]: i dag, eller i morgen hvis det er passeret. */
fun nextReminderAt(now: Instant, time: LocalTime, zone: ZoneId = ZoneId.systemDefault()): Instant {
    val today = now.atZone(zone).toLocalDate()
    val todayAt = today.atTime(time).atZone(zone).toInstant()
    return if (todayAt.isAfter(now)) todayAt else today.plusDays(1).atTime(time).atZone(zone).toInstant()
}

/**
 * De dele, påmindelsen ved [now] skal nævne: dem, der er overskredet, og dem, der skal skiftes
 * inden for det næste døgn, dvs. før næste dags påmindelse. Så får hvert skift en besked, inden
 * det skal ske, også når det falder om aftenen eller natten, og beskeden kommer altid på det
 * valgte klokkeslæt. Den mest presserende står først.
 */
fun partsToRemind(parts: List<PartState>, now: Instant, zone: ZoneId = ZoneId.systemDefault()): List<PartState> {
    val until = now.plus(Duration.ofDays(1))
    return parts
        .mapNotNull { part -> part.nextChange(zone)?.let { next -> part to next } }
        .filter { (_, next) -> next < until }
        .sortedBy { (_, next) -> next }
        .map { (part, _) -> part }
}

/** Hvornår delen skal skiftes, til påmindelsen: "i dag kl. 21:00", "i morgen kl. 07:30" eller "5 timer for sent". */
fun reminderWhen(part: PartState, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
    val next = part.nextChange(zone) ?: return "ikke registreret"
    if (!next.isAfter(now)) return "${formatTimeBetween(next, now, zone)} for sent"
    val nextLocal = next.atZone(zone)
    val today = now.atZone(zone).toLocalDate()
    val day = when (nextLocal.toLocalDate()) {
        today -> "i dag"
        today.plusDays(1) -> "i morgen"
        else -> formatDay(next, zone)
    }
    return "$day kl. ${clockFormat.format(nextLocal)}"
}

/** Én linje i påmindelsen, fx "Infusionssæt: i dag kl. 21:00". */
fun reminderLine(part: PartState, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
    "${part.type.displayName}: ${reminderWhen(part, now, zone)}"

/**
 * Ændringerne af delene i Indstillinger, klar til at gemme: kun intervaller og skiftetidspunkter,
 * der er ændret og gyldige. [invalid] er delene med et ugyldigt felt (tomt interval eller et for
 * stort antal dage i »Skiftet for«); de ugyldige værdier gemmes ikke.
 */
data class PartChanges(
    val intervals: Map<PartType, Int>,
    val lastChanged: Map<PartType, Instant>,
    val invalid: List<PartType>
) {
    val isEmpty: Boolean get() = intervals.isEmpty() && lastChanged.isEmpty()
}

/**
 * Sammenligner kladderne i Indstillinger med de gemte [parts]. [intervalTexts] er felterne
 * »Mellem skift«, [lastChangedDrafts] de nye skiftetidspunkter (null = ingen), og [invalidDates]
 * de dele, hvor »Skiftet for … dage siden« har et ugyldigt tal.
 */
fun partChanges(
    parts: List<PartState>,
    intervalTexts: Map<PartType, String>,
    lastChangedDrafts: Map<PartType, Instant?>,
    invalidDates: Set<PartType> = emptySet()
): PartChanges {
    val intervals = mutableMapOf<PartType, Int>()
    val lastChanged = mutableMapOf<PartType, Instant>()
    val invalid = invalidDates.toMutableSet()
    for (part in parts) {
        val text = intervalTexts[part.type]
        if (text != null) {
            val days = text.trim().toIntOrNull()
            when {
                days == null || days !in 1..MAX_INTERVAL_DAYS -> invalid += part.type
                days != part.intervalDays -> intervals[part.type] = days
            }
        }
        val draft = lastChangedDrafts[part.type]
        if (draft != null && draft != part.lastChanged) lastChanged[part.type] = draft
    }
    return PartChanges(intervals, lastChanged, invalid.sortedBy { it.ordinal })
}

/**
 * Beskeden, når man går tilbage fra Indstillinger, og ændringerne af delene er gemt. Null, når
 * der ikke var noget at gemme.
 */
fun partChangesMessage(changes: PartChanges): String? {
    val invalid = danishList(changes.invalid.map { it.noun })
    return when {
        changes.invalid.isEmpty() -> if (changes.isEmpty) null else "Ændringerne af delene er gemt."
        changes.isEmpty -> "Ikke gemt: et ugyldigt felt for $invalid."
        else -> "Ændringerne af delene er gemt, undtagen et ugyldigt felt for $invalid."
    }
}
