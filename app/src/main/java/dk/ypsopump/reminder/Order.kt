package dk.ypsopump.reminder

import java.net.URI
import java.net.URISyntaxException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle

/** Bestillingsformularen hos mylife Diabetescare, som »Bestil« åbner, medmindre der er valgt en anden. */
const val DEFAULT_ORDER_URL =
    "https://www.mylife-diabetescare.com/da-DK/vores-produkter/infusionssystemer/" +
        "ypsopump-insulinpumpe/ypsopump-bestillingsblanket-opfolgningskrav"

/** Valgene i formularens felt »Vælg Region«: værdien, formularen bruger, og navnet, den viser. */
enum class Region(val formValue: String, val label: String) {
    HOVEDSTADEN("Region_Hovedstaden", "Region Hovedstaden"),
    SJAELLAND("Region_Sjaelland", "Region Sjælland"),
    SYD("Region_Syd", "Region Syd"),
    MIDT("Region_Midt", "Region Midt"),
    NORD("Region_Nord", "Region Nord");

    companion object {
        fun fromFormValue(value: String?): Region? = entries.firstOrNull { it.formValue == value }
    }
}

/**
 * Feltnavnene i bestillingsformularen (formularen bruger tyske navne). Fundet i formularen
 * på [DEFAULT_ORDER_URL] i december 2026; ændrer siden dem, udfyldes de felter ikke længere.
 */
object OrderForm {
    const val REGION = "region"
    const val FIRST_NAME = "vorname"
    const val LAST_NAME = "nachname"
    const val EMAIL = "email"
    const val PHONE = "telefon"
    const val BIRTH_DATE = "birthday"
    const val CAREGIVER = "caregiver"
    const val ADDRESS_1 = "adresszeile-1"
    const val ADDRESS_2 = "adresszeile-2"
    const val POSTAL_CODE = "plz"
    const val CITY = "bundesland"
    const val HOSPITAL = "Hospital_ambulatorium_of_treatment"

    /** Felterne, appen udfylder og kan huske. »Jeg er forælder/værge« sættes altid og huskes ikke. */
    val FIELDS = listOf(
        REGION, FIRST_NAME, LAST_NAME, EMAIL, PHONE, BIRTH_DATE,
        ADDRESS_1, ADDRESS_2, POSTAL_CODE, CITY, HOSPITAL
    )
}

/**
 * Oplysningerne, der udfyldes i bestillingsformularen, når der trykkes »Bestil«. Alt er
 * valgfrit: tomme felter lades urørt i formularen. »Jeg er forælder/værge« sættes altid.
 */
data class OrderInfo(
    val url: String = DEFAULT_ORDER_URL,
    val region: Region? = null,
    val firstName: String = "",
    val lastName: String = "",
    val email: String = "",
    val phone: String = "",
    /** Fødselsdato for personen, der bruger YpsoPump, som formularen skriver den: "24-03-2016". */
    val birthDate: String = "",
    val address1: String = "",
    val address2: String = "",
    val postalCode: String = "",
    val city: String = "",
    val hospital: String = ""
) {
    /** Formularens feltnavne med de værdier, der skal stå i dem. */
    fun formValues(): Map<String, String> = linkedMapOf(
        OrderForm.REGION to (region?.formValue ?: ""),
        OrderForm.FIRST_NAME to firstName,
        OrderForm.LAST_NAME to lastName,
        OrderForm.EMAIL to email,
        OrderForm.PHONE to phone,
        OrderForm.BIRTH_DATE to birthDate,
        OrderForm.ADDRESS_1 to address1,
        OrderForm.ADDRESS_2 to address2,
        OrderForm.POSTAL_CODE to postalCode,
        OrderForm.CITY to city,
        OrderForm.HOSPITAL to hospital
    ).mapValues { it.value.trim() }

    /** Er der noget at udfylde i formularen? */
    val isEmpty: Boolean get() = formValues().values.all { it.isEmpty() }

    /** Alle felter uden mellemrum før og efter. */
    fun trimmed(): OrderInfo = copy(
        url = url.trim(),
        firstName = firstName.trim(),
        lastName = lastName.trim(),
        email = email.trim(),
        phone = phone.trim(),
        birthDate = birthDate.trim(),
        address1 = address1.trim(),
        address2 = address2.trim(),
        postalCode = postalCode.trim(),
        city = city.trim(),
        hospital = hospital.trim()
    )
}

/** Under »Bestillingsinfo« i Indstillinger: hvad der udfyldes, fx "Udfyldes for Anna Hansen". */
fun orderInfoSummary(info: OrderInfo): String {
    if (info.isEmpty) return "Ingen oplysninger endnu. Formularen åbnes tom."
    val name = listOf(info.firstName, info.lastName).filter { it.isNotBlank() }.joinToString(" ")
    return if (name.isEmpty()) "Formularen udfyldes med dine oplysninger." else "Formularen udfyldes for $name."
}

