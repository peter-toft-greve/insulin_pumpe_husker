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

    /** »Dette er en ny adresse«: et flueben, som ikke er en vare. */
    const val NEW_ADDRESS = "new_address"

    /**
     * Nøglen, [orderReadScript] giver de afkrydsede varer under, skrevet som [encodeOrderItems].
     * Intet felt i formularen hedder sådan.
     */
    const val ITEMS = "#varer"

    /** Felterne, appen udfylder og kan huske. »Jeg er forælder/værge« sættes altid og huskes ikke. */
    val FIELDS = listOf(
        REGION, FIRST_NAME, LAST_NAME, EMAIL, PHONE, BIRTH_DATE,
        ADDRESS_1, ADDRESS_2, POSTAL_CODE, CITY, HOSPITAL
    )
}

/**
 * En vare i bestillingsformularen: navnet på varens flueben i formularen (fx "orbit_soft_6_45"),
 * teksten ved fluebenet og antal pakker. Når fluebenet er sat, viser formularen en liste
 * »Antal pakker« lige under det.
 */
data class OrderItem(val field: String, val label: String, val quantity: Int)

/** Højeste antal pakker, der kan vælges i Bestillingsinfo. Formularen tillader ofte kun 2 eller 3. */
const val MAX_ORDER_QUANTITY = 9

/** Varerne, Bestillingsinfo starter med. Feltnavnene er fundet i formularen i december 2026. */
val DEFAULT_ORDER_ITEMS = listOf(
    OrderItem("orbit_soft_6_45", "MYOYP1861 myOrbit Soft 6mm/45cm (10-pack)", 3),
    OrderItem("bedarf_reservoirs", "Art. 700001181 myPump+ Reservoir (pakker á 10 stk.)", 2),
    OrderItem("batterier_reservoirs", "Art. 1140030 / Batteri LR03 AAA / 4 stk. pr. pakke", 2)
)

/** Antal pakker efter et tryk på −/+, mellem 1 og [MAX_ORDER_QUANTITY]. */
fun stepOrderQuantity(quantity: Int, delta: Int): Int = (quantity + delta).coerceIn(1, MAX_ORDER_QUANTITY)

/** Tabulator og linjeskift er skilletegn i [encodeOrderItems], så de bliver til mellemrum. */
private fun itemText(text: String): String = text.replace(Regex("[\\t\\r\\n]"), " ")

/**
 * [items] som tekst, til lagring og til »Husk«: én linje pr. vare med antal, feltnavn og tekst
 * adskilt af tabulator, fx "3\torbit_soft_6_45\tMYOYP1861 myOrbit Soft 6mm/45cm (10-pack)".
 */
fun encodeOrderItems(items: List<OrderItem>): String =
    items.joinToString("\n") { "${it.quantity}\t${itemText(it.field)}\t${itemText(it.label).trim()}" }

/**
 * Varerne fra [encodeOrderItems]. Linjer uden feltnavn springes over, et feltnavn tælles kun én
 * gang, og antallet holdes mellem 1 og [MAX_ORDER_QUANTITY] (1, hvis det mangler).
 */
fun decodeOrderItems(text: String): List<OrderItem> =
    text.lines().mapNotNull { line ->
        val parts = line.split('\t', limit = 3)
        val field = parts.getOrNull(1)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val quantity = (parts[0].trim().toIntOrNull() ?: 1).coerceIn(1, MAX_ORDER_QUANTITY)
        val label = parts.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() } ?: field.trim()
        OrderItem(field, label, quantity)
    }.distinctBy { it.field }

