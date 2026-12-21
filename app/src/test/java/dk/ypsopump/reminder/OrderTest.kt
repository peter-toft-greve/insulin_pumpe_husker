package dk.ypsopump.reminder

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrderTest {
    private val copenhagen = ZoneId.of("Europe/Copenhagen")
    private val now: Instant = ZonedDateTime.of(2026, 12, 21, 18, 30, 0, 0, copenhagen).toInstant()
    private val today = LocalDate.of(2026, 12, 21)

    private val anna = OrderInfo(
        region = Region.MIDT,
        firstName = "Anna",
        lastName = "Hansen",
        email = "anna@example.com",
        phone = "12345678",
        birthDate = "24-03-2016",
        address1 = "Testvej 1",
        postalCode = "8000",
        city = "Aarhus C",
        hospital = "Steno Diabetes Center Aarhus"
    )

    @Test
    fun orderingIsTheSixthPartEveryNinetyDays() {
        assertEquals(6, PartType.entries.size)
        assertEquals(PartType.ORDER, PartType.entries.last())
        assertEquals("Bestil nye dele", PartType.ORDER.displayName)
        assertEquals(90, PartType.ORDER.defaultIntervalDays)
        assertEquals("Bestil", PartType.ORDER.actionLabel)
        assertEquals("Skift", PartType.SENSOR.actionLabel)
    }

    @Test
    fun orderingHasItsOwnWords() {
        val ordered = PartState(PartType.ORDER, 30, now)
        assertEquals("ypso: nye dele bestilt 21-12-2026 18:30", calendarTitle(ordered, copenhagen))
        assertEquals("ypso: ampul skiftet 21-12-2026 18:30", calendarTitle(PartState(PartType.AMPOULE, 7, now), copenhagen))
        assertEquals(
            "Næste bestilling af nye dele: ons. 20. jan. 2027 kl. 18:30 (interval 30 dage).\nOprettet af YpsoPump Reminder.",
            calendarDescription(ordered, copenhagen)
        )
        assertEquals("Næste bestilling onsdag den 20. jan", detailText(ordered, now, copenhagen))
        val late = PartState(PartType.ORDER, 30, now.minusSeconds(31L * 24 * 3600))
        assertEquals("Skulle bestilles søndag den 20. dec", detailText(late, now, copenhagen))
        assertEquals("Tryk »Bestil«, når du bestiller", detailText(PartState(PartType.ORDER, 30, null), now))
        assertEquals("Tryk »Skift«, når du skifter", detailText(PartState(PartType.SENSOR, 15, null), now))
        assertEquals("om 30 dage", countdownText(ordered, now, copenhagen))
    }

    @Test
    fun reminderTitleNamesChangesAndOrdering() {
        fun parts(vararg types: PartType) = types.map { PartState(it, it.defaultIntervalDays, now) }
        assertEquals("Husk at skifte ampul", reminderTitle(parts(PartType.AMPOULE)))
        assertEquals("Husk at bestille nye dele", reminderTitle(parts(PartType.ORDER)))
        assertEquals("Husk at skifte 2 dele", reminderTitle(parts(PartType.AMPOULE, PartType.SENSOR)))
        assertEquals("Husk at skifte ampul og bestille nye dele", reminderTitle(parts(PartType.ORDER, PartType.AMPOULE)))
        assertEquals(
            "Husk at skifte 2 dele og bestille nye dele",
            reminderTitle(parts(PartType.AMPOULE, PartType.ORDER, PartType.SENSOR))
        )
    }

    @Test
    fun missingOrderDateIsNamedInASentence() {
        assertEquals("ampul og bestilling af nye dele", missingDateNames(listOf(PartType.AMPOULE, PartType.ORDER)))
        assertEquals("alle dele", missingDateNames(PartType.entries))
    }

    @Test
    fun postalCodeHasFourDigits() {
        assertTrue(isValidPostalCode("8000"))
        assertTrue(isValidPostalCode("0800"))
        assertFalse(isValidPostalCode("800"))
        assertFalse(isValidPostalCode("80000"))
        assertFalse(isValidPostalCode("80a0"))
        assertFalse(isValidPostalCode(""))
    }

    @Test
    fun birthDateIsDayMonthYear() {
        assertEquals(LocalDate.of(2016, 3, 24), parseBirthDate("24-03-2016", today))
        assertEquals(LocalDate.of(2016, 3, 4), parseBirthDate("4-3-2016", today))
        assertEquals(LocalDate.of(2016, 3, 24), parseBirthDate("24.03.2016", today))
        assertEquals(LocalDate.of(2016, 3, 24), parseBirthDate(" 24/03/2016 ", today))
        assertNull(parseBirthDate("31-02-2016", today))   // findes ikke
        assertNull(parseBirthDate("22-12-2026", today))   // i morgen
        assertNull(parseBirthDate("01-01-1899", today))
        assertNull(parseBirthDate("2016-03-24", today))
        assertNull(parseBirthDate("", today))
        assertEquals("04-03-2016", formatBirthDate(LocalDate.of(2016, 3, 4)))
    }

    @Test
    fun birthDateFieldInsertsDashesWhileTyping() {
        assertEquals("", formatBirthDateInput(""))
        assertEquals("24", formatBirthDateInput("24"))
        assertEquals("24-0", formatBirthDateInput("240"))
        assertEquals("24-03", formatBirthDateInput("2403"))
        assertEquals("24-03-2", formatBirthDateInput("24032"))
        assertEquals("24-03-2016", formatBirthDateInput("24032016"))
        // Bindestreger og ekstra cifre fjernes; sletning fungerer.
        assertEquals("24-03-2016", formatBirthDateInput("24-03-20169"))
        assertEquals("24-03", formatBirthDateInput("24-03-"))
        assertEquals("24-0", formatBirthDateInput("24-0"))
    }

    @Test
    fun orderPageMustBeHttps() {
        assertTrue(isValidOrderUrl(DEFAULT_ORDER_URL))
        assertTrue(isValidOrderUrl(" https://example.com/bestil "))
        assertFalse(isValidOrderUrl("http://example.com/bestil"))
        assertFalse(isValidOrderUrl("example.com"))
        assertFalse(isValidOrderUrl("https://"))
        assertFalse(isValidOrderUrl("javascript:alert(1)"))
        assertFalse(isValidOrderUrl(""))
    }

    @Test
    fun formIsOnlyFilledOnTheOrderPage() {
        assertTrue(isOrderPage(DEFAULT_ORDER_URL, DEFAULT_ORDER_URL))
        assertTrue(isOrderPage("$DEFAULT_ORDER_URL/?utm_source=x#form", DEFAULT_ORDER_URL))
        assertTrue(isOrderPage(DEFAULT_ORDER_URL.replace("www.mylife", "WWW.MYLIFE"), DEFAULT_ORDER_URL))
        assertFalse(isOrderPage("https://www.mylife-diabetescare.com/da-DK", DEFAULT_ORDER_URL))
        assertFalse(isOrderPage("https://example.com/da-DK/vores-produkter", DEFAULT_ORDER_URL))
        assertFalse(isOrderPage(DEFAULT_ORDER_URL.replace("https:", "http:"), DEFAULT_ORDER_URL))
        assertFalse(isOrderPage(null, DEFAULT_ORDER_URL))
        assertFalse(isOrderPage("about:blank", DEFAULT_ORDER_URL))
    }

    @Test
    fun formValuesUseTheFormsFieldNames() {
        val values = anna.formValues()
        assertEquals("Region_Midt", values["region"])
        assertEquals("Anna", values["vorname"])
        assertEquals("Hansen", values["nachname"])
        assertEquals("anna@example.com", values["email"])
        assertEquals("12345678", values["telefon"])
        assertEquals("24-03-2016", values["birthday"])
        assertEquals("Testvej 1", values["adresszeile-1"])
        assertEquals("", values["adresszeile-2"])
        assertEquals("8000", values["plz"])
        assertEquals("Aarhus C", values["bundesland"])
        assertEquals("Steno Diabetes Center Aarhus", values["Hospital_ambulatorium_of_treatment"])
        assertEquals(OrderForm.FIELDS.toSet(), values.keys)
        assertTrue(OrderInfo().isEmpty)
        assertFalse(anna.isEmpty)
        assertEquals("Formularen udfyldes for Anna Hansen. 3 varer valgt.", orderInfoSummary(anna))
        assertEquals("Ingen personoplysninger endnu. 3 varer valgt.", orderInfoSummary(OrderInfo()))
        assertEquals(
            "Formularen udfyldes med dine oplysninger. Ingen varer valgt.",
            orderInfoSummary(OrderInfo(email = "anna@example.com", items = emptyList()))
        )
    }

    @Test
    fun scriptQuotesValuesSafely() {
        assertEquals("\"Anna\"", jsString("Anna"))
        assertEquals("\"Ø \\\"A\\\" \\\\ \\n\\u003c/script\\u003e\"", jsString("Ø \"A\" \\ \n</script>"))
        assertEquals("\"a\\u2028b\"", jsString("a b"))

        val script = orderFillScript(anna.copy(firstName = "An\"na"))
        assertTrue(script.contains("\"vorname\": \"An\\\"na\""))
        assertTrue(script.contains("\"region\": \"Region_Midt\""))
        // Tomme felter udfyldes ikke, og formularen sendes aldrig.
        assertFalse(script.contains("adresszeile-2"))
        assertFalse(script.contains("submit"))
        assertTrue(script.contains("\"caregiver\""))
        assertTrue(orderReadScript().contains("\"Hospital_ambulatorium_of_treatment\""))
    }

    @Test
    fun rememberTakesTheFormsValues() {
        val saved = OrderInfo(url = "https://example.com/bestil", firstName = "Gammel", address2 = "2. tv.", postalCode = "1000")
        val form = mapOf(
            "region" to "Region_Syd",
            "vorname" to " Anna ",
            "nachname" to "Hansen",
            "email" to "anna@example.com",
            "telefon" to "12345678",
            "birthday" to "24.03.2016",
            "adresszeile-1" to "Testvej 1",
            "adresszeile-2" to "",
            "plz" to "5000",
            "bundesland" to "Odense C",
            "Hospital_ambulatorium_of_treatment" to "OUH"
        )
        val captured = orderInfoFromForm(form, saved, today)
        assertEquals(emptyList<String>(), captured.rejected)
        assertEquals(
            OrderInfo(
                url = "https://example.com/bestil",
                region = Region.SYD,
                firstName = "Anna",
                lastName = "Hansen",
                email = "anna@example.com",
                phone = "12345678",
                birthDate = "24-03-2016",
                address1 = "Testvej 1",
                address2 = "",
                postalCode = "5000",
                city = "Odense C",
                hospital = "OUH"
            ),
            captured.info
        )
    }

    @Test
    fun rememberKeepsSavedValuesForInvalidOrMissingFields() {
        val saved = anna
        val captured = orderInfoFromForm(
            mapOf("vorname" to "Bo", "plz" to "800", "birthday" to "31-02-2016", "region" to ""),
            saved,
            today
        )
        assertEquals(listOf("postnummer (skal være 4 cifre)", "fødselsdato (skal være dd-mm-åååå)"), captured.rejected)
        assertEquals("Bo", captured.info.firstName)
        assertEquals("8000", captured.info.postalCode)
        assertEquals("24-03-2016", captured.info.birthDate)
        assertNull(captured.info.region)
        // Felter, siden ikke har, beholder den gemte værdi.
        assertEquals("Hansen", captured.info.lastName)
        assertEquals("Aarhus C", captured.info.city)
    }

    @Test
    fun orderStartsWithTheUsualThreeItems() {
        assertEquals(DEFAULT_ORDER_ITEMS, OrderInfo().items)
        assertEquals(
            listOf("orbit_soft_6_45" to 3, "bedarf_reservoirs" to 2, "batterier_reservoirs" to 2),
            DEFAULT_ORDER_ITEMS.map { it.field to it.quantity }
        )
        assertEquals("MYOYP1861 myOrbit Soft 6mm/45cm (10-pack)", DEFAULT_ORDER_ITEMS[0].label)
        // Personoplysningerne mangler stadig, selv om der er varer.
        assertTrue(OrderInfo().isEmpty)
    }

    @Test
    fun quantityStaysBetweenOneAndNine() {
        assertEquals(4, stepOrderQuantity(3, 1))
        assertEquals(1, stepOrderQuantity(1, -1))
        assertEquals(MAX_ORDER_QUANTITY, stepOrderQuantity(MAX_ORDER_QUANTITY, 1))
        assertEquals("Ingen varer valgt.", orderItemsSummary(emptyList()))
        assertEquals("1 vare valgt.", orderItemsSummary(DEFAULT_ORDER_ITEMS.take(1)))
        assertEquals("3 varer valgt.", orderItemsSummary(DEFAULT_ORDER_ITEMS))
    }

    @Test
    fun itemsAreStoredAsOneLineEach() {
        val text = encodeOrderItems(DEFAULT_ORDER_ITEMS)
        assertEquals(
            "3\torbit_soft_6_45\tMYOYP1861 myOrbit Soft 6mm/45cm (10-pack)\n" +
                "2\tbedarf_reservoirs\tArt. 700001181 myPump+ Reservoir (pakker á 10 stk.)\n" +
                "2\tbatterier_reservoirs\tArt. 1140030 / Batteri LR03 AAA / 4 stk. pr. pakke",
            text
        )
        assertEquals(DEFAULT_ORDER_ITEMS, decodeOrderItems(text))
        assertEquals(emptyList<OrderItem>(), decodeOrderItems(""))
        // Feltnavne med mellemrum, som formularens tilbehør har, overlever.
        val inserter = OrderItem("Art. 700000549 / myOrbit Inserter / 1 stk. pr. pakke / 331,25 dkk", "Inserter", 1)
        assertEquals(listOf(inserter), decodeOrderItems(encodeOrderItems(listOf(inserter))))
        // Tabulator og linjeskift i teksten bliver til mellemrum.
        assertEquals(
            listOf(OrderItem("a", "Linje 1 Linje 2", 2)),
            decodeOrderItems(encodeOrderItems(listOf(OrderItem("a", "Linje 1\tLinje 2", 2))))
        )
    }

    @Test
    fun brokenItemLinesAreSkippedOrRepaired() {
        val items = decodeOrderItems("x\tuden_antal\n0\tnul\tNul\n12\tmange\n5\n3\t \tIngen felt\n2\tnul\tIgen\r\n")
        assertEquals(
            listOf(OrderItem("uden_antal", "uden_antal", 1), OrderItem("nul", "Nul", 1), OrderItem("mange", "mange", MAX_ORDER_QUANTITY)),
            items
        )
    }

    @Test
    fun fillScriptTicksTheItems() {
        val script = orderFillScript(anna)
        assertTrue(script.contains("{ field: \"orbit_soft_6_45\", quantity: 3 }"))
        assertTrue(script.contains("{ field: \"batterier_reservoirs\", quantity: 2 }"))
        assertFalse(script.contains("submit"))
        assertFalse(orderFillScript(anna.copy(items = emptyList())).contains("orbit_soft"))
        val read = orderReadScript()
        assertTrue(read.contains("\"#varer\""))
        assertTrue(read.contains("\"caregiver\", \"new_address\""))
    }

    @Test
    fun rememberTakesTheTickedItems() {
        val form = mapOf(
            "vorname" to "Anna",
            OrderForm.ITEMS to "1\torbit_soft_9_60\tMYOYP2491 myOrbit Soft 9mm/60cm (10-pack)\n2\tbatterier_reservoirs\tBatteri"
        )
        val captured = orderInfoFromForm(form, anna, today)
        assertEquals(
            listOf(
                OrderItem("orbit_soft_9_60", "MYOYP2491 myOrbit Soft 9mm/60cm (10-pack)", 1),
                OrderItem("batterier_reservoirs", "Batteri", 2)
            ),
            captured.info.items
        )
        // Uden flueben på siden beholdes de gemte varer.
        assertEquals(anna.items, orderInfoFromForm(mapOf(OrderForm.ITEMS to ""), anna, today).info.items)
        assertEquals(anna.items, orderInfoFromForm(mapOf("vorname" to "Anna"), anna, today).info.items)
    }

    @Test
    fun backSavesTheChangedItems() {
        val draft = anna.copy(items = listOf(DEFAULT_ORDER_ITEMS[0].copy(quantity = 2)))
        val result = orderInfoOnBack(draft, anna, today)
        assertEquals(draft.items, result.info.items)
        assertEquals("Bestillingsinfo er gemt.", orderInfoBackMessage(result, anna))
        val removedAll = orderInfoOnBack(anna.copy(items = emptyList()), anna, today)
        assertEquals(emptyList<OrderItem>(), removedAll.info.items)
    }
}
