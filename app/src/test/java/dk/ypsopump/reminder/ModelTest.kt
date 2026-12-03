package dk.ypsopump.reminder

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelTest {
    private val copenhagen = ZoneId.of("Europe/Copenhagen")
    private val now: Instant = ZonedDateTime.of(2026, 12, 2, 18, 30, 0, 0, copenhagen).toInstant()

    private fun part(type: PartType, interval: Int, lastChanged: Instant?) =
        PartState(type, interval, lastChanged)

    @Test
    fun countdownShowsWholeDaysAboveOneDayAndHoursBelow() {
        // Mere end et døgn tilbage: kun dage, rundet til nærmeste hele dag.
        assertEquals("7 dage", formatDuration(Duration.ofDays(7).minusSeconds(20)))
        assertEquals("2 dage", formatDuration(Duration.ofHours(37)))
        assertEquals("1 dag", formatDuration(Duration.ofHours(30)))
        assertEquals("1 dag", formatDuration(Duration.ofHours(24).plusMinutes(1)))
        // Et døgn eller mindre: kun timer, rundet til nærmeste hele time.
        assertEquals("24 timer", formatDuration(Duration.ofHours(24)))
        assertEquals("24 timer", formatDuration(Duration.ofMinutes(23 * 60 + 40)))
        assertEquals("5 timer", formatDuration(Duration.ofMinutes(5 * 60 + 12)))
        assertEquals("1 time", formatDuration(Duration.ofMinutes(70)))
        assertEquals("under 1 time", formatDuration(Duration.ofMinutes(40)))
        // Overskredet tid vises på samme måde.
        assertEquals("3 dage", formatDuration(Duration.ofHours(-70)))
    }

    @Test
    fun countdownTextForUpcomingAndOverdueParts() {
        val infusion = PartType.INFUSION_SET
        // Skiftet for 2 dage og 5 timer siden med 3 dages interval: 19 timer tilbage.
        val dueSoon = part(infusion, 3, now.minus(Duration.ofHours(53)))
        assertEquals("om 19 timer", countdownText(dueSoon, now))
        // Skiftet for 3 dage og 5 timer siden: 5 timer for sent.
        val overdue = part(infusion, 3, now.minus(Duration.ofHours(77)))
        assertEquals("5 timer for sent", countdownText(overdue, now))
    }

    @Test
    fun urgencyFollowsTheSpecification() {
        val infusion = PartType.INFUSION_SET
        assertEquals(Urgency.UNKNOWN, part(infusion, 3, null).urgency(now))
        // Skiftet for 1 dag siden med 3 dages interval: 2 dage tilbage.
        assertEquals(Urgency.NORMAL, part(infusion, 3, now.minus(Duration.ofDays(1))).urgency(now))
        // 23 timer tilbage: rød ramme.
        assertEquals(
            Urgency.DUE_SOON,
            part(infusion, 3, now.minus(Duration.ofHours(49))).urgency(now)
        )
        // Overskredet: rød baggrund.
        assertEquals(Urgency.OVERDUE, part(infusion, 3, now.minus(Duration.ofDays(4))).urgency(now))
        // Mere end en uge tilbage: grå.
        assertEquals(Urgency.LATER, part(PartType.BATTERY_CAP, 90, now).urgency(now))
    }

    @Test
    fun dayMinusOneMovesTheChangeBackWholeDays() {
        val twoDaysAgo = changedAt(daysAgo = 2, now = now, zone = copenhagen)
        assertEquals(
            ZonedDateTime.of(2026, 11, 30, 18, 30, 0, 0, copenhagen).toInstant(),
            twoDaysAgo
        )
        assertEquals(now, changedAt(daysAgo = 0, now = now, zone = copenhagen))

        // Ampul skiftet for to dage siden med 7 dages interval: 5 dage tilbage.
        val ampoule = part(PartType.AMPOULE, 7, twoDaysAgo)
        assertEquals("om 5 dage", countdownText(ampoule, now))
    }

    @Test
    fun plusAndMinusMoveTheNextChangeOneDay() {
        val twoDaysAgo = changedAt(daysAgo = 2, now = now, zone = copenhagen)
        // "+" ved "Til næste skift": næste skift en dag senere.
        val later = shiftLastChanged(twoDaysAgo, 1, now, copenhagen)
        assertEquals(changedAt(1, now, copenhagen), later)
        assertEquals("om 6 dage", countdownText(part(PartType.AMPOULE, 7, later), now))
        // "−": næste skift en dag tidligere.
        val earlier = shiftLastChanged(twoDaysAgo, -1, now, copenhagen)
        assertEquals("om 4 dage", countdownText(part(PartType.AMPOULE, 7, earlier), now))
    }

    @Test
    fun shiftingNeverPutsTheChangeInTheFuture() {
        // Aldrig registreret: regnes som skiftet nu.
        assertEquals(now, shiftLastChanged(null, 1, now, copenhagen))
        assertEquals(changedAt(1, now, copenhagen), shiftLastChanged(null, -1, now, copenhagen))
        // Skiftet for 10 timer siden: "+" stopper ved nu.
        assertEquals(now, shiftLastChanged(now.minus(Duration.ofHours(10)), 1, now, copenhagen))
        // Højst MAX_DAYS_AGO dage tilbage.
        val earliest = changedAt(MAX_DAYS_AGO, now, copenhagen)
        assertEquals(earliest, shiftLastChanged(earliest, -1, now, copenhagen))
    }

    @Test
    fun remainingFractionCountsDownFromFull() {
        val fresh = part(PartType.AMPOULE, 7, now)
        assertEquals(1f, fresh.remainingFraction(now), 0.001f)
        val halfway = part(PartType.AMPOULE, 2, now.minus(Duration.ofDays(1)))
        assertEquals(0.5f, halfway.remainingFraction(now), 0.02f)
        val overdue = part(PartType.AMPOULE, 2, now.minus(Duration.ofDays(5)))
        assertEquals(0f, overdue.remainingFraction(now), 0.001f)
        assertEquals(0f, part(PartType.AMPOULE, 7, null).remainingFraction(now), 0.001f)
    }

    @Test
    fun calendarTitleMatchesRequestedFormat() {
        val ampoule = part(PartType.AMPOULE, 7, now)
        assertEquals("ypso: ampul skiftet 02-12-2026 18:30", calendarTitle(ampoule, copenhagen))
        val cap = part(PartType.BATTERY_CAP, 90, now)
        assertEquals("ypso: batterilåg skiftet 02-12-2026 18:30", calendarTitle(cap, copenhagen))
    }

    @Test
    fun unknownPartHasNoNextChange() {
        assertNull(part(PartType.SENSOR, 15, null).nextChange())
        assertEquals("Ikke registreret", countdownText(part(PartType.SENSOR, 15, null), now))
    }
}