/** Fx "3 varer valgt." til oversigten over Bestillingsinfo. */
fun orderItemsSummary(items: List<OrderItem>): String = when (items.size) {
    0 -> "Ingen varer valgt."
    1 -> "1 vare valgt."
    else -> "${items.size} varer valgt."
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
    val hospital: String = "",
    /** Varerne, der sættes flueben ved, med antal pakker. */
    val items: List<OrderItem> = DEFAULT_ORDER_ITEMS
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

    /** Mangler alle personoplysningerne? Varerne tæller ikke med. */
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

/** Under »Bestillingsinfo« i menuen: hvad der udfyldes, fx "Formularen udfyldes for Anna Hansen. 3 varer valgt." */
fun orderInfoSummary(info: OrderInfo): String {
    val items = orderItemsSummary(info.items)
    if (info.isEmpty) return "Ingen personoplysninger endnu. $items"
    val name = listOf(info.firstName, info.lastName).filter { it.isNotBlank() }.joinToString(" ")
    val who = if (name.isEmpty()) "Formularen udfyldes med dine oplysninger." else "Formularen udfyldes for $name."
    return "$who $items"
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

/** Listen »Antal pakker« for en vare: feltet lige efter varens flueben. Sat ind i scriptene nedenfor. */
private const val QUANTITY_SELECT_JS = """function quantitySelect(form, box) {
    var all = Array.prototype.slice.call(form.querySelectorAll('input, select, textarea'));
    var next = all[all.indexOf(box) + 1];
    return next instanceof HTMLSelectElement ? next : null;
  }"""

/**
 * JavaScript, der udfylder bestillingsformularen med [info], sætter flueben i »Jeg er
 * forælder/værge« og ved varerne og vælger antal pakker. Det sender aldrig formularen;
 * »Bekræft bestilling« trykker man selv på.
 *
 * Siden er bygget med Svelte, så værdierne sættes som ved indtastning (med input- og
 * change-hændelser), ellers opdager siden dem ikke. Formularen tegnes først, når siden er
 * indlæst, så scriptet venter på den i op til 20 sekunder. Listen »Antal pakker« kommer først
 * frem, når fluebenet er sat, så den vælges lidt efter. Findes antallet ikke i listen, vælges
 * det højeste. Varer, som ikke står i [OrderInfo.items], røres ikke.
 */
fun orderFillScript(info: OrderInfo): String {
    val values = info.formValues()
        .filterValues { it.isNotEmpty() }
        .entries.joinToString(",\n") { (name, value) -> "  ${jsString(name)}: ${jsString(value)}" }
    val items = info.items.joinToString(",\n") { "  { field: ${jsString(it.field)}, quantity: ${it.quantity} }" }
    return """
(function (values, items) {
  var tries = 0;
  function setValue(el, value) {
    var proto = el instanceof HTMLSelectElement ? HTMLSelectElement.prototype : HTMLInputElement.prototype;
    Object.getOwnPropertyDescriptor(proto, 'value').set.call(el, value);
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
  }
  function tick(box) {
    if (box.checked) return;
    var button = box.parentElement && box.parentElement.querySelector('button[role="checkbox"]');
    (button || box).click();
  }
  function findBox(form, field) {
    var boxes = form.querySelectorAll('input[type="checkbox"]');
    for (var i = 0; i < boxes.length; i++) if (boxes[i].name === field) return boxes[i];
    return null;
  }
  $QUANTITY_SELECT_JS
  function chooseQuantity(select, quantity) {
    var choices = [];
    for (var i = 0; i < select.options.length; i++) {
      if (select.options[i].value) choices.push(select.options[i].value);
    }
    if (!choices.length) return;
    var wanted = String(quantity);
    var value = choices.indexOf(wanted) >= 0 ? wanted : choices[choices.length - 1];
    if (select.value !== value) setValue(select, value);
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
    var caregiver = form.elements[${jsString(OrderForm.CAREGIVER)}];
    if (caregiver) tick(caregiver);
    items.forEach(function (item) {
      var box = findBox(form, item.field);
      if (box) tick(box);
    });
    var rounds = 0;
    function quantities() {
      var waiting = false;
      items.forEach(function (item) {
        var box = findBox(form, item.field);
        if (!box) return;
        var select = quantitySelect(form, box);
        if (select) chooseQuantity(select, item.quantity); else waiting = true;
      });
      if (waiting && ++rounds < 10) setTimeout(quantities, 300);
    }
    setTimeout(quantities, 300);
  }
  setTimeout(fill, 800);
})({
$values
}, [
$items
]);
""".trimStart()
}

/**
 * JavaScript, der læser formularens felter, så »Husk« kan gemme dem i Bestillingsinfo.
 * Giver et objekt med feltnavn → værdi, eller null, når formularen ikke er på siden. De
 * afkrydsede varer kommer under [OrderForm.ITEMS], skrevet som [encodeOrderItems]: varerne er
 * fluebenene efter feltet »Hospital og ambulatorium«.
 */
fun orderReadScript(): String {
    val names = OrderForm.FIELDS.joinToString(", ") { jsString(it) }
    val notItems = listOf(OrderForm.CAREGIVER, OrderForm.NEW_ADDRESS).joinToString(", ") { jsString(it) }
    return """
(function () {
  $FIND_FORM_JS
  if (!form) return null;
  $QUANTITY_SELECT_JS
  function clean(text) { return String(text).replace(/[\t\r\n]+/g, ' '); }
  var out = {};
  [$names].forEach(function (name) {
    var el = form.elements[name];
    if (el && typeof el.value === 'string') out[name] = el.value;
  });
  var all = Array.prototype.slice.call(form.querySelectorAll('input, select, textarea'));
  var start = all.indexOf(form.elements[${jsString(OrderForm.HOSPITAL)}]);
  var items = [];
  all.forEach(function (box, i) {
    if (i <= start || box.type !== 'checkbox' || !box.checked || [$notItems].indexOf(box.name) >= 0) return;
    var select = quantitySelect(form, box);
    var quantity = select ? parseInt(select.value, 10) : NaN;
    var holder = box.parentElement && box.parentElement.parentElement;
    var label = holder && holder.querySelector('label');
    var text = label && label.innerText.trim() ? label.innerText.trim() : box.name;
    items.push((isNaN(quantity) ? 1 : quantity) + '\t' + clean(box.name) + '\t' + clean(text));
  });
  out[${jsString(OrderForm.ITEMS)}] = items.join('\n');
  return out;
})();
""".trimStart()
}

/** Resultatet af »Husk«: de nye oplysninger og de felter, der ikke kunne gemmes. */
data class CapturedOrderInfo(val info: OrderInfo, val rejected: List<String>)

/**
 * Oplysningerne fra formularen ([values]: feltnavn → værdi) lagt oven i [current]. Felter, som
 * siden ikke har, beholder deres gemte værdi; et tomt felt gemmes som tomt. De afkrydsede varer
 * under [OrderForm.ITEMS] erstatter de gemte, hvis der er nogen. Et postnummer, der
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
    // Er der ikke sat flueben ved nogen varer på siden, beholdes de gemte varer.
    val items = values[OrderForm.ITEMS]?.let(::decodeOrderItems)?.takeIf { it.isNotEmpty() } ?: current.items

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
        hospital = field(OrderForm.HOSPITAL, current.hospital),
        items = items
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
    return CapturedOrderInfo(fromFields.info.copy(url = url, items = draft.items), rejected)
}

/** Beskeden efter [orderInfoOnBack]. Null, når intet er ændret. */
fun orderInfoBackMessage(result: CapturedOrderInfo, saved: OrderInfo): String? = when {
    result.rejected.isEmpty() -> if (result.info == saved) null else "Bestillingsinfo er gemt."
    result.info == saved -> "Ikke gemt: ${danishList(result.rejected)}."
    else -> "Bestillingsinfo er gemt. Ikke gemt: ${danishList(result.rejected)}."
}
