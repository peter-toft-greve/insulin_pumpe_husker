package dk.ypsopump.reminder

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tilbage fra Indstillinger og Bestillingsinfo gemmer de gyldige ændringer ligesom »Gem«. */
class SettingsBackTest {
    private val copenhagen = ZoneId.of("Europe/Copenhagen")
    private val now: Instant = ZonedDateTime.of(2026, 12, 21, 18, 30, 0, 0, copenhagen).toInstant()
    private val today = LocalDate.of(2026, 12, 21)

    private val saved = PartType.entries.map { type ->
        PartState(type, type.defaultIntervalDays, if (type == PartType.ORDER) null else now)
    }
    private val unchangedIntervals = saved.associate { it.type to it.intervalDays.toString() }
    private val unchangedDates = saved.associate { it.type to it.lastChanged }

    @Test
    fun orderDateTypedInSettingsIsSavedOnBack() {
        // Fejlen i 0.3.4: »Skiftet for 3 dage siden« for bestillingen forsvandt ved tilbage.
        val threeDaysAgo = changedAt(3, now, copenhagen)
        val changes = partChanges(saved, unchangedIntervals, unchangedDates + (PartType.ORDER to threeDaysAgo))
        assertEquals(mapOf(PartType.ORDER to threeDaysAgo), changes.lastChanged)
        assertEquals(emptyMap<PartType, Int>(), changes.intervals)
        assertEquals(emptyList<PartType>(), changes.invalid)
        assertEquals("Ændringerne af delene er gemt.", partChangesMessage(changes))
    }

    @Test
    fun nothingChangedMeansNothingToSave() {
        val changes = partChanges(saved, unchangedIntervals, unchangedDates)
        assertTrue(changes.isEmpty)
        assertNull(partChangesMessage(changes))
    }

    @Test
    fun onlyChangedIntervalsAreSaved() {
        val changes = partChanges(saved, unchangedIntervals + (PartType.SENSOR to "14"), unchangedDates)
        assertEquals(mapOf(PartType.SENSOR to 14), changes.intervals)
        assertTrue(changes.lastChanged.isEmpty())
    }

    @Test
    fun invalidFieldsAreLeftOutAndNamed() {
        val threeDaysAgo = changedAt(3, now, copenhagen)
        val changes = partChanges(
            saved,
            unchangedIntervals + (PartType.AMPOULE to "") + (PartType.SENSOR to "0"),
            unchangedDates + (PartType.INFUSION_SET to threeDaysAgo)
        )
        assertEquals(listOf(PartType.AMPOULE, PartType.SENSOR), changes.invalid)
        assertEquals(mapOf(PartType.INFUSION_SET to threeDaysAgo), changes.lastChanged)
        assertTrue(changes.intervals.isEmpty())
        assertEquals(
            "Ændringerne af delene er gemt, undtagen et ugyldigt felt for ampul og sensor.",
            partChangesMessage(changes)
        )

        // Et for stort tal i »Skiftet for« for bestillingen, og intet andet ændret.
        val onlyInvalid = partChanges(saved, unchangedIntervals, unchangedDates, invalidDates = setOf(PartType.ORDER))
        assertEquals("Ikke gemt: et ugyldigt felt for bestilling af nye dele.", partChangesMessage(onlyInvalid))
    }

    @Test
    fun orderInfoIsSavedOnBack() {
        val info = OrderInfo(firstName = "Anna", postalCode = "8000")
        val draft = info.copy(lastName = "Hansen ", region = Region.NORD)
        val result = orderInfoOnBack(draft, info, today)
        assertEquals(info.copy(lastName = "Hansen", region = Region.NORD), result.info)
        assertEquals("Bestillingsinfo er gemt.", orderInfoBackMessage(result, info))

        // Uændret: ingen besked.
        val same = orderInfoOnBack(info, info, today)
        assertEquals(info, same.info)
        assertNull(orderInfoBackMessage(same, info))
    }

    @Test
    fun invalidOrderInfoKeepsTheSavedValue() {
        val info = OrderInfo(postalCode = "8000", birthDate = "24-03-2016")
        val draft = info.copy(city = "Aarhus C", postalCode = "80", birthDate = "31-02-2016", url = "http://example.com")
        val result = orderInfoOnBack(draft, info, today)
        assertEquals(info.copy(city = "Aarhus C"), result.info)
        assertEquals(
            listOf(
                "postnummer (skal være 4 cifre)",
                "fødselsdato (skal være dd-mm-åååå)",
                "webadresse (skal starte med https://)"
            ),
            result.rejected
        )
        assertEquals(
            "Bestillingsinfo er gemt. Ikke gemt: postnummer (skal være 4 cifre), " +
                "fødselsdato (skal være dd-mm-åååå) og webadresse (skal starte med https://).",
            orderInfoBackMessage(result, info)
        )
    }
}
