package dk.ypsopump.reminder

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val AlertRed = Color(0xFFC62828)
private val GrayedOut = Color(0xFFA6A6A6)
/** Android-grøn, lidt mørkere end Androids egen, så ikonet kan ses på den hvide topbjælke. */
private val AndroidGreen = Color(0xFF00A152)
private val SettingsLabelWidth = 100.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Appen er altid lys, så brug mørke ikoner i status- og navigationsbjælken på alle Android-versioner.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.argb(0x80, 0x1b, 0x1b, 0x1b)
            )
        )
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme { ReminderApp() }
        }
    }
}

/** Skærmene i appen. Bestillingsinfo er en undermenu i Indstillinger. */
private enum class Screen { PARTS, SETTINGS, ORDER_INFO, ORDER_PAGE }

@Composable
fun ReminderApp(viewModel: ReminderViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    var screen by rememberSaveable { mutableStateOf(Screen.PARTS) }
    // Bestillingsinfo kan åbnes fra Indstillinger og fra bestillingssiden; "tilbage" går dertil.
    var orderInfoFrom by rememberSaveable { mutableStateOf(Screen.SETTINGS) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val orderPage = remember { OrderPageController() }
    // Telefonens Android-version, fx 16, og popup'en fra Android-ikonet i topbjælken.
    val phoneAndroid = remember { androidMajorVersion(Build.VERSION.RELEASE, Build.VERSION.SDK_INT) }
    var showAndroidInfo by rememberSaveable { mutableStateOf(false) }

    // "dag −1" i topbjælken: hvor mange dage tilbage det næste "Skift" registreres.
    var daysAgo by rememberSaveable { mutableIntStateOf(0) }
    // Glem et halvt færdigt "dag −1"-valg efter to minutter uden tryk.
    LaunchedEffect(daysAgo) {
        if (daysAgo > 0) {
            delay(120_000)
            daysAgo = 0
        }
    }

    BackHandler(enabled = screen != Screen.PARTS) {
        screen = when (screen) {
            Screen.ORDER_INFO -> orderInfoFrom
            // På bestillingssiden går tilbage først en side tilbage i formularen.
            Screen.ORDER_PAGE -> if (orderPage.goBack()) Screen.ORDER_PAGE else Screen.PARTS
            else -> Screen.PARTS
        }
    }

    // »Husk« på bestillingssiden: gem formularens felter i Bestillingsinfo.
    val rememberOrderInfo: () -> Unit = {
        val saved = state?.order ?: OrderInfo()
        orderPage.read { values ->
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                if (values == null) {
                    snackbarHostState.showSnackbar("Fandt ikke bestillingsformularen på siden, så intet er gemt.")
                } else {
                    val captured = orderInfoFromForm(values, saved)
                    viewModel.saveOrderInfo(captured.info)
                    val skipped = if (captured.rejected.isEmpty()) {
                        ""
                    } else {
                        " Ikke gemt: ${danishList(captured.rejected)}."
                    }
                    snackbarHostState.showSnackbar(
                        message = "Oplysningerne fra formularen er gemt i Bestillingsinfo og udfyldes næste gang.$skipped",
                        withDismissAction = captured.rejected.isNotEmpty(),
                        duration = if (captured.rejected.isEmpty()) SnackbarDuration.Short else SnackbarDuration.Long
                    )
                }
            }
        }
    }

    Scaffold(
        topBar = {
            when (screen) {
                Screen.SETTINGS -> TopBar(title = { TopBarTitle("Indstillinger") })
                Screen.ORDER_INFO -> TopBar(title = { TopBarTitle("Bestillingsinfo") })
                Screen.ORDER_PAGE -> TopBar(
                    title = { TopBarTitle(PartType.ORDER.displayName) },
                    actions = {
                        TextButton(onClick = { state?.order?.let(orderPage::fill) }) { Text("Udfyld") }
                        TextButton(onClick = rememberOrderInfo) { Text("Husk") }
                        IconButton(onClick = { screen = Screen.PARTS }) {
                            Icon(Icons.Filled.Close, contentDescription = "Luk bestillingssiden")
                        }
                    }
                )
                Screen.PARTS -> TopBar(
                    title = {
                        if (daysAgo == 0) TopBarTitle("YpsoPump Reminder") else BackdateTitle(daysAgo)
                    },
                    actions = {
                        if (daysAgo > 0) {
                            IconButton(onClick = { daysAgo = 0 }) {
                                Icon(Icons.Filled.Close, contentDescription = "Tilbage til i dag")
                            }
                        }
                        OutlinedButton(
                            onClick = { daysAgo = (daysAgo + 1).coerceAtMost(MAX_DAYS_AGO) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Text("dag −1")
                        }
                        IconButton(onClick = { screen = Screen.SETTINGS }) {
                            Icon(Icons.Filled.Settings, contentDescription = "Indstillinger")
                        }
                        state?.let { loaded ->
                            AndroidStatusButton(phoneAndroid, loaded.maxAndroidVersion) { showAndroidInfo = true }
                        }
                    }
                )
            }
        },
        // Beskeden efter "Skift" vises som bundbjælke og ikke oven på listen. Så får den sin egen
        // plads, kortene skrumper lidt, mens den vises, og "Fortryd" kan aldrig ligge oven på et
        // korts "Skift"-knap (et tryk dér fortrød før det forrige skift i stedet).
        bottomBar = {
            SnackbarHost(snackbarHostState, Modifier.navigationBarsPadding()) { data ->
                Snackbar(data, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            }
        }
    ) { padding ->
        val current = state
        if (showAndroidInfo && current != null) {
            AndroidStatusDialog(
                phone = phoneAndroid,
                maxSupported = current.maxAndroidVersion,
                onOpenSettings = {
                    showAndroidInfo = false
                    screen = Screen.SETTINGS
                },
                onDismiss = { showAndroidInfo = false }
            )
        }
        when {
            current == null -> Box(Modifier.fillMaxSize().padding(padding))
            // Bestillingsinfo vises inde i Indstillinger, så kladderne til delene ikke glemmes.
            screen == Screen.SETTINGS || screen == Screen.ORDER_INFO -> SettingsScreen(
                state = current,
                onSave = { intervals, lastChanged -> viewModel.saveSettings(intervals, lastChanged) },
                onCalendar = viewModel::saveCalendar,
                onNoteMinutes = viewModel::saveNoteMinutes,
                onReminder = viewModel::saveReminder,
                phoneAndroid = phoneAndroid,
                onMaxAndroidVersion = viewModel::saveMaxAndroidVersion,
                showOrderInfo = screen == Screen.ORDER_INFO,
                onOpenOrderInfo = {
                    orderInfoFrom = Screen.SETTINGS
                    screen = Screen.ORDER_INFO
                },
                onSaveOrderInfo = viewModel::saveOrderInfo,
                onCloseOrderInfo = { screen = orderInfoFrom },
                onNotice = { message ->
                    scope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(message)
                    }
                },
                onBack = { screen = Screen.PARTS },
                modifier = Modifier.padding(padding)
            )
            screen == Screen.ORDER_PAGE -> OrderWebPage(
                info = current.order,
                controller = orderPage,
                onOpenOrderInfo = {
                    orderInfoFrom = Screen.ORDER_PAGE
                    screen = Screen.ORDER_INFO
                },
                modifier = Modifier.padding(padding)
            )
            else -> PartList(
                parts = current.parts,
                daysAgo = daysAgo,
                onChanged = { part ->
                    val back = daysAgo
                    daysAgo = 0
                    // »Bestil« åbner også bestillingsformularen, men ikke når bestillingen
                    // registreres bagud med »dag −1«: så er der allerede bestilt.
                    if (part.type.isOrder && back == 0) screen = Screen.ORDER_PAGE
                    scope.launch {
                        val result = viewModel.markChanged(part, current.calendar, back)
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val answer = snackbarHostState.showSnackbar(
                            message = changeMessage(result),
                            actionLabel = "Fortryd",
                            // En kalenderfejl bliver stående (med ✕), så der er tid til at læse den.
                            withDismissAction = result.needsAttention,
                            duration = if (result.needsAttention) {
                                SnackbarDuration.Indefinite
                            } else {
                                SnackbarDuration.Long
                            }
                        )
                        if (answer == SnackbarResult.ActionPerformed) {
                            viewModel.undo(result)
                            snackbarHostState.showSnackbar(
                                message = undoMessage(result),
                                duration = SnackbarDuration.Short
                            )
                        }
                    }
                },
                onOpenSettings = { screen = Screen.SETTINGS },
                modifier = Modifier.padding(padding)
            )
        }
    }
}

private fun changeMessage(result: ChangeResult): String {
    val part = result.part
    val changed = part.lastChanged?.let { " ${formatDay(it)}" }.orEmpty()
    val nextChange = part.nextChange()
    val next = nextChange?.let { " ${formatDay(it)}" }.orEmpty()
    val now = Instant.now()
    val leftText = when {
        nextChange == null -> ""
        nextChange.isBefore(now) -> " – allerede overskredet"
        else -> " (om ${formatTimeBetween(now, nextChange)})"
    }
    val base = "${part.type.doneText}$changed. ${part.type.nextLabel}$next$leftText."
    return when {
        result.calendarEventId != null && result.calendarHidden ->
            "$base\nNoteret i kalenderen »${result.calendarName}«, men den er skjult i Google " +
                "Kalender-appen. Sæt flueben ved den i appens menu for at se noterne."
        result.calendarEventId != null -> "$base\nNoteret i kalenderen »${result.calendarName}«."
        result.calendarError != null -> "$base\nIkke noteret i kalenderen: ${result.calendarError}"
        else -> base
    }
}

/** Kalendernoten mangler eller kan ikke ses, så beskeden skal blive stående. */
private val ChangeResult.needsAttention: Boolean get() = calendarError != null || calendarHidden

private fun undoMessage(result: ChangeResult): String {
    val note = if (result.calendarEventId != null) " Kalendernoten er slettet." else ""
    return "Fortrudt: ${result.part.type.displayName} står som før.$note"
}

@Composable
private fun TopBar(
    title: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Surface(shadowElevation = 2.dp) {
        Row(
            // targetSdk 35 tvinger kant-til-kant på Android 15+, så hold bjælken under statusbjælken.
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(56.dp)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f)) { title() }
            actions()
        }
    }
}

