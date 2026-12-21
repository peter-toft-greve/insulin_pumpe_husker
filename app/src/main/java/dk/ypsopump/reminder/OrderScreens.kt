package dk.ypsopump.reminder

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.util.Log
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONException
import org.json.JSONObject

/**
 * »Bestillingsinfo« i menuen: oplysningerne, der udfyldes i bestillingsformularen.
 * Ændringerne gemmes, når der trykkes »Gem« eller gås tilbage; »Annuller« glemmer dem.
 */
@Composable
fun OrderInfoScreen(
    info: OrderInfo,
    onSave: (OrderInfo) -> Unit,
    onNotice: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var draft by remember(info) { mutableStateOf(info) }
    // Datoen skrives med cifre, og bindestregerne sættes selv. Markøren holdes til sidst.
    var birthField by remember(info) {
        mutableStateOf(TextFieldValue(info.birthDate, TextRange(info.birthDate.length)))
    }

    val urlValid = isValidOrderUrl(draft.url)
    val postalValid = draft.postalCode.isEmpty() || isValidPostalCode(draft.postalCode)
    val birthValid = draft.birthDate.isEmpty() || parseBirthDate(draft.birthDate) != null
    val allValid = urlValid && postalValid && birthValid

    SettingsPage(
        canSave = allValid,
        onSave = {
            onSave(draft.trimmed())
            onBack()
        },
        onCancel = onBack,
        // Tilbage gemmer de gyldige felter ligesom »Gem«, så det skrevne ikke forsvinder.
        onBackSave = {
            val result = orderInfoOnBack(draft, info)
            if (result.info != info) onSave(result.info)
            orderInfoBackMessage(result, info)?.let(onNotice)
            onBack()
        },
        modifier = modifier
    ) {
        Text(
            "Når du trykker »Bestil« på forsiden, åbnes bestillingsformularen i appen, og felterne " +
                "udfyldes med oplysningerne her, også varerne nederst. »Jeg er forælder/værge« sættes " +
                "altid. »Bekræft bestilling« trykker du selv på.",
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            "Du kan også udfylde formularen på siden og trykke »Husk« øverst. Så gemmes " +
                "oplysningerne her. De gemmes kun på telefonen, når du trykker »Gem« eller går " +
                "tilbage. Tomme felter lades tomme i formularen.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Text("Bestillingsside", style = MaterialTheme.typography.titleMedium)
        InfoField(
            label = "Webadresse",
            value = draft.url,
            onValueChange = { draft = draft.copy(url = it.trim()) },
            keyboardType = KeyboardType.Uri,
            capitalization = KeyboardCapitalization.None,
            error = "Skriv en adresse, der starter med https://".takeUnless { urlValid }
        )
        if (draft.url != DEFAULT_ORDER_URL) {
            TextButton(onClick = { draft = draft.copy(url = DEFAULT_ORDER_URL) }) {
                Text("Brug mylife-formularen (standard)")
            }
        }

        Text("Vælg Region", style = MaterialTheme.typography.titleMedium)
        Column(Modifier.selectableGroup()) {
            RegionOption("Ikke valgt", draft.region == null) { draft = draft.copy(region = null) }
            Region.entries.forEach { region ->
                RegionOption(region.label, draft.region == region) { draft = draft.copy(region = region) }
            }
        }

        Text("Kontaktoplysninger", style = MaterialTheme.typography.titleMedium)
        InfoField("Fornavn", draft.firstName, { draft = draft.copy(firstName = it) })
        InfoField("Efternavn", draft.lastName, { draft = draft.copy(lastName = it) })
        InfoField(
            "E-mail",
            draft.email,
            { draft = draft.copy(email = it.trim()) },
            keyboardType = KeyboardType.Email,
            capitalization = KeyboardCapitalization.None
        )
        InfoField(
            "Tlfnr.",
            draft.phone,
            { draft = draft.copy(phone = it) },
            keyboardType = KeyboardType.Phone,
            capitalization = KeyboardCapitalization.None
        )
        OutlinedTextField(
            value = birthField,
            onValueChange = { input ->
                val formatted = formatBirthDateInput(input.text)
                birthField = TextFieldValue(formatted, TextRange(formatted.length))
                draft = draft.copy(birthDate = formatted)
            },
            label = { Text("Fødselsdato for personen, der bruger YpsoPump") },
            placeholder = { Text("dd-mm-åååå") },
            supportingText = {
                Text(if (birthValid) "Fx 24-03-2016. Skriv kun tallene." else "Ikke en gyldig dato. Skriv dd-mm-åååå.")
            },
            isError = !birthValid,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            "»Jeg er forælder/værge« sættes altid i formularen.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Text("Leveringsadresse", style = MaterialTheme.typography.titleMedium)
        InfoField("Adresselinje 1", draft.address1, { draft = draft.copy(address1 = it) })
        InfoField(
            "Adresselinje 2",
            draft.address2,
            { draft = draft.copy(address2 = it) },
            hint = "Kan være tom."
        )
        InfoField(
            "Postnummer",
            draft.postalCode,
            { input -> draft = draft.copy(postalCode = input.filter { it in '0'..'9' }.take(4)) },
            keyboardType = KeyboardType.Number,
            capitalization = KeyboardCapitalization.None,
            error = "Postnummeret skal have 4 cifre.".takeUnless { postalValid }
        )
        InfoField("By", draft.city, { draft = draft.copy(city = it) })
        InfoField(
            "Hospital og ambulatorium",
            draft.hospital,
            { draft = draft.copy(hospital = it) },
            capitalization = KeyboardCapitalization.Sentences
        )

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text("Varer", style = MaterialTheme.typography.titleMedium)
        Text(
            "Appen sætter flueben ved varerne og vælger antal pakker i formularen. Andre varer i " +
                "formularen røres ikke. Vil du altid bestille andre varer, så vælg dem på " +
                "bestillingssiden, og tryk »Husk«. Kan formularen ikke give så mange pakker, vælges " +
                "det højeste antal, den tillader.",
            style = MaterialTheme.typography.bodySmall
        )
        if (draft.items.isEmpty()) {
            Text(
                "Ingen varer. Du vælger selv varerne på bestillingssiden.",
                style = MaterialTheme.typography.bodyMedium
            )
        }
        draft.items.forEachIndexed { index, item ->
            OrderItemCard(
                item = item,
                onQuantity = { quantity ->
                    draft = draft.copy(
                        items = draft.items.mapIndexed { i, old -> if (i == index) old.copy(quantity = quantity) else old }
                    )
                },
                onRemove = { draft = draft.copy(items = draft.items.filterIndexed { i, _ -> i != index }) }
            )
        }
        if (draft.items != DEFAULT_ORDER_ITEMS) {
            TextButton(onClick = { draft = draft.copy(items = DEFAULT_ORDER_ITEMS) }) {
                Text("Brug standardvarerne")
            }
        }
    }
}

/** En vare i Bestillingsinfo med antal pakker (−/+) og »Fjern«. */
@Composable
private fun OrderItemCard(item: OrderItem, onQuantity: (Int) -> Unit, onRemove: () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 4.dp)) {
            Text(item.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Antal pakker", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                StepButton(
                    "−",
                    "Én pakke færre af ${item.label}",
                    enabled = item.quantity > 1
                ) { onQuantity(stepOrderQuantity(item.quantity, -1)) }
                Text(
                    item.quantity.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(36.dp)
                )
                StepButton(
                    "+",
                    "Én pakke mere af ${item.label}",
                    enabled = item.quantity < MAX_ORDER_QUANTITY
                ) { onQuantity(stepOrderQuantity(item.quantity, 1)) }
                TextButton(onClick = onRemove) { Text("Fjern") }
            }
        }
    }
}

