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
    fun durationIsRoundedUpToWholeMinutes() {
        assertEquals("7 dage", formatDuration(Duration.ofDays(7).minusSeconds(20)))
        assertEquals("1 dag 3 t", formatDuration(Duration.ofHours(27)))
        assertEquals("5 t 12 min", formatDuration(Duration.ofMinutes(5 * 60 + 12)))
        assertEquals("2 t", formatDuration(Duration.ofHours(2)))
        assertEquals("40 min", formatDuration(Duration.ofMinutes(40)))
        assertEquals("1 dag 3 t", formatDuration(Duration.ofHours(-27)))
    }

    @Test
    fun urgencyFollowsTheSpecification() {
        val infusion = PartType.INFUSION_SET
        assertEquals(Urgency.UNKNOWN, part(infusion, 3, null).urgency(now))
        // Changed 1 day ago with a 3 day interval: 2 days left.
        assertEquals(Urgency.NORMAL, part(infusion, 3, now.minus(Duration.ofDays(1))).urgency(now))
        // 23 hours left: red frame.
        assertEquals(
            Urgency.DUE_SOON,
            part(infusion, 3, now.minus(Duration.ofHours(49))).urgency(now)
        )
        // Past due: red background.
        assertEquals(Urgency.OVERDUE, part(infusion, 3, now.minus(Duration.ofDays(4))).urgency(now))
        // More than a week left: grayed out.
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

        // Ampoule changed two days ago with a 7 day interval: 5 days left.
        val ampoule = part(PartType.AMPOULE, 7, twoDaysAgo)
        assertEquals("om 5 dage", countdownText(ampoule, now))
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
