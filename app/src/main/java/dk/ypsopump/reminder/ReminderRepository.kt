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
    private val noteMinutesKey = intPreferencesKey("calendar_note_minutes")
    private val maxAndroidVersionKey = intPreferencesKey("max_android_version")

    // Bestillingsinfo: oplysningerne, der udfyldes i bestillingsformularen.
    private val orderUrlKey = stringPreferencesKey("order_url")
    private val orderRegionKey = stringPreferencesKey("order_region")
    private val orderFirstNameKey = stringPreferencesKey("order_first_name")
    private val orderLastNameKey = stringPreferencesKey("order_last_name")
    private val orderEmailKey = stringPreferencesKey("order_email")
    private val orderPhoneKey = stringPreferencesKey("order_phone")
    private val orderBirthDateKey = stringPreferencesKey("order_birth_date")
    private val orderAddress1Key = stringPreferencesKey("order_address_1")
    private val orderAddress2Key = stringPreferencesKey("order_address_2")
    private val orderPostalCodeKey = stringPreferencesKey("order_postal_code")
    private val orderCityKey = stringPreferencesKey("order_city")
    private val orderHospitalKey = stringPreferencesKey("order_hospital")
    // Varerne som encodeOrderItems. Mangler nøglen, bruges standardvarerne; tom = ingen varer.
    private val orderItemsKey = stringPreferencesKey("order_items")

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
                ),
                noteMinutes = noteMinutesOrDefault(prefs[noteMinutesKey]),
                maxAndroidVersion = prefs[maxAndroidVersionKey]
                    ?.takeIf { it in MIN_ANDROID_VERSION..MAX_ANDROID_VERSION_CHOICE },
                order = OrderInfo(
                    url = prefs[orderUrlKey]?.takeIf(::isValidOrderUrl) ?: DEFAULT_ORDER_URL,
                    region = Region.fromFormValue(prefs[orderRegionKey]),
                    firstName = prefs[orderFirstNameKey].orEmpty(),
                    lastName = prefs[orderLastNameKey].orEmpty(),
                    email = prefs[orderEmailKey].orEmpty(),
                    phone = prefs[orderPhoneKey].orEmpty(),
                    birthDate = prefs[orderBirthDateKey].orEmpty(),
                    address1 = prefs[orderAddress1Key].orEmpty(),
                    address2 = prefs[orderAddress2Key].orEmpty(),
                    postalCode = prefs[orderPostalCodeKey].orEmpty(),
                    city = prefs[orderCityKey].orEmpty(),
                    hospital = prefs[orderHospitalKey].orEmpty(),
                    items = prefs[orderItemsKey]?.let(::decodeOrderItems) ?: DEFAULT_ORDER_ITEMS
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
     * Gemmer delenes rettelser fra Indstillinger, når der trykkes "Gem". [lastChanged] indeholder
     * kun de dele, hvor "Til næste skift" er flyttet med +/−.
     */
    suspend fun saveSettings(intervals: Map<PartType, Int>, lastChanged: Map<PartType, Instant>) {
        context.dataStore.edit { prefs ->
            intervals.forEach { (type, days) -> prefs[intervalKey(type)] = days }
            lastChanged.forEach { (type, instant) -> prefs[lastChangedKey(type)] = instant.toEpochMilli() }
        }
    }

    /** Den valgte kalender gemmes med det samme, så valget huskes. Null = skriv ikke i kalender. */
    suspend fun setCalendar(calendar: SelectedCalendar?) {
        context.dataStore.edit { prefs ->
            if (calendar == null) {
                prefs.remove(calendarIdKey)
                prefs.remove(calendarLabelKey)
            } else {
                prefs[calendarIdKey] = calendar.id
                prefs[calendarLabelKey] = calendar.label
            }
        }
    }

    suspend fun setNoteMinutes(minutes: Int) {
        context.dataStore.edit { prefs -> prefs[noteMinutesKey] = noteMinutesOrDefault(minutes) }
    }

    suspend fun setReminder(reminder: ReminderSettings) {
        context.dataStore.edit { prefs ->
            prefs[reminderEnabledKey] = reminder.enabled
            prefs[reminderMinuteKey] = reminder.minuteOfDay
        }
    }

    /** Den højeste Android-version, YpsoPump-appen understøtter. Null = ikke valgt. */
    suspend fun setMaxAndroidVersion(version: Int?) {
        context.dataStore.edit { prefs ->
            if (version == null) {
                prefs.remove(maxAndroidVersionKey)
            } else {
                prefs[maxAndroidVersionKey] = version
            }
        }
    }

    /** Bestillingsinfo gemmes, når der trykkes »Gem« i Bestillingsinfo eller »Husk« på bestillingssiden. */
    suspend fun setOrderInfo(info: OrderInfo) {
        val order = info.trimmed()
        context.dataStore.edit { prefs ->
            prefs[orderUrlKey] = order.url
            prefs[orderRegionKey] = order.region?.formValue.orEmpty()
            prefs[orderFirstNameKey] = order.firstName
            prefs[orderLastNameKey] = order.lastName
            prefs[orderEmailKey] = order.email
            prefs[orderPhoneKey] = order.phone
            prefs[orderBirthDateKey] = order.birthDate
            prefs[orderAddress1Key] = order.address1
            prefs[orderAddress2Key] = order.address2
            prefs[orderPostalCodeKey] = order.postalCode
            prefs[orderCityKey] = order.city
            prefs[orderHospitalKey] = order.hospital
            prefs[orderItemsKey] = encodeOrderItems(order.items)
        }
    }
}
