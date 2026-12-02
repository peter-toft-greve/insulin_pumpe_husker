package dk.ypsopump.reminder

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class PumpPart(
    val id: String,
    val name: String,
    val intervalDays: Int,
    val lastChanged: LocalDate
) {
    val nextChange: LocalDate get() = lastChanged.plusDays(intervalDays.toLong())
    val daysRemaining: Long get() = ChronoUnit.DAYS.between(LocalDate.now(), nextChange)
}

private val initialParts = listOf(
    PumpPart("infusion", "Infusionssæt", 3, LocalDate.now()),
    PumpPart("ampoule", "Ampul", 7, LocalDate.now()),
    PumpPart("battery", "Pumpebatteri", 30, LocalDate.now()),
    PumpPart("cap", "Batterilåg", 90, LocalDate.now()),
    PumpPart("sensor", "Sensor", 15, LocalDate.now())
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ReminderApp() }
    }
}

@Composable
fun ReminderApp() {
    var parts by remember { mutableStateOf(initialParts) }
    var showSettings by remember { mutableStateOf(false) }

    MaterialTheme {
        Scaffold(
            topBar = {
                TopAppBarPlaceholder(
                    onSettings = { showSettings = true }
                )
            }
        ) { padding ->
            if (showSettings) {
                SettingsScreen(
                    parts = parts,
                    onSave = { updated -> parts = updated },
                    onBack = { showSettings = false },
                    modifier = Modifier.padding(padding)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Text("Næste planlagte udskiftninger", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text("Tryk på en del, når den er udskiftet.", style = MaterialTheme.typography.bodySmall)
                    }
                    items(parts.sortedBy { it.nextChange }, key = { it.id }) { part ->
                        PartCard(part = part, onChanged = {
                            parts = parts.map {
                                if (it.id == part.id) it.copy(lastChanged = LocalDate.now()) else it
                            }
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun TopAppBarPlaceholder(onSettings: () -> Unit) {
    Surface(shadowElevation = 2.dp) {
        Row(
            // targetSdk 35 forces edge-to-edge on Android 15+, so keep the bar below the status bar.
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("YpsoPump Reminder", style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = onSettings) { Text("Indstillinger") }
        }
    }
}

@Composable
private fun PartCard(part: PumpPart, onChanged: () -> Unit) {
    val overdue = part.daysRemaining < 0
    val urgent = part.daysRemaining in 0..1
    val later = part.daysRemaining > 7
    val borderColor = if (urgent || overdue) Color.Red else MaterialTheme.colorScheme.outlineVariant
    val textColor = when {
        overdue || urgent -> Color.Red
        later -> Color.LightGray
        else -> MaterialTheme.colorScheme.onSurface
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(if (urgent || overdue) 2.dp else 1.dp, borderColor),
        colors = CardDefaults.cardColors(
            containerColor = if (overdue) Color(0xFFFFE1E1) else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(part.name, style = MaterialTheme.typography.titleMedium, color = textColor)
            Text(
                when {
                    overdue -> "Overskredet med ${-part.daysRemaining} dag(e)"
                    part.daysRemaining == 0L -> "Skal udskiftes i dag"
                    else -> "Næste skift om ${part.daysRemaining} dag(e)"
                },
                style = MaterialTheme.typography.headlineSmall,
                color = textColor
            )
            Text("Næste dato: ${part.nextChange}", style = MaterialTheme.typography.bodySmall)
            Button(onClick = onChanged, modifier = Modifier.fillMaxWidth()) {
                Text("Jeg har skiftet ${part.name.lowercase()}")
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    parts: List<PumpPart>,
    onSave: (List<PumpPart>) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var edited by remember(parts) { mutableStateOf(parts) }
    Column(
        modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Indstillinger", style = MaterialTheme.typography.headlineMedium)
        Text("Udskiftningsintervaller (dage)")
        edited.forEachIndexed { index, part ->
            var value by remember(part.intervalDays) { mutableStateOf(part.intervalDays.toString()) }
            OutlinedTextField(
                value = value,
                onValueChange = { input ->
                    value = input.filter(Char::isDigit)
                    val days = value.toIntOrNull()
                    if (days != null && days > 0) {
                        edited = edited.toMutableList().also {
                            it[index] = it[index].copy(intervalDays = days)
                        }
                    }
                },
                label = { Text(part.name) },
                suffix = { Text("dage") },
                singleLine = true
            )
        }
        Button(onClick = { onSave(edited); onBack() }, modifier = Modifier.fillMaxWidth()) {
            Text("Gem")
        }
        TextButton(onClick = onBack) { Text("Tilbage") }
        Text(
            "Bemærk: Denne startversion gemmer endnu ikke data permanent og er ikke forbundet til Google Kalender.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
