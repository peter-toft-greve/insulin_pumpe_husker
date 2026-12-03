package dk.ypsopump.reminder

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val AlertRed = Color(0xFFC62828)
private val GrayedOut = Color(0xFFA6A6A6)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // The UI is always light, so use dark status/navigation bar icons on every Android version.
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

@Composable
fun ReminderApp(viewModel: ReminderViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    BackHandler(enabled = showSettings) { showSettings = false }

    Scaffold(
        topBar = {
            TopBar(
                title = if (showSettings) "Indstillinger" else "YpsoPump Reminder",
                showSettingsButton = !showSettings,
                onSettings = { showSettings = true }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        val current = state
        when {
            current == null -> Box(Modifier.fillMaxSize().padding(padding))
            showSettings -> SettingsScreen(
                state = current,
                onSave = { intervals, calendar -> viewModel.saveSettings(intervals, calendar) },
                onBack = { showSettings = false },
                modifier = Modifier.padding(padding)
            )
            else -> PartList(
                parts = current.parts,
                onChanged = { part, daysAgo ->
                    scope.launch {
                        val result = viewModel.markChanged(part, current.calendar, daysAgo)
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val answer = snackbarHostState.showSnackbar(
                            message = changeMessage(result),
                            actionLabel = "Fortryd",
                            duration = SnackbarDuration.Long
                        )
                        if (answer == SnackbarResult.ActionPerformed) viewModel.undo(result)
                    }
                },
                modifier = Modifier.padding(padding)
            )
        }
    }
}

private fun changeMessage(result: ChangeResult): String {
    val part = result.part
    val changed = part.lastChanged?.let { " ${formatFriendly(it)}" }.orEmpty()
    val next = part.nextChange()?.let { " ${formatFriendly(it)}" }.orEmpty()
    val left = part.remaining(Instant.now())
    val leftText = when {
        left == null -> ""
        left.isNegative -> " – allerede overskredet"
        else -> " (om ${formatDuration(left)})"
    }
    val base = "${part.type.displayName} skiftet$changed. Næste skift$next$leftText."
    return when {
        result.calendarEventId != null -> "$base\nNoteret i kalenderen."
        result.calendarFailed -> "$base\nKunne ikke skrive i kalenderen – tjek Indstillinger."
        else -> base
    }
}

@Composable
private fun TopBar(title: String, showSettingsButton: Boolean, onSettings: () -> Unit) {
    Surface(shadowElevation = 2.dp) {
        Row(
            // targetSdk 35 forces edge-to-edge on Android 15+, so keep the bar below the status bar.
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(56.dp)
                .padding(start = 16.dp, end = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (showSettingsButton) {
                IconButton(onClick = onSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = "Indstillinger")
                }
            }
        }
    }
}

/**
 * The five parts, most urgent first. The cards share the available height so everything is
 * visible without scrolling; only on very short screens (e.g. landscape) does the list scroll.
 */
@Composable
private fun PartList(
    parts: List<PartState>,
    onChanged: (part: PartState, daysAgo: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    // Re-evaluated every 20 seconds and whenever a part changes, so the countdown stays live.
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(parts) {
        while (true) {
            now = Instant.now()
            delay(20_000)
        }
    }
    val sorted = parts.sortedBy { it.nextChange() ?: Instant.MIN }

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
                        onChanged = { daysAgo -> onChanged(part, daysAgo) },
                        modifier = Modifier.fillMaxWidth().height(cardHeight)
                    )
                }
            }
        }
    }
}

/**
 * One part. "dag −1" moves the replacement time one day back per tap (for when you forgot to
 * register it), "Skiftet" registers it, and "I dag" clears the offset again.
 */
@Composable
private fun PartCard(
    part: PartState,
    now: Instant,
    onChanged: (daysAgo: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var daysAgo by rememberSaveable { mutableIntStateOf(0) }
    // Forget a half-finished "dag −1" selection after two minutes without taps.
    LaunchedEffect(daysAgo) {
        if (daysAgo > 0) {
            delay(120_000)
            daysAgo = 0
        }
    }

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
                    Text(
                        part.type.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = mainText,
                        maxLines = 1
                    )
                    Text(
                        countdownText(part, now),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = mainText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (daysAgo > 0) {
                        Text(
                            "Registreres: ${formatFriendly(changedAt(daysAgo, now))}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = if (overdue) Color.White else colors.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Text(
                            detailText(part, now),
                            style = MaterialTheme.typography.bodySmall,
                            color = detailColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Button(
                        onClick = {
                            onChanged(daysAgo)
                            daysAgo = 0
                        },
                        colors = if (overdue) {
                            ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = AlertRed)
                        } else {
                            ButtonDefaults.buttonColors()
                        },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text(if (daysAgo == 0) "Skiftet" else "Skiftet −$daysAgo d")
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val smallColor = if (overdue) Color.White else colors.primary
                        if (daysAgo > 0) {
                            TextButton(
                                onClick = { daysAgo = 0 },
                                colors = ButtonDefaults.textButtonColors(contentColor = smallColor),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text("I dag")
                            }
                        }
                        OutlinedButton(
                            onClick = { daysAgo = (daysAgo + 1).coerceAtMost(MAX_DAYS_AGO) },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = smallColor),
                            border = BorderStroke(1.dp, smallColor.copy(alpha = 0.6f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text("dag −1")
                        }
                    }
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
    onSave: (Map<PartType, Int>, SelectedCalendar?) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val intervalTexts = remember(state.parts) {
        mutableStateMapOf<PartType, String>().apply {
            state.parts.forEach { put(it.type, it.intervalDays.toString()) }
        }
    }
    var selectedCalendar by remember(state.calendar) { mutableStateOf(state.calendar) }
    var hasPermission by remember { mutableStateOf(CalendarWriter.hasPermission(context)) }
    var calendars by remember { mutableStateOf<List<DeviceCalendar>?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted -> hasPermission = granted.values.all { it } }

    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            calendars = withContext(Dispatchers.IO) { CalendarWriter.listWritableCalendars(context) }
        }
    }

    val intervals = PartType.entries.associateWith { intervalTexts[it]?.toIntOrNull() ?: 0 }
    val allValid = intervals.values.all { it > 0 }

    Column(
        modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Udskiftningsintervaller", style = MaterialTheme.typography.titleMedium)
        PartType.entries.forEach { type ->
            val text = intervalTexts[type].orEmpty()
            OutlinedTextField(
                value = text,
                onValueChange = { input -> intervalTexts[type] = input.filter(Char::isDigit).take(3) },
                label = { Text(type.displayName) },
                suffix = { Text("dage") },
                singleLine = true,
                isError = (text.toIntOrNull() ?: 0) <= 0,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
        }

        HorizontalDivider()

        Text("Google Kalender", style = MaterialTheme.typography.titleMedium)
        Text(
            "Når du trykker »Skiftet«, skrives fx »ypso: ampul skiftet 02-12-2026 18:30« i den " +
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
            CalendarOption(
                title = "Skriv ikke i kalender",
                subtitle = null,
                selected = selectedCalendar == null,
                onClick = { selectedCalendar = null }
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
                        onClick = { selectedCalendar = SelectedCalendar(calendar.id, calendar.label) }
                    )
                }
            }
        }

        HorizontalDivider()

        Button(
            onClick = {
                onSave(intervals, selectedCalendar)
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

@Composable
private fun CalendarOption(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(8.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
