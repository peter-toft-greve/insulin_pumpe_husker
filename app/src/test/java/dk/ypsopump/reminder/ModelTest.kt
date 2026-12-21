package dk.ypsopump.reminder

import java.time.Duration
import java.time.Instant
import java.time.LocalTime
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
    fun countdownShowsCalendarDaysAboveOneDayAndHoursBelow() {
        fun after(duration: Duration) = formatTimeBetween(now, now.plus(duration), copenhagen)
        // Mere end et døgn tilbage: antal kalenderdage fra i dag (2. dec, kl. 18:30) til datoen.
        assertEquals("7 dage", after(Duration.ofDays(7).minusSeconds(20)))
        assertEquals("2 dage", after(Duration.ofHours(37)))           // 4. dec kl. 07:30
        assertEquals("2 dage", after(Duration.ofHours(30)))           // 4. dec kl. 00:30
        assertEquals("1 dag", after(Duration.ofHours(29)))            // 3. dec kl. 23:30
        assertEquals("1 dag", after(Duration.ofHours(24).plusMinutes(1)))
        // Et døgn eller mindre: kun timer, rundet til nærmeste hele time.
        assertEquals("24 timer", after(Duration.ofHours(24)))
        assertEquals("24 timer", after(Duration.ofMinutes(23 * 60 + 40)))
        assertEquals("5 timer", after(Duration.ofMinutes(5 * 60 + 12)))
        assertEquals("1 time", after(Duration.ofMinutes(70)))
        assertEquals("under 1 time", after(Duration.ofMinutes(40)))
        // Overskredet tid vises på samme måde: 29. nov kl. 20:30 er 3 dage før 2. dec.
        assertEquals("3 dage", after(Duration.ofHours(-70)))
    }

    @Test
    fun daysLeftMatchTheDateOfTheNextChange() {
        // Infusionssæt skiftet sent om aftenen den 19. dec: næste skift den 22. dec kl. 22:00.
        val lateEvening = ZonedDateTime.of(2026, 12, 19, 22, 0, 0, 0, copenhagen).toInstant()
        val infusion = part(PartType.INFUSION_SET, 3, lateEvening)
        fun on(day: Int, hour: Int) = ZonedDateTime.of(2026, 12, day, hour, 0, 0, 0, copenhagen).toInstant()

        // Om morgenen den 21. er der 38 timer til, men skiftet er i morgen: 1 dag, ikke 2.
        assertEquals("om 1 dag", countdownText(infusion, on(21, 8), copenhagen))
        assertEquals("tirsdag den 22. dec", formatDay(infusion.nextChange(copenhagen)!!, copenhagen))
        // Om morgenen den 20.: 62 timer, men 2 dage til den 22.
        assertEquals("om 2 dage", countdownText(infusion, on(20, 8), copenhagen))
        // Sidste døgn: timer.
        assertEquals("om 2 timer", countdownText(infusion, on(22, 20), copenhagen))

        // Skiftet tidligt om morgenen den 19.: næste skift den 22. kl. 06:00.
        val earlyMorning = part(PartType.INFUSION_SET, 3, on(19, 6))
        assertEquals("om 2 dage", countdownText(earlyMorning, on(20, 5), copenhagen))
        assertEquals("om 1 dag", countdownText(earlyMorning, on(21, 5), copenhagen))
        assertEquals("om 22 timer", countdownText(earlyMorning, on(21, 8), copenhagen))

        // Overskredet: dage tælles også efter datoen. Skulle skiftes den 22. kl. 22:00.
        assertEquals("2 dage for sent", countdownText(infusion, on(24, 8), copenhagen))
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
        assertEquals("om 5 dage", countdownText(ampoule, now, copenhagen))
    }

    @Test
    fun plusAndMinusMoveTheNextChangeOneDay() {
        val twoDaysAgo = changedAt(daysAgo = 2, now = now, zone = copenhagen)
        // "+" ved "Til næste skift": næste skift en dag senere.
        val later = shiftLastChanged(twoDaysAgo, 1, now, copenhagen)
        assertEquals(changedAt(1, now, copenhagen), later)
        assertEquals("om 6 dage", countdownText(part(PartType.AMPOULE, 7, later), now, copenhagen))
        // "−": næste skift en dag tidligere.
        val earlier = shiftLastChanged(twoDaysAgo, -1, now, copenhagen)
        assertEquals("om 4 dage", countdownText(part(PartType.AMPOULE, 7, earlier), now, copenhagen))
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
    fun nextChangeIsShownAsDateWithoutTime() {
        val friday = ZonedDateTime.of(2026, 12, 11, 18, 30, 0, 0, copenhagen).toInstant()
        assertEquals("fredag den 11. dec", formatDay(friday, copenhagen))
        val monday = ZonedDateTime.of(2027, 5, 3, 0, 15, 0, 0, copenhagen).toInstant()
        assertEquals("mandag den 3. maj", formatDay(monday, copenhagen))
    }

    @Test
    fun reminderComesAtTheChosenTimeTodayOrTomorrow() {
        val eight = LocalTime.of(8, 0)
        val tomorrowAtEight = ZonedDateTime.of(2026, 12, 3, 8, 0, 0, 0, copenhagen).toInstant()
        assertEquals(tomorrowAtEight, nextReminderAt(now, eight, copenhagen))
        val todayAtNine = ZonedDateTime.of(2026, 12, 2, 21, 0, 0, 0, copenhagen).toInstant()
        assertEquals(todayAtNine, nextReminderAt(now, LocalTime.of(21, 0), copenhagen))
        // Præcis på klokkeslættet er det næste påmindelse i morgen.
        assertEquals(
            ZonedDateTime.of(2026, 12, 4, 8, 0, 0, 0, copenhagen).toInstant(),
            nextReminderAt(tomorrowAtEight, eight, copenhagen)
        )
        // −/+ går rundt om midnat.
        assertEquals(LocalTime.of(23, 30), ReminderSettings(minuteOfDay = 0).shifted(-30).time)
        assertEquals(LocalTime.of(0, 0), ReminderSettings(minuteOfDay = 23 * 60 + 30).shifted(30).time)
    }

    @Test
    fun reminderNamesEverythingDueBeforeTomorrowsReminder() {
        // Påmindelsen kl. 08:00 den 3. december.
        val at = ZonedDateTime.of(2026, 12, 3, 8, 0, 0, 0, copenhagen).toInstant()
        fun dueAt(type: PartType, days: Int, hour: Int, minute: Int = 0): PartState {
            val due = ZonedDateTime.of(2026, 12, 3, hour, minute, 0, 0, copenhagen).plusDays(days.toLong())
            return part(type, 3, due.minusDays(3).toInstant())
        }
        val evening = dueAt(PartType.INFUSION_SET, 0, 21)    // om 13 timer: ville blive glemt med en 12-timersgrænse
        val earlyTomorrow = dueAt(PartType.AMPOULE, 1, 7, 30) // næste påmindelse ville være for sent
        val laterTomorrow = dueAt(PartType.SENSOR, 1, 9)     // nås af påmindelsen i morgen
        val overdue = dueAt(PartType.PUMP_BATTERY, 0, 3)     // 5 timer for sent
        val unknown = part(PartType.BATTERY_CAP, 90, null)

        val remind = partsToRemind(listOf(laterTomorrow, unknown, earlyTomorrow, evening, overdue), at, copenhagen)
        assertEquals(listOf(overdue, evening, earlyTomorrow), remind)
        assertEquals(
            listOf("Pumpebatteri: 5 timer for sent", "Infusionssæt: i dag kl. 21:00", "Ampul: i morgen kl. 07:30"),
            remind.map { reminderLine(it, at, copenhagen) }
        )
    }

    @Test
    fun noteLengthIsOneOfTheChoices() {
        assertEquals(listOf(1, 15, 60), NOTE_MINUTES_CHOICES)
        assertEquals(15, noteMinutesOrDefault(15))
        assertEquals(60, noteMinutesOrDefault(60))
        // Intet gemt endnu, eller en ugyldig værdi: 1 minut.
        assertEquals(1, noteMinutesOrDefault(null))
        assertEquals(1, noteMinutesOrDefault(30))
    }

    @Test
    fun unknownPartHasNoNextChange() {
        assertNull(part(PartType.SENSOR, 15, null).nextChange())
        assertEquals("Skiftedato mangler", countdownText(part(PartType.SENSOR, 15, null), now))
    }

    @Test
    fun daysSinceChangeMustBeAWholeNumberUpToAYear() {
        assertEquals(0, parseDaysAgo("0"))
        assertEquals(12, parseDaysAgo(" 12 "))
        assertEquals(365, parseDaysAgo("365"))
        assertNull(parseDaysAgo(""))
        assertNull(parseDaysAgo("366"))
        assertNull(parseDaysAgo("-1"))
    }

    @Test
    fun missingDatesAreNamedInDanish() {
        val parts = PartType.entries.map { part(it, it.defaultIntervalDays, now) }
        assertEquals(emptyList<PartType>(), partsMissingDate(parts))

        val someMissing = parts.map {
            if (it.type == PartType.SENSOR || it.type == PartType.AMPOULE) it.copy(lastChanged = null) else it
        }
        // Fast rækkefølge, uanset listens rækkefølge.
        assertEquals(listOf(PartType.AMPOULE, PartType.SENSOR), partsMissingDate(someMissing.reversed()))
        assertEquals("ampul og sensor", missingDateNames(partsMissingDate(someMissing)))
        assertEquals("ampul", missingDateNames(listOf(PartType.AMPOULE)))
        assertEquals(
            "infusionssæt, ampul og sensor",
            missingDateNames(listOf(PartType.INFUSION_SET, PartType.AMPOULE, PartType.SENSOR))
        )
        assertEquals("alle dele", missingDateNames(PartType.entries))
    }
}
