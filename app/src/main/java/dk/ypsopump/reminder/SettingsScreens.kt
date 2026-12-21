package dk.ypsopump.reminder

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Indstillingerne: én side pr. emne, åbnet fra menuen (☰) på forsiden. Hver side har »Annuller«
 * og »Gem« fast nederst. Ændringer gemmes med »Gem« eller tilbage (pilen i topbjælken, telefonens
 * tilbage-knap eller -bevægelse); »Annuller« glemmer dem.
 */

/**
 * En side i indstillingerne. »Annuller« og »Gem« står fast nederst, så de altid kan ses, uanset
 * hvor lang siden er. Tilbage kalder [onBackSave], som gemmer de gyldige ændringer ligesom »Gem«.
 */
@Composable
internal fun SettingsPage(
    canSave: Boolean,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onBackSave: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    BackHandler(onBack = onBackSave)
    Column(modifier.fillMaxSize().imePadding()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
        HorizontalDivider()
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Annuller") }
            Button(onClick = onSave, enabled = canSave, modifier = Modifier.weight(1f)) { Text("Gem") }
        }
    }
}

/** »Dele«: interval og skiftedato for de fem dele og bestillingen. */
@Composable
internal fun PartsSettingsPage(
    parts: List<PartState>,
    onSave: (Map<PartType, Int>, Map<PartType, Instant>) -> Unit,
    onNotice: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Kladder: de gemmes med »Gem« eller tilbage.
    val intervalTexts = remember(parts) {
        mutableStateMapOf<PartType, String>().apply {
            parts.forEach { put(it.type, it.intervalDays.toString()) }
        }
    }
    val lastChangedDraft = remember(parts) {
        mutableStateMapOf<PartType, Instant?>().apply {
            parts.forEach { put(it.type, it.lastChanged) }
        }
    }
    var now by remember { mutableStateOf(Instant.now()) }
    // Delene uden gemt skiftedato får feltet »Skiftet for … dage siden« i stedet for −/+, indtil
    // der er gemt. Så forsvinder feltet ikke, mens man skriver.
    val missingDate = partsMissingDate(parts)
    val daysAgoTexts = remember(parts) { mutableStateMapOf<PartType, String>() }
    fun draftLastChanged(type: PartType): Instant? =
        if (type in missingDate) {
            daysAgoTexts[type]?.let(::parseDaysAgo)?.let { changedAt(it, now) }
        } else {
            lastChangedDraft[type]
        }
    // Ændringerne, som »Gem« og tilbage gemmer. Et tomt felt »Skiftet for« er i orden (delen
    // mangler så stadig sin dato), men ikke et for stort tal.
    fun changes(): PartChanges = partChanges(
        parts = parts,
        intervalTexts = intervalTexts,
        lastChangedDrafts = PartType.entries.associateWith { draftLastChanged(it) },
        invalidDates = missingDate.filterTo(mutableSetOf()) { type ->
            !daysAgoTexts[type].isNullOrBlank() && draftLastChanged(type) == null
        }
    )
    val stillMissing = missingDate.filter { draftLastChanged(it) == null }

    SettingsPage(
        canSave = changes().invalid.isEmpty(),
        onSave = {
            val changes = changes()
            onSave(changes.intervals, changes.lastChanged)
            onDone()
        },
        onCancel = onDone,
        onBackSave = {
            val changes = changes()
            if (!changes.isEmpty) onSave(changes.intervals, changes.lastChanged)
            partChangesMessage(changes)?.let(onNotice)
            onDone()
        },
        modifier = modifier
    ) {
        Text(
            "»Mellem skift« er antal dage mellem hvert skift. »Til næste skift« flytter næste " +
                "skift én dag frem eller tilbage pr. tryk, fx hvis appen ikke passer med pumpen.",
            style = MaterialTheme.typography.bodySmall
        )
        if (stillMissing.isNotEmpty()) {
            Text(
                "Skiftedato mangler for ${missingDateNames(stillMissing)}. Skriv i de røde felter, " +
                    "hvor mange dage der er gået siden sidste skift, og tryk »Gem«.",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = AlertRed
            )
        }
        PartType.entries.forEach { type ->
            PartSettings(
                type = type,
                intervalText = intervalTexts[type].orEmpty(),
                onIntervalText = { intervalTexts[type] = it },
                lastChanged = draftLastChanged(type),
                onShift = { days ->
                    now = Instant.now()
                    lastChangedDraft[type] = shiftLastChanged(lastChangedDraft[type], days, now)
                },
                now = now,
                daysAgoText = if (type in missingDate) daysAgoTexts[type].orEmpty() else null,
                onDaysAgoText = { text ->
                    now = Instant.now()
                    daysAgoTexts[type] = text
                }
            )
        }
    }
}