@Composable
private fun InfoField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Words,
    error: String? = null,
    hint: String? = null
) {
    val support = error ?: hint
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        supportingText = if (support != null) {
            { Text(support) }
        } else {
            null
        },
        isError = error != null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = capitalization, keyboardType = keyboardType),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun RegionOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * Forbindelsen mellem topbjælkens knapper (»Udfyld«, »Husk«, tilbage) og WebView'et med
 * bestillingsformularen.
 */
class OrderPageController {
    internal var webView: WebView? = null

    /** Udfylder formularen igen, fx hvis siden har tømt felterne. */
    fun fill(info: OrderInfo) {
        webView?.evaluateJavascript(orderFillScript(info), null)
    }

    /** Læser formularens felter. [onResult] får null, når formularen ikke er på siden. */
    fun read(onResult: (Map<String, String>?) -> Unit) {
        val view = webView ?: return onResult(null)
        view.evaluateJavascript(orderReadScript()) { json -> onResult(parseFormValues(json)) }
    }

    /** Går en side tilbage i WebView'et. False, når der ikke er nogen side at gå tilbage til. */
    fun goBack(): Boolean {
        val view = webView ?: return false
        if (!view.canGoBack()) return false
        view.goBack()
        return true
    }

    private fun parseFormValues(json: String?): Map<String, String>? {
        if (json == null || json == "null") return null
        return try {
            val obj = JSONObject(json)
            obj.keys().asSequence().associateWith { obj.optString(it) }
        } catch (e: JSONException) {
            Log.w("OrderPage", "Kunne ikke læse formularen", e)
            null
        }
    }
}

/**
 * Bestillingsformularen i et WebView. Når formularen på [OrderInfo.url] er indlæst, udfyldes
 * den med [info]. Formularen sendes aldrig af appen.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun OrderWebPage(
    info: OrderInfo,
    controller: OrderPageController,
    onOpenOrderInfo: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentInfo by rememberUpdatedState(info)
    var progress by remember { mutableIntStateOf(0) }

    Column(modifier.fillMaxSize().imePadding()) {
        if (info.isEmpty) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Udfyld formularen, og tryk »Husk«, eller skriv dine oplysninger i Bestillingsinfo.",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = onOpenOrderInfo) { Text("Bestillingsinfo") }
            }
        }
        if (progress in 1..99) {
            LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
        }
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            val scheme = request.url.scheme
                            if (scheme == "https" || scheme == "http") return false
                            // mailto:, tel: osv. åbnes i telefonens egne apps.
                            try {
                                view.context.startActivity(Intent(Intent.ACTION_VIEW, request.url))
                            } catch (e: ActivityNotFoundException) {
                                Log.w("OrderPage", "Ingen app til ${request.url.scheme}", e)
                            }
                            return true
                        }

                        override fun onPageFinished(view: WebView, url: String?) {
                            // Kun på selve bestillingsformularen, aldrig på andre sider.
                            if (isOrderPage(url, currentInfo.url)) {
                                view.evaluateJavascript(orderFillScript(currentInfo), null)
                            }
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView, newProgress: Int) {
                            progress = newProgress
                        }
                    }
                    controller.webView = this
                    loadUrl(currentInfo.url)
                }
            },
            onRelease = { view ->
                if (controller.webView === view) controller.webView = null
                view.destroy()
            },
            modifier = Modifier.fillMaxWidth().weight(1f)
        )
    }
}