/** Danske postnumre har 4 cifre. */
fun isValidPostalCode(text: String): Boolean = text.length == 4 && text.all { it in '0'..'9' }

private val birthDateParser = DateTimeFormatter.ofPattern("d-M-uuuu").withResolverStyle(ResolverStyle.STRICT)
private val birthDateFormat = DateTimeFormatter.ofPattern("dd-MM-uuuu")

/**
 * Fødselsdatoen i [text] som "dd-mm-åååå" (også med . eller / mellem tallene). Null, hvis det
 * ikke er en rigtig dato, hvis den ligger efter [today], eller hvis året er før 1900.
 */
fun parseBirthDate(text: String, today: LocalDate = LocalDate.now()): LocalDate? {
    val normalized = text.trim().replace('.', '-').replace('/', '-')
    val date = try {
        LocalDate.parse(normalized, birthDateParser)
    } catch (e: DateTimeParseException) {
        return null
    }
    return date.takeIf { it.year >= 1900 && !it.isAfter(today) }
}

/** "24-03-2016", som formularen vil have datoen. */
fun formatBirthDate(date: LocalDate): String = birthDateFormat.format(date)

/**
 * Feltet »Fødselsdato« i Bestillingsinfo, mens man skriver: kun cifre, og bindestregerne sættes
 * selv, fx "2403201" → "24-03-201". Så skal tastaturet kun have tal.
 */
fun formatBirthDateInput(raw: String): String {
    val digits = raw.filter { it in '0'..'9' }.take(8)
    return when {
        digits.length <= 2 -> digits
        digits.length <= 4 -> digits.substring(0, 2) + "-" + digits.substring(2)
        else -> digits.substring(0, 2) + "-" + digits.substring(2, 4) + "-" + digits.substring(4)
    }
}

private fun parseUri(text: String?): URI? =
    try {
        text?.trim()?.let(::URI)
    } catch (e: URISyntaxException) {
        null
    }

/** Bestillingsformularen skal ligge på en https-adresse. */
fun isValidOrderUrl(url: String): Boolean {
    val uri = parseUri(url) ?: return false
    return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
}

/**
 * Er [pageUrl] bestillingsformularen på [orderUrl]? Kun dér udfylder appen felterne, så
 * oplysningerne aldrig skrives ind på andre sider, man går videre til. Parametre efter ? og #
 * og en / til sidst betyder ikke noget.
 */
fun isOrderPage(pageUrl: String?, orderUrl: String): Boolean {
    val page = parseUri(pageUrl) ?: return false
    val order = parseUri(orderUrl) ?: return false
    return page.scheme.equals("https", ignoreCase = true) &&
        !page.host.isNullOrBlank() &&
        page.host.equals(order.host, ignoreCase = true) &&
        page.path.orEmpty().trimEnd('/') == order.path.orEmpty().trimEnd('/')
}

/** [text] som en JavaScript-streng i anførselstegn, så den kan stå sikkert i et script. */
fun jsString(text: String): String = buildString {
    append('"')
    for (c in text) {
        when {
            c == '"' -> append("\\\"")
            c == '\\' -> append("\\\\")
            c == '\n' -> append("\\n")
            c == '\r' -> append("\\r")
            c == '\t' -> append("\\t")
            c < ' ' || c == ' ' || c == ' ' || c == '<' || c == '>' ->
                append("\\u").append(c.code.toString(16).padStart(4, '0'))
            else -> append(c)
        }
    }
    append('"')
}

/** Finder formularen på siden via feltet »Fornavn«. Sat ind i scriptene nedenfor. */
private val FIND_FORM_JS =
    "var first = document.querySelector('input[name=\"${OrderForm.FIRST_NAME}\"]');\n" +
        "var form = first && first.form;"

/**
 * JavaScript, der udfylder bestillingsformularen med [info] og sætter flueben i »Jeg er
 * forælder/værge«. Det sender aldrig formularen; dele og »Bekræft bestilling« vælger man selv.
 *
 * Siden er bygget med Svelte, så værdierne sættes som ved indtastning (med input- og
 * change-hændelser), ellers opdager siden dem ikke. Formularen tegnes først, når siden er
 * indlæst, så scriptet venter på den i op til 20 sekunder.
 */
fun orderFillScript(info: OrderInfo): String {
    val values = info.formValues()
        .filterValues { it.isNotEmpty() }
        .entries.joinToString(",\n") { (name, value) -> "  ${jsString(name)}: ${jsString(value)}" }
    return """
(function (values) {
  var tries = 0;
  function setValue(el, value) {
    var proto = el instanceof HTMLSelectElement ? HTMLSelectElement.prototype : HTMLInputElement.prototype;
    Object.getOwnPropertyDescriptor(proto, 'value').set.call(el, value);
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
  }
  function fill() {
    $FIND_FORM_JS
    if (!form || document.readyState !== 'complete') {
      if (++tries < 40) setTimeout(fill, 500);
      return;
    }
    Object.keys(values).forEach(function (name) {
      var el = form.elements[name];
      if (el && 'value' in el && el.value !== values[name]) setValue(el, values[name]);
    });
    var box = form.elements[${jsString(OrderForm.CAREGIVER)}];
    if (box && !box.checked) {
      var button = box.parentElement && box.parentElement.querySelector('button[role="checkbox"]');
      (button || box).click();
    }
  }
  setTimeout(fill, 800);
})({
$values
});
""".trimStart()
}