/** »Android-version«: den højeste Android-version, YpsoPump-appen understøtter. */
@Composable
internal fun AndroidVersionPage(
    phone: Int,
    saved: Int?,
    onSave: (Int?) -> Unit,
    onNotice: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    var draft by remember(saved) { mutableStateOf(saved) }
    SettingsPage(
        canSave = true,
        onSave = {
            onSave(draft)
            onDone()
        },
        onCancel = onDone,
        onBackSave = {
            if (draft != saved) {
                onSave(draft)
                onNotice("Android-versionen er gemt.")
            }
            onDone()
        },
        modifier = modifier
    ) {
        AndroidVersionSection(phone = phone, maxSupported = draft, onChange = { draft = it })
    }
}

/** »Påmindelse«: den daglige påmindelse til/fra og klokkeslættet. */
@Composable
internal fun ReminderPage(
    saved: ReminderSettings,
    onSave: (ReminderSettings) -> Unit,
    onNotice: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var draft by remember(saved) { mutableStateOf(saved) }
    var canNotify by remember { mutableStateOf(Reminders.canNotify(context)) }
    var canAlarmExactly by remember { mutableStateOf(Reminders.canAlarmExactly(context)) }
    // Efter et afslag viser Android ikke spørgsmålet igen; så åbnes telefonens indstillinger i stedet.
    var notificationsAsked by rememberSaveable { mutableStateOf(false) }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        canNotify = granted
        notificationsAsked = true
    }
    val askForNotifications = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationsAsked) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            context.openOutsideApp(Reminders.notificationSettingsIntent(context))
        }
    }
    // Tilladelserne kan være ændret i telefonens indstillinger, mens appen var i baggrunden.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        canNotify = Reminders.canNotify(context)
        canAlarmExactly = Reminders.canAlarmExactly(context)
    }

    SettingsPage(
        canSave = true,
        onSave = {
            onSave(draft)
            onDone()
        },
        onCancel = onDone,
        onBackSave = {
            if (draft != saved) {
                onSave(draft)
                onNotice("Påmindelsen er gemt.")
            }
            onDone()
        },
        modifier = modifier
    ) {
        ReminderSection(
            reminder = draft,
            onChange = { changed ->
                draft = changed
                if (changed.enabled && !canNotify) askForNotifications()
            },
            canNotify = canNotify,
            canAlarmExactly = canAlarmExactly,
            onAllowNotifications = askForNotifications,
            onAllowExactAlarms = {
                Reminders.exactAlarmSettingsIntent(context)?.let { context.openOutsideApp(it) }
            }
        )
    }
}