@Composable
private fun TopBarTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

/**
 * Vises i stedet for appens navn, mens "dag −1" er aktiv: "Skifte dato" og datoen, fx
 * "torsdag den 3. dec". Kalendernoten får det nuværende klokkeslæt på den dato.
 */
@Composable
private fun BackdateTitle(daysAgo: Int) {
    Column {
        Text(
            "Skifte dato",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            formatDay(changedAt(daysAgo)),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * De fem dele og bestillingen af nye dele, mest presserende øverst. Kortene deler den ledige højde, så alt kan ses uden at
 * scrolle; kun på meget lave skærme (fx liggende) kan listen scrolles. Mangler en del en
 * skiftedato, står der øverst en opfordring til at angive den i Indstillinger.
 */
@Composable
private fun PartList(
    parts: List<PartState>,
    daysAgo: Int,
    onChanged: (part: PartState) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Opdateres hvert 20. sekund, og når en del ændres, så nedtællingen holdes ajour.
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(parts) {
        while (true) {
            now = Instant.now()
            delay(20_000)
        }
    }
    val sorted = parts.sortedBy { it.nextChange() ?: Instant.MIN }
    val missing = partsMissingDate(parts)

    Column(modifier.fillMaxSize()) {
        if (missing.isNotEmpty()) {
            MissingDatesBanner(
                missing = missing,
                onOpenSettings = onOpenSettings,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)
            )
        }
        PartCards(sorted, now, daysAgo, onChanged, Modifier.weight(1f))
    }
}

/** Beder om skiftedatoerne, der mangler, fx lige efter installation. Forsvinder, når de er angivet. */
@Composable
private fun MissingDatesBanner(missing: List<PartType>, onOpenSettings: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer
        )
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Skiftedato mangler for ${missingDateNames(missing)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Skriv, hvor mange dage der er gået siden sidste skift.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onOpenSettings,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                modifier = Modifier.height(40.dp)
            ) {
                Text("Angiv")
            }
        }
    }
}