/**
 * JavaScript, der læser formularens felter, så »Husk« kan gemme dem i Bestillingsinfo.
 * Giver et objekt med feltnavn → værdi, eller null, når formularen ikke er på siden.
 */
fun orderReadScript(): String {
    val names = OrderForm.FIELDS.joinToString(", ") { jsString(it) }
    return """
(function () {
  $FIND_FORM_JS
  if (!form) return null;
  var out = {};
  [$names].forEach(function (name) {
    var el = form.elements[name];
    if (el && typeof el.value === 'string') out[name] = el.value;
  });
  return out;
})();
""".trimStart()
}

/** Resultatet af »Husk«: de nye oplysninger og de felter, der ikke kunne gemmes. */
data class CapturedOrderInfo(val info: OrderInfo, val rejected: List<String>)

/**
 * Oplysningerne fra formularen ([values]: feltnavn → værdi) lagt oven i [current]. Felter, som
 * siden ikke har, beholder deres gemte værdi; et tomt felt gemmes som tomt. Et postnummer, der
 * ikke er 4 cifre, eller en ugyldig fødselsdato gemmes ikke, og navnet kommer med i
 * [CapturedOrderInfo.rejected].
 */
fun orderInfoFromForm(
    values: Map<String, String>,
    current: OrderInfo,
    today: LocalDate = LocalDate.now()
): CapturedOrderInfo {
    val rejected = mutableListOf<String>()
    fun field(name: String, saved: String): String = values[name]?.trim() ?: saved

    val postalCode = values[OrderForm.POSTAL_CODE]?.trim()?.let {
        if (it.isEmpty() || isValidPostalCode(it)) {
            it
        } else {
            rejected += "postnummer (skal være 4 cifre)"
            current.postalCode
        }
    } ?: current.postalCode
    val birthDate = values[OrderForm.BIRTH_DATE]?.trim()?.let {
        if (it.isEmpty()) {
            it
        } else {
            parseBirthDate(it, today)?.let(::formatBirthDate) ?: run {
                rejected += "fødselsdato (skal være dd-mm-åååå)"
                current.birthDate
            }
        }
    } ?: current.birthDate
    val region = if (OrderForm.REGION in values) Region.fromFormValue(values[OrderForm.REGION]?.trim()) else current.region

    val info = current.copy(
        region = region,
        firstName = field(OrderForm.FIRST_NAME, current.firstName),
        lastName = field(OrderForm.LAST_NAME, current.lastName),
        email = field(OrderForm.EMAIL, current.email),
        phone = field(OrderForm.PHONE, current.phone),
        birthDate = birthDate,
        address1 = field(OrderForm.ADDRESS_1, current.address1),
        address2 = field(OrderForm.ADDRESS_2, current.address2),
        postalCode = postalCode,
        city = field(OrderForm.CITY, current.city),
        hospital = field(OrderForm.HOSPITAL, current.hospital)
    )
    return CapturedOrderInfo(info, rejected)
}

/**
 * Bestillingsinfo, når man går tilbage uden at trykke »Gem«: de gyldige felter fra [draft] gemmes
 * oven i [saved]. En ugyldig webadresse, et postnummer uden 4 cifre eller en ugyldig fødselsdato
 * beholder den gemte værdi og kommer med i [CapturedOrderInfo.rejected].
 */
fun orderInfoOnBack(draft: OrderInfo, saved: OrderInfo, today: LocalDate = LocalDate.now()): CapturedOrderInfo {
    val fromFields = orderInfoFromForm(draft.formValues(), saved, today)
    val urlValid = isValidOrderUrl(draft.url)
    val url = if (urlValid) draft.url.trim() else saved.url
    val rejected = fromFields.rejected + if (urlValid) emptyList() else listOf("webadresse (skal starte med https://)")
    return CapturedOrderInfo(fromFields.info.copy(url = url), rejected)
}

/** Beskeden efter [orderInfoOnBack]. Null, når intet er ændret. */
fun orderInfoBackMessage(result: CapturedOrderInfo, saved: OrderInfo): String? = when {
    result.rejected.isEmpty() -> if (result.info == saved) null else "Bestillingsinfo er gemt."
    result.info == saved -> "Ikke gemt: ${danishList(result.rejected)}."
    else -> "Bestillingsinfo er gemt. Ikke gemt: ${danishList(result.rejected)}."
}