/** »Google Kalender«: kalenderen, skiftene noteres i, og notens varighed. */
@Composable
internal fun CalendarPage(
    savedCalendar: SelectedCalendar?,
    savedMinutes: Int,
    onSave: (SelectedCalendar?, Int) -> Unit,
    onNotice: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selected by remember(savedCalendar) { mutableStateOf(savedCalendar) }
    var minutes by remember(savedMinutes) { mutableIntStateOf(savedMinutes) }
    var hasPermission by remember { mutableStateOf(CalendarWriter.hasPermission(context)) }
    var calendars by remember { mutableStateOf<List<DeviceCalendar>?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var syncMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted -> hasPermission = granted.values.all { it } }

    // Hent kalenderlisten igen, når man vender tilbage til appen (fx efter at have oprettet en
    // kalender eller givet adgang i telefonens indstillinger) ...
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasPermission = CalendarWriter.hasPermission(context)
        reloadKey++
    }
    // ... og når Android melder om ændringer i kalenderne, fx efter en synkronisering.
    DisposableEffect(hasPermission) {
        val stop: () -> Unit = if (hasPermission) {
            CalendarWriter.observeChanges(context) { reloadKey++ }
        } else {
            {}
        }
        onDispose { stop() }
    }
    LaunchedEffect(hasPermission, reloadKey) {
        if (hasPermission) {
            // En synkronisering giver mange ændringer på kort tid; saml dem til én genindlæsning.
            if (calendars != null) delay(500)
            calendars = withContext(Dispatchers.IO) { CalendarWriter.listCalendars(context) }
        }
    }

    SettingsPage(
        canSave = true,
        onSave = {
            onSave(selected, minutes)
            onDone()
        },
        onCancel = onDone,
        onBackSave = {
            if (selected != savedCalendar || minutes != savedMinutes) {
                onSave(selected, minutes)
                onNotice("Kalendervalget er gemt.")
            }
            onDone()
        },
        modifier = modifier
    ) {
        val chosen = selected
        Text(
            "Når du trykker »Skift«, skrives fx »ypso: ampul skiftet 02-12-2026 18:30« i den " +
                "valgte kalender. Vælg en kalender under din Google-konto, så kommer noten også " +
                "på calendar.google.com.",
            style = MaterialTheme.typography.bodySmall
        )
        if (!hasPermission) {
            Button(onClick = { permissionLauncher.launch(CalendarWriter.PERMISSIONS) }) {
                Text("Giv adgang til kalenderen")
            }
            if (chosen != null) {
                Text(
                    "Valgt: ${chosen.label} – men appen har ikke adgang til kalenderen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AlertRed
                )
            }
        } else {
            // Valget, så man kan se, hvad appen bruger, også før listen er hentet.
            Text(
                if (chosen == null) {
                    "Valgt: skriv ikke i kalender"
                } else {
                    "Valgt: »${chosen.label}«, noter på $minutes min."
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            CalendarOption(
                title = "Skriv ikke i kalender",
                subtitle = null,
                selected = chosen == null,
                onClick = { selected = null }
            )
            val found = calendars
            when {
                found == null -> Text("Henter kalendere …", style = MaterialTheme.typography.bodySmall)
                found.isEmpty() -> Text(
                    "Ingen kalendere fundet. Tilføj din Google-konto på telefonen og slå " +
                        "kalendersynkronisering til.",
                    style = MaterialTheme.typography.bodySmall
                )
                else -> found.forEach { calendar ->
                    CalendarOption(
                        title = calendar.displayName,
                        subtitle = calendar.accountName.takeIf { it.isNotBlank() && it != calendar.displayName },
                        selected = chosen?.id == calendar.id,
                        enabled = calendar.canWrite,
                        warning = when {
                            !calendar.canWrite -> "Kun læseadgang – appen kan ikke skrive her"
                            calendar.isGoogle && !calendar.syncEvents ->
                                "Synkroniseres ikke – slå »Synkroniser« til i Google Kalender-appen"
                            calendar.isGoogle && !calendar.visible ->
                                "Skjult i Google Kalender – sæt flueben ved kalenderen i appens menu for at se noterne"
                            else -> null
                        },
                        onClick = { selected = SelectedCalendar(calendar.id, calendar.label) }
                    )
                }
            }
            // Den valgte kalender kan forsvinde, fx hvis Google-kontoen er synkroniseret forfra.
            val missing = chosen?.takeIf { pick -> found != null && found.none { it.id == pick.id } }
            if (missing != null) {
                Text(
                    "Den valgte kalender »${missing.label}« findes ikke længere på telefonen, så appen " +
                        "kan ikke skrive i den. Vælg en anden kalender.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AlertRed
                )
            }
            if (chosen != null) {
                NoteLengthChoice(minutes = minutes, onChange = { minutes = it })
            }
            OutlinedButton(
                onClick = {
                    syncMessage = "Synkroniserer …"
                    scope.launch {
                        val accounts = withContext(Dispatchers.IO) { CalendarWriter.requestSync(context) }
                        syncMessage = if (accounts == 0) {
                            "Fandt ingen konti at synkronisere."
                        } else {
                            "Synkronisering startet. Listen opdaterer sig selv, når telefonen er færdig."
                        }
                        reloadKey++
                    }
                }
            ) {
                Text("Opdater")
            }
            syncMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text(
                "Mangler en kalender, eller når noterne ikke frem til calendar.google.com? Tryk " +
                    "»Opdater«. Tjek også, at deling af kalenderdata med andre apps er slået til i " +
                    "Google Kalender-appen under Indstillinger → Generelt. Kalendere, du kun må se og " +
                    "ikke ændre, fx en kalender du abonnerer på, kan appen ikke skrive i.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * »Android-version«: den højeste Android-version, YpsoPump-appen understøtter, med −/+.
 * Valget gemmes af [AndroidVersionPage].
 */
@Composable
private fun AndroidVersionSection(phone: Int, maxSupported: Int?, onChange: (Int?) -> Unit) {
    val context = LocalContext.current
    val support = androidSupport(phone, maxSupported)
    Text(
        "Vælg den højeste Android-version, som YpsoPump-appen understøtter, og ret den selv, når " +
            "YpsoPump-appen understøtter en nyere. Er telefonens version nyere, bliver Android-ikonet " +
            "øverst på forsiden rødt; ellers er det grønt.",
        style = MaterialTheme.typography.bodySmall
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Højeste version",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(SettingsLabelWidth)
        )
        StepButton(
            "−",
            "Højeste Android-version én lavere",
            enabled = maxSupported == null || maxSupported > MIN_ANDROID_VERSION
        ) { onChange(stepMaxAndroidVersion(maxSupported, -1, phone)) }
        Text(
            maxSupported?.let { "Android $it" } ?: "Ikke valgt",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f)
        )
        StepButton(
            "+",
            "Højeste Android-version én højere",
            enabled = maxSupported == null || maxSupported < MAX_ANDROID_VERSION_CHOICE
        ) { onChange(stepMaxAndroidVersion(maxSupported, 1, phone)) }
    }
    Text(
        when (support) {
            AndroidSupport.NOT_SET -> "Telefonen har Android $phone. Tryk − eller + for at vælge."
            AndroidSupport.SUPPORTED -> "Telefonen har Android $phone, som er understøttet."
            AndroidSupport.TOO_NEW -> "Telefonen har Android $phone, som er nyere end YpsoPump-appen understøtter."
        },
        style = MaterialTheme.typography.bodySmall,
        fontWeight = if (support == AndroidSupport.TOO_NEW) FontWeight.SemiBold else null,
        color = if (support == AndroidSupport.TOO_NEW) AlertRed else MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (maxSupported != null) {
        TextButton(onClick = { onChange(null) }) { Text("Ryd valget") }
    }
    OutlinedButton(
        onClick = {
            context.openOutsideApp(Intent(Intent.ACTION_VIEW, Uri.parse(CAMAPS_COMPATIBILITY_URL)))
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Hvilke operativsystemer er kompatible med CamAPS FX?", textAlign = TextAlign.Center)
    }
    Text(
        "Åbner svaret på camdiab.com i browseren, så du kan se, hvilke Android-versioner der er " +
            "understøttet.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/**
 * Den daglige påmindelse: til/fra og klokkeslæt. Der kommer højst én besked om dagen, på det
 * valgte klokkeslæt, så der aldrig kommer beskeder om natten.
 */
@Composable
private fun ReminderSection(
    reminder: ReminderSettings,
    onChange: (ReminderSettings) -> Unit,
    canNotify: Boolean,
    canAlarmExactly: Boolean,
    onAllowNotifications: () -> Unit,
    onAllowExactAlarms: () -> Unit
) {
    val clock = formatClock(reminder.time)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Daglig påmindelse", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = reminder.enabled, onCheckedChange = { onChange(reminder.copy(enabled = it)) })
    }
    if (!reminder.enabled) {
        Text(
            "Slå til for at få én besked om dagen, når en del snart skal skiftes.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Klokkeslæt",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(SettingsLabelWidth)
        )
        StepButton("−", "Påmindelse en halv time tidligere", enabled = true) {
            onChange(reminder.shifted(-REMINDER_STEP_MINUTES))
        }
        Text(
            "kl. $clock",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f)
        )
        StepButton("+", "Påmindelse en halv time senere", enabled = true) {
            onChange(reminder.shifted(REMINDER_STEP_MINUTES))
        }
    }
    Text(
        "Hver dag kl. $clock kommer der én besked, hvis en del er overskredet eller skal skiftes " +
            "inden kl. $clock dagen efter. Så får hvert skift en besked i god tid, også når det " +
            "falder om aftenen eller natten. Ellers kommer der ingen beskeder, heller ikke om natten.",
        style = MaterialTheme.typography.bodySmall
    )
    if (!canNotify) {
        Text(
            "Appen har ikke lov til at vise beskeder, så påmindelsen kan ikke ses.",
            style = MaterialTheme.typography.bodySmall,
            color = AlertRed
        )
        Button(onClick = onAllowNotifications) { Text("Tillad beskeder") }
    } else if (!canAlarmExactly) {
        Text(
            "Beskeden kan komme op til en time efter kl. $clock. Tillad »Alarmer og påmindelser« " +
                "for appen, så den kommer til tiden.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(onClick = onAllowExactAlarms) { Text("Åbn »Alarmer og påmindelser«") }
    }
}

/** Åbner en side i telefonens indstillinger; gør ingenting, hvis telefonen ikke har den. */
/** Åbner [intent] i en anden app, fx telefonens indstillinger eller browseren. */
private fun android.content.Context.openOutsideApp(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: android.content.ActivityNotFoundException) {
        android.util.Log.w("Settings", "Kunne ikke åbne ${intent.action} ${intent.data}", e)
    }
}

/**
 * Indstillinger for én del: "Mellem skift" (intervallet) og "Til næste skift", begge med −/+.
 * "Til næste skift" bruger intervallet, som det står i feltet lige nu.
 *
 * Har delen ingen gemt skiftedato, er [daysAgoText] teksten i feltet "Skiftet for … dage siden",
 * som står i stedet for "Til næste skift". Rammen er rød, indtil der står et gyldigt antal dage.
 */
@Composable
private fun PartSettings(
    type: PartType,
    intervalText: String,
    onIntervalText: (String) -> Unit,
    lastChanged: Instant?,
    onShift: (days: Int) -> Unit,
    now: Instant,
    daysAgoText: String?,
    onDaysAgoText: (String) -> Unit
) {
    val interval = intervalText.toIntOrNull() ?: 0
    val preview = PartState(type, interval.coerceAtLeast(1), lastChanged)
    val name = type.displayName
    val missing = daysAgoText != null && lastChanged == null

    // En ramme om hver del, så de er nemme at skelne fra hinanden, og rød, når skiftedatoen mangler.
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        border = if (missing) {
            BorderStroke(2.dp, AlertRed)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (missing) {
                    Text(
                        "Skiftedato mangler",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = AlertRed
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Mellem skift",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.width(SettingsLabelWidth)
                )
                StepButton("−", "$name: interval én dag kortere", enabled = interval > 1) {
                    onIntervalText((interval - 1).toString())
                }
                OutlinedTextField(
                    value = intervalText,
                    onValueChange = { input -> onIntervalText(input.filter(Char::isDigit).take(3)) },
                    suffix = { Text("dage") },
                    singleLine = true,
                    isError = interval <= 0,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                        .semantics { contentDescription = "$name: dage mellem skift" }
                )
                StepButton("+", "$name: interval én dag længere", enabled = interval < MAX_INTERVAL_DAYS) {
                    onIntervalText((interval + 1).toString())
                }
            }
            if (daysAgoText != null) {
                DaysAgoRow(name, daysAgoText, onDaysAgoText, preview, now)
            } else {
                NextChangeRow(name, preview, onShift, now)
            }
        }
    }
}

/** "Til næste skift" med −/+, der flytter næste skift én dag pr. tryk. */
@Composable
private fun NextChangeRow(name: String, preview: PartState, onShift: (days: Int) -> Unit, now: Instant) {
    val lastChanged = preview.lastChanged
    val earliest = changedAt(MAX_DAYS_AGO, now)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Til næste skift",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(SettingsLabelWidth)
        )
        StepButton(
            "−",
            "$name: næste skift én dag tidligere",
            enabled = lastChanged == null || lastChanged > earliest
        ) { onShift(-1) }
        Column(
            Modifier.weight(1f).padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                countdownText(preview, now),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                preview.nextChange()?.let { formatDay(it) } ?: "Tryk +, hvis den er skiftet nu",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2
            )
        }
        // Et skift kan ikke ligge i fremtiden, så "+" stopper, når delen regnes som skiftet nu.
        StepButton(
            "+",
            "$name: næste skift én dag senere",
            enabled = lastChanged == null || lastChanged < now
        ) { onShift(1) }
    }
}

/**
 * "Skiftet for … dage siden" for en del uden skiftedato. Under feltet står næste skift, når der
 * er skrevet et gyldigt antal dage, og ellers en rød opfordring.
 */
@Composable
private fun DaysAgoRow(
    name: String,
    daysAgoText: String,
    onDaysAgoText: (String) -> Unit,
    preview: PartState,
    now: Instant
) {
    val valid = preview.lastChanged != null
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Skiftet for",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(SettingsLabelWidth)
        )
        OutlinedTextField(
            value = daysAgoText,
            onValueChange = { input -> onDaysAgoText(input.filter(Char::isDigit).take(3)) },
            suffix = { Text("dage siden") },
            singleLine = true,
            isError = !valid,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp)
                .semantics { contentDescription = "$name: dage siden sidste skift" }
        )
    }
    Text(
        when {
            valid -> "${detailText(preview, now)} (${countdownText(preview, now)})"
            daysAgoText.isBlank() -> "Skriv antal dage siden sidste skift, eller 0, hvis det var i dag."
            else -> "Skriv et tal fra 0 til $MAX_DAYS_AGO."
        },
        style = MaterialTheme.typography.bodySmall,
        color = if (valid) MaterialTheme.colorScheme.onSurfaceVariant else AlertRed
    )
}

@Composable
internal fun StepButton(symbol: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics { contentDescription = description }
    ) {
        Text(
            symbol,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.clearAndSetSemantics { }
        )
    }
}

/** Kalendernotens varighed: 1, 15 eller 60 minutter fra skiftetidspunktet. */
@Composable
private fun NoteLengthChoice(minutes: Int, onChange: (Int) -> Unit) {
    Text("Notens varighed i kalenderen", style = MaterialTheme.typography.bodyMedium)
    Row(Modifier.fillMaxWidth().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
        NOTE_MINUTES_CHOICES.forEach { choice ->
            Row(
                Modifier
                    .weight(1f)
                    .selectable(selected = choice == minutes, onClick = { onChange(choice) }, role = Role.RadioButton)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = choice == minutes, onClick = null)
                Spacer(Modifier.width(4.dp))
                Text("$choice min.", style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun CalendarOption(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    warning: String? = null
) {
    val textColor = if (enabled) Color.Unspecified else GrayedOut
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, onClick = onClick, role = Role.RadioButton)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Spacer(Modifier.width(8.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = textColor)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = textColor)
            }
            if (warning != null) {
                Text(
                    warning,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (enabled) AlertRed else GrayedOut
                )
            }
        }
    }
}