@Composable
private fun PartCards(
    sorted: List<PartState>,
    now: Instant,
    daysAgo: Int,
    onChanged: (part: PartState) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val outerPadding = 12.dp
        val gap = 8.dp
        val count = sorted.size.coerceAtLeast(1)
        val cardHeight = ((maxHeight - outerPadding * 2 - gap * (count - 1)) / count)
            .coerceAtLeast(96.dp)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(outerPadding),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            sorted.forEach { part ->
                key(part.type) {
                    PartCard(
                        part = part,
                        now = now,
                        daysAgo = daysAgo,
                        onChanged = { onChanged(part) },
                        modifier = Modifier.fillMaxWidth().height(cardHeight)
                    )
                }
            }
        }
    }
}

/**
 * Én del. "Skift" registrerer skiftet nu, eller [daysAgo] dage tilbage, når der er trykket på
 * "dag −1" i topbjælken (til når man har glemt at registrere det). For bestillingen hedder
 * knappen "Bestil".
 */
@Composable
private fun PartCard(
    part: PartState,
    now: Instant,
    daysAgo: Int,
    onChanged: () -> Unit,
    modifier: Modifier = Modifier
) {
    val urgency = part.urgency(now)
    val overdue = urgency == Urgency.OVERDUE
    val colors = MaterialTheme.colorScheme
    val mainText = when (urgency) {
        Urgency.OVERDUE -> Color.White
        Urgency.DUE_SOON -> AlertRed
        Urgency.LATER -> GrayedOut
        else -> colors.onSurface
    }
    val detailColor = when (urgency) {
        Urgency.OVERDUE -> Color.White.copy(alpha = 0.9f)
        Urgency.DUE_SOON -> AlertRed
        Urgency.LATER -> GrayedOut
        else -> colors.onSurfaceVariant
    }
    val barColor = when (urgency) {
        Urgency.OVERDUE -> Color.White
        Urgency.DUE_SOON -> AlertRed
        Urgency.LATER -> GrayedOut
        else -> colors.primary
    }
    val border = when (urgency) {
        Urgency.OVERDUE, Urgency.DUE_SOON -> BorderStroke(2.dp, AlertRed)
        else -> BorderStroke(1.dp, colors.outlineVariant)
    }

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        border = border,
        colors = CardDefaults.cardColors(containerColor = if (overdue) AlertRed else colors.surface)
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(
                Modifier.fillMaxWidth().weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                    // Navn og nedtælling har samme skriftstørrelse.
                    Text(
                        part.type.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = mainText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        countdownText(part, now),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = mainText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        detailText(part, now),
                        style = MaterialTheme.typography.bodySmall,
                        color = detailColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = onChanged,
                    colors = if (overdue) {
                        ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = AlertRed)
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                    modifier = Modifier.height(40.dp)
                ) {
                    val label = part.type.actionLabel
                    Text(if (daysAgo == 0) label else "$label −$daysAgo d")
                }
            }
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { part.remainingFraction(now) },
                modifier = Modifier.fillMaxWidth(),
                color = barColor,
                trackColor = barColor.copy(alpha = 0.2f)
            )
        }
    }
}

