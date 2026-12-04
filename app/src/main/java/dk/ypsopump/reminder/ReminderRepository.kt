package dk.ypsopump.reminder

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "ypsopump")

/** Gemmer skiftetidspunkter, intervaller og den valgte kalender på telefonen. */
class ReminderRepository(private val context: Context) {

    private fun lastChangedKey(type: PartType) = longPreferencesKey("last_changed_${type.id}")
    private fun intervalKey(type: PartType) = intPreferencesKey("interval_days_${type.id}")
    private val calendarIdKey = longPreferencesKey("calendar_id")
    private val calendarLabelKey = stringPreferencesKey("calendar_label")
    private val reminderEnabledKey = booleanPreferencesKey("reminder_enabled")
    private val reminderMinuteKey = intPreferencesKey("reminder_minute")

    val state: Flow<AppState> = context.dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { prefs ->
            AppState(
                parts = PartType.entries.map { type ->
                    PartState(
                        type = type,
                        intervalDays = prefs[intervalKey(type)] ?: type.defaultIntervalDays,
                        lastChanged = prefs[lastChangedKey(type)]?.let(Instant::ofEpochMilli)
                    )
                },
                calendar = prefs[calendarIdKey]?.let { id ->
                    SelectedCalendar(id, prefs[calendarLabelKey].orEmpty())
                },
                reminder = ReminderSettings(
                    enabled = prefs[reminderEnabledKey] ?: false,
                    minuteOfDay = prefs[reminderMinuteKey] ?: DEFAULT_REMINDER_MINUTE
                )
            )
        }

    suspend fun setLastChanged(type: PartType, instant: Instant?) {
        context.dataStore.edit { prefs ->
            if (instant == null) {
                prefs.remove(lastChangedKey(type))
            } else {
                prefs[lastChangedKey(type)] = instant.toEpochMilli()
            }
        }
    }

    /**
     * Gemmer Indstillinger i én omgang. [lastChanged] indeholder kun de dele, hvor
     * "Til næste skift" er flyttet med +/−.
     */
    suspend fun saveSettings(
        intervals: Map<PartType, Int>,
        calendar: SelectedCalendar?,
        lastChanged: Map<PartType, Instant>,
        reminder: ReminderSettings
    ) {
        context.dataStore.edit { prefs ->
            prefs[reminderEnabledKey] = reminder.enabled
            prefs[reminderMinuteKey] = reminder.minuteOfDay
            intervals.forEach { (type, days) -> prefs[intervalKey(type)] = days }
            lastChanged.forEach { (type, instant) -> prefs[lastChangedKey(type)] = instant.toEpochMilli() }
            if (calendar == null) {
                prefs.remove(calendarIdKey)
                prefs.remove(calendarLabelKey)
            } else {
                prefs[calendarIdKey] = calendar.id
                prefs[calendarLabelKey] = calendar.label
            }
        }
    }
}
