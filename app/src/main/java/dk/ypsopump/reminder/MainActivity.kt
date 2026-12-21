package dk.ypsopump.reminder

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val AlertRed = Color(0xFFC62828)
internal val GrayedOut = Color(0xFFA6A6A6)
/** Android-grøn, lidt mørkere end Androids egen, så ikonet kan ses på den hvide topbjælke. */
private val AndroidGreen = Color(0xFF00A152)
internal val SettingsLabelWidth = 100.dp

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

/** Skærmene i appen. Indstillingssiderne åbnes fra menuen (☰) på forsiden. */
private enum class Screen(val title: String) {
    PARTS("YpsoPump Reminder"),
    ORDER_PAGE("Bestil nye dele"),
    SETTINGS_PARTS("Dele"),
    ORDER_INFO("Bestillingsinfo"),
    ANDROID("Android-version"),
    REMINDER("Påmindelse"),
    CALENDAR("Google Kalender");

    /** En side i indstillingerne med »Annuller« og »Gem« nederst. */
    val isSettingsPage: Boolean get() = this != PARTS && this != ORDER_PAGE
}

@Composable
fun ReminderApp(viewModel: ReminderViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    var screen by rememberSaveable { mutableStateOf(Screen.PARTS) }
    // Bestillingsinfo kan åbnes fra menuen og fra bestillingssiden; "tilbage" går dertil.
    var orderInfoFrom by rememberSaveable { mutableStateOf(Screen.PARTS) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val orderPage = remember { OrderPageController() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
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

    // Indstillingssiderne har deres egen tilbage, som gemmer; denne gælder resten.
    BackHandler(enabled = screen != Screen.PARTS) {
        screen = when (screen) {
            Screen.ORDER_INFO -> orderInfoFrom
            // På bestillingssiden går tilbage først en side tilbage i formularen.
            Screen.ORDER_PAGE -> if (orderPage.goBack()) Screen.ORDER_PAGE else Screen.PARTS
            else -> Screen.PARTS
        }
    }
    // Er menuen åben, lukker tilbage den først.
    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    // En kort besked nederst, fx at ændringerne er gemt.
    val notice: (String) -> Unit = { message ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }
    // En side fra menuen. Menuen lukkes, og siden åbnes.
    val openPage: (Screen) -> Unit = { target ->
        if (target == Screen.ORDER_INFO) orderInfoFrom = Screen.PARTS
        screen = target
        scope.launch { drawerState.close() }
    }
    val closePage: () -> Unit = { screen = Screen.PARTS }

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

    ModalNavigationDrawer(
        drawerState = drawerState,
        // Menuen åbnes kun med ☰ (og lukkes med strøg), så et vandret strøg på forsiden ikke
        // åbner den ved et uheld.
        gesturesEnabled = drawerState.isOpen,
        drawerContent = { SettingsMenu(state = state, phoneAndroid = phoneAndroid, onOpen = openPage) }
    ) {
        Scaffold(
            topBar = {
                when {
                    screen.isSettingsPage -> TopBar(
                        navigationIcon = {
                            // Samme som telefonens tilbage: siden gemmer de gyldige ændringer.
                            IconButton(onClick = { backDispatcher?.onBackPressed() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Tilbage og gem")
                            }
                        },
                        title = { TopBarTitle(screen.title) }
                    )
                    screen == Screen.ORDER_PAGE -> TopBar(
                        title = { TopBarTitle(Screen.ORDER_PAGE.title) },
                        actions = {
                            TextButton(onClick = { state?.order?.let(orderPage::fill) }) { Text("Udfyld") }
                            TextButton(onClick = rememberOrderInfo) { Text("Husk") }
                            IconButton(onClick = { screen = Screen.PARTS }) {
                                Icon(Icons.Filled.Close, contentDescription = "Luk bestillingssiden")
                            }
                        }
                    )
                    else -> TopBar(
                        navigationIcon = {
                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                Icon(Icons.Filled.Menu, contentDescription = "Menu med indstillinger")
                            }
                        },
                        title = {
                            if (daysAgo == 0) TopBarTitle(Screen.PARTS.title) else BackdateTitle(daysAgo)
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
            val pageModifier = Modifier.padding(padding)
            if (showAndroidInfo && current != null) {
                AndroidStatusDialog(
                    phone = phoneAndroid,
                    maxSupported = current.maxAndroidVersion,
                    onOpenSettings = {
                        showAndroidInfo = false
                        screen = Screen.ANDROID
                    },
                    onDismiss = { showAndroidInfo = false }
                )
            }
            when {
                current == null -> Box(Modifier.fillMaxSize().padding(padding))
                screen == Screen.SETTINGS_PARTS -> PartsSettingsPage(
                    parts = current.parts,
                    onSave = { intervals, lastChanged -> viewModel.saveSettings(intervals, lastChanged) },
                    onNotice = notice,
                    onDone = closePage,
                    modifier = pageModifier
                )
                screen == Screen.ORDER_INFO -> OrderInfoScreen(
                    info = current.order,
                    onSave = viewModel::saveOrderInfo,
                    onNotice = notice,
                    onBack = { screen = orderInfoFrom },
                    modifier = pageModifier
                )
                screen == Screen.ANDROID -> AndroidVersionPage(
                    phone = phoneAndroid,
                    saved = current.maxAndroidVersion,
                    onSave = viewModel::saveMaxAndroidVersion,
                    onNotice = notice,
                    onDone = closePage,
                    modifier = pageModifier
                )
                screen == Screen.REMINDER -> ReminderPage(
                    saved = current.reminder,
                    onSave = viewModel::saveReminder,
                    onNotice = notice,
                    onDone = closePage,
                    modifier = pageModifier
                )
                screen == Screen.CALENDAR -> CalendarPage(
                    savedCalendar = current.calendar,
                    savedMinutes = current.noteMinutes,
                    onSave = { calendar, minutes ->
                        viewModel.saveCalendar(calendar)
                        viewModel.saveNoteMinutes(minutes)
                    },
                    onNotice = notice,
                    onDone = closePage,
                    modifier = pageModifier
                )
                screen == Screen.ORDER_PAGE -> OrderWebPage(
                    info = current.order,
                    controller = orderPage,
                    onOpenOrderInfo = {
                        orderInfoFrom = Screen.ORDER_PAGE
                        screen = Screen.ORDER_INFO
                    },
                    modifier = pageModifier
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
                    onOpenSettings = { screen = Screen.SETTINGS_PARTS },
                    modifier = pageModifier
                )
            }
        }
    }
}

/**
 * Menuen (☰) med indstillingssiderne. Under hver side står kort, hvad der er valgt, og med rødt,
 * hvis noget mangler eller er galt.
 */
@Composable
private fun SettingsMenu(state: AppState?, phoneAndroid: Int, onOpen: (Screen) -> Unit) {
    ModalDrawerSheet {
        Text(
            "Indstillinger",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(start = 28.dp, end = 16.dp, top = 24.dp, bottom = 12.dp)
        )
        HorizontalDivider()
        val missing = state?.let { partsMissingDate(it.parts) }.orEmpty()
        MenuEntry(
            title = Screen.SETTINGS_PARTS.title,
            subtitle = if (missing.isEmpty()) {
                "Intervaller og skiftedatoer"
            } else {
                "Skiftedato mangler for ${missingDateNames(missing)}"
            },
            alert = missing.isNotEmpty()
        ) { onOpen(Screen.SETTINGS_PARTS) }
        MenuEntry(
            title = Screen.ORDER_INFO.title,
            subtitle = state?.let { orderInfoSummary(it.order) }.orEmpty()
        ) { onOpen(Screen.ORDER_INFO) }
        val maxAndroid = state?.maxAndroidVersion
        val support = androidSupport(phoneAndroid, maxAndroid)
        MenuEntry(
            title = Screen.ANDROID.title,
            subtitle = when (support) {
                AndroidSupport.NOT_SET -> "Højeste version for YpsoPump-appen er ikke valgt"
                AndroidSupport.SUPPORTED -> "Android $phoneAndroid, højst Android $maxAndroid"
                AndroidSupport.TOO_NEW -> "Android $phoneAndroid er nyere end Android $maxAndroid"
            },
            alert = support == AndroidSupport.TOO_NEW
        ) { onOpen(Screen.ANDROID) }
        MenuEntry(
            title = Screen.REMINDER.title,
            subtitle = state?.reminder?.let { reminder ->
                if (reminder.enabled) "Hver dag kl. ${formatClock(reminder.time)}" else "Slået fra"
            }.orEmpty()
        ) { onOpen(Screen.REMINDER) }
        MenuEntry(
            title = Screen.CALENDAR.title,
            subtitle = state?.calendar?.let { "Noter i »${it.label}«" } ?: "Skriv ikke i kalender"
        ) { onOpen(Screen.CALENDAR) }
        Spacer(Modifier.weight(1f))
        Text(
            "Version ${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.bodySmall,
            color = GrayedOut,
            modifier = Modifier.padding(horizontal = 28.dp, vertical = 16.dp)
        )
    }
}

@Composable
private fun MenuEntry(title: String, subtitle: String, alert: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 28.dp, vertical = 12.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (subtitle.isNotEmpty()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (alert) FontWeight.SemiBold else null,
                color = if (alert) AlertRed else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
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
    navigationIcon: @Composable (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Surface(shadowElevation = 2.dp) {
        Row(
            // targetSdk 35 tvinger kant-til-kant på Android 15+, så hold bjælken under statusbjælken.
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(56.dp)
                .padding(start = if (navigationIcon == null) 16.dp else 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (navigationIcon != null) {
                navigationIcon()
                Spacer(Modifier.width(4.dp))
            }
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
        dismissButton = { TextButton(onClick = onOpenSettings) { Text("Ret version") } }
    )
}