@Composable
private fun SettingsScreen(
    state: AppState,
    onSave: (Map<PartType, Int>, Map<PartType, Instant>) -> Unit,
    onCalendar: (SelectedCalendar?) -> Unit,
    onNoteMinutes: (Int) -> Unit,
    onReminder: (ReminderSettings) -> Unit,
    phoneAndroid: Int,
    onMaxAndroidVersion: (Int?) -> Unit,
    showOrderInfo: Boolean,
    onOpenOrderInfo: () -> Unit,
    onSaveOrderInfo: (OrderInfo) -> Unit,
    onCloseOrderInfo: () -> Unit,
    /** Viser en kort besked nederst, fx at ændringerne er gemt. */
    onNotice: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    // Kladder for delene: de gemmes først, når der trykkes "Gem" eller gås tilbage. Kalender,
    // notens varighed og påmindelse gemmes derimod, så snart de vælges, og vises fra det gemte (state).
    val intervalTexts = remember(state.parts) {
        mutableStateMapOf<PartType, String>().apply {
            state.parts.forEach { put(it.type, it.intervalDays.toString()) }
        }
    }
    val lastChangedDraft = remember(state.parts) {
        mutableStateMapOf<PartType, Instant?>().apply {
            state.parts.forEach { put(it.type, it.lastChanged) }
        }
    }
    var now by remember { mutableStateOf(Instant.now()) }
    // Delene uden gemt skiftedato får feltet »Skiftet for … dage siden« i stedet for −/+, indtil
    // der er trykket »Gem«. Så forsvinder feltet ikke, mens man skriver.
    val missingDate = partsMissingDate(state.parts)
    val daysAgoTexts = remember(state.parts) { mutableStateMapOf<PartType, String>() }
    fun draftLastChanged(type: PartType): Instant? =
        if (type in missingDate) {
            daysAgoTexts[type]?.let(::parseDaysAgo)?.let { changedAt(it, now) }
        } else {
            lastChangedDraft[type]
        }
    val stillMissing = missingDate.filter { draftLastChanged(it) == null }
    val selectedCalendar = state.calendar
    var hasPermission by remember { mutableStateOf(CalendarWriter.hasPermission(context)) }
    var calendars by remember { mutableStateOf<List<DeviceCalendar>?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var syncMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted -> hasPermission = granted.values.all { it } }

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
            context.openSettings(Reminders.notificationSettingsIntent(context))
        }
    }

    // Hent kalenderlisten igen, når man vender tilbage til appen (fx efter at have oprettet en
    // kalender eller givet adgang i telefonens indstillinger) ...
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasPermission = CalendarWriter.hasPermission(context)
        reloadKey++
        // Tilladelserne til påmindelsen kan være ændret i telefonens indstillinger.
        canNotify = Reminders.canNotify(context)
        canAlarmExactly = Reminders.canAlarmExactly(context)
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

    // Ændringerne af delene, som »Gem« og tilbage gemmer. Et tomt felt »Skiftet for« er i orden
    // (delen mangler så stadig sin dato), men ikke et for stort tal.
    fun changes(): PartChanges = partChanges(
        parts = state.parts,
        intervalTexts = intervalTexts,
        lastChangedDrafts = PartType.entries.associateWith { draftLastChanged(it) },
        invalidDates = missingDate.filterTo(mutableSetOf()) { type ->
            !daysAgoTexts[type].isNullOrBlank() && draftLastChanged(type) == null
        }
    )

    // Tilbage (knappen eller bevægelsen) gemmer de gyldige ændringer ligesom »Gem«, så en dato,
    // der lige er skrevet ind, ikke forsvinder. Kun »Annuller« glemmer ændringerne.
    BackHandler(enabled = !showOrderInfo) {
        val changes = changes()
        if (!changes.isEmpty) onSave(changes.intervals, changes.lastChanged)
        partChangesMessage(changes)?.let(onNotice)
        onBack()
    }

    if (showOrderInfo) {
        OrderInfoScreen(
            info = state.order,
            onSave = onSaveOrderInfo,
            onNotice = onNotice,
            onBack = onCloseOrderInfo,
            modifier = modifier
        )
        return
    }

    val allValid = changes().invalid.isEmpty()

    Column(
        modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Dele", style = MaterialTheme.typography.titleMedium)
        Text(
            "»Mellem skift« er antal dage mellem hvert skift. »Til næste skift« flytter næste " +
                "skift én dag frem eller tilbage pr. tryk, fx hvis appen ikke passer med pumpen. " +
                "Ændringer af delene gemmes, når du trykker »Gem« nederst eller går tilbage. " +
                "»Annuller« glemmer dem.",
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

        HorizontalDivider()

        Text("Bestilling", style = MaterialTheme.typography.titleMedium)
        Text(
            "»Bestil« på forsiden registrerer bestillingen ligesom et skift og åbner " +
                "bestillingsformularen, udfyldt med oplysningerne fra Bestillingsinfo. Du vælger selv " +
                "dele og trykker »Bekræft bestilling« på siden.",
            style = MaterialTheme.typography.bodySmall
        )
        OutlinedButton(onClick = onOpenOrderInfo, modifier = Modifier.fillMaxWidth()) {
            Text("Bestillingsinfo")
        }
        Text(
            orderInfoSummary(state.order),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        HorizontalDivider()

        AndroidVersionSection(phone = phoneAndroid, maxSupported = state.maxAndroidVersion, onChange = onMaxAndroidVersion)

        HorizontalDivider()

        ReminderSection(
            reminder = state.reminder,
            onChange = { changed ->
                onReminder(changed)
                if (changed.enabled && !canNotify) askForNotifications()
            },
            canNotify = canNotify,
            canAlarmExactly = canAlarmExactly,
            onAllowNotifications = askForNotifications,
            onAllowExactAlarms = {
                Reminders.exactAlarmSettingsIntent(context)?.let { context.openSettings(it) }
            }
        )

        HorizontalDivider()

        Text("Google Kalender", style = MaterialTheme.typography.titleMedium)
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
            if (state.calendar != null) {
                Text(
                    "Valgt: ${state.calendar.label} – men appen har ikke adgang til kalenderen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AlertRed
                )
            }
        } else {
            // Det gemte valg, så man kan se, hvad appen bruger, også før listen er hentet.
            Text(
                if (selectedCalendar == null) {
                    "Valgt: skriv ikke i kalender"
                } else {
                    "Valgt: »${selectedCalendar.label}«, noter på ${state.noteMinutes} min."
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            CalendarOption(
                title = "Skriv ikke i kalender",
                subtitle = null,
                selected = selectedCalendar == null,
                onClick = { onCalendar(null) }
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
                        selected = selectedCalendar?.id == calendar.id,
                        enabled = calendar.canWrite,
                        warning = when {
                            !calendar.canWrite -> "Kun læseadgang – appen kan ikke skrive her"
                            calendar.isGoogle && !calendar.syncEvents ->
                                "Synkroniseres ikke – slå »Synkroniser« til i Google Kalender-appen"
                            calendar.isGoogle && !calendar.visible ->
                                "Skjult i Google Kalender – sæt flueben ved kalenderen i appens menu for at se noterne"
                            else -> null
                        },
                        onClick = { onCalendar(SelectedCalendar(calendar.id, calendar.label)) }
                    )
                }
            }
            // Den gemte kalender kan forsvinde, fx hvis Google-kontoen er synkroniseret forfra.
            val missing = selectedCalendar?.takeIf { chosen -> found != null && found.none { it.id == chosen.id } }
            if (missing != null) {
                Text(
                    "Den valgte kalender »${missing.label}« findes ikke længere på telefonen, så appen " +
                        "kan ikke skrive i den. Vælg en anden kalender.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AlertRed
                )
            }
            if (selectedCalendar != null) {
                NoteLengthChoice(minutes = state.noteMinutes, onChange = onNoteMinutes)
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

        HorizontalDivider()

        Text(
            "Android-version, påmindelse, kalender og notens varighed gemmes, så snart du vælger dem, og " +
                "Bestillingsinfo har sin egen »Gem«. »Gem« (eller tilbage) og »Annuller« her gælder " +
                "kun ændringer af delene øverst.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(
            onClick = {
                // Gem kun det, der faktisk er ændret: intervaller og skiftetidspunkter, der er
                // flyttet med +/− eller skrevet ind.
                val changes = changes()
                onSave(changes.intervals, changes.lastChanged)
                onBack()
            },
            enabled = allValid,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Gem")
        }
        TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Annuller") }
        Text(
            "Version ${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.bodySmall,
            color = GrayedOut,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}

/**
 * Android-ikonet i topbjælken: grønt, når telefonens Android-version er understøttet af
 * YpsoPump-appen, rødt, når den er nyere end den valgte højeste version, og gråt, når der ikke er
 * valgt en version. Et tryk viser versionerne.
 */
@Composable
private fun AndroidStatusButton(phone: Int, maxSupported: Int?, onClick: () -> Unit) {
    val tint = when (androidSupport(phone, maxSupported)) {
        AndroidSupport.SUPPORTED -> AndroidGreen
        AndroidSupport.TOO_NEW -> AlertRed
        AndroidSupport.NOT_SET -> GrayedOut
    }
    IconButton(onClick = onClick) {
        Icon(
            painterResource(R.drawable.ic_android),
            contentDescription = androidStatusDescription(phone, maxSupported),
            tint = tint
        )
    }
}

/** Popup'en fra Android-ikonet: telefonens version og den højeste, YpsoPump-appen understøtter. */
@Composable
private fun AndroidStatusDialog(phone: Int, maxSupported: Int?, onOpenSettings: () -> Unit, onDismiss: () -> Unit) {
    val tooNew = androidSupport(phone, maxSupported) == AndroidSupport.TOO_NEW
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                painterResource(R.drawable.ic_android),
                contentDescription = null,
                tint = when (androidSupport(phone, maxSupported)) {
                    AndroidSupport.SUPPORTED -> AndroidGreen
                    AndroidSupport.TOO_NEW -> AlertRed
                    AndroidSupport.NOT_SET -> GrayedOut
                }
            )
        },
        title = { Text(if (tooNew) "Android er for ny" else "Android-version") },
        text = { Text(androidStatusText(phone, maxSupported)) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        dismissButton = { TextButton(onClick = onOpenSettings) { Text("Indstillinger") } }
    )
}

/**
 * »Android-version« i Indstillinger: den højeste Android-version, YpsoPump-appen understøtter,
 * med −/+. Den gemmes med det samme.
 */
@Composable
private fun AndroidVersionSection(phone: Int, maxSupported: Int?, onChange: (Int?) -> Unit) {
    val support = androidSupport(phone, maxSupported)
    Text("Android-version", style = MaterialTheme.typography.titleMedium)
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
    Text("Påmindelse", style = MaterialTheme.typography.titleMedium)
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
private fun android.content.Context.openSettings(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: android.content.ActivityNotFoundException) {
        android.util.Log.w("Settings", "Kunne ikke åbne ${intent.action}", e)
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
private fun StepButton(symbol: String, description: String, enabled: Boolean, onClick: () -> Unit) {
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
