package dk.ypsopump.reminder

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReminderViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val repository = ReminderRepository(application)

    /** Null indtil de gemte data er indlæst. */
    val state: StateFlow<AppState?> = repository.state
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        // Planlæg påmindelsen igen, hver gang appen åbnes, hvis Android har glemt alarmen
        // (fx efter at appen er tvunget til at stoppe).
        viewModelScope.launch(Dispatchers.IO) {
            Reminders.schedule(app, repository.state.first().reminder)
        }
    }

    /**
     * Starter nedtællingen forfra for [part], som om den blev skiftet for [daysAgo] dage siden
     * (0 = nu), og skriver en kalendernote på den dag, hvis der er valgt en kalender.
     */
    suspend fun markChanged(part: PartState, calendar: SelectedCalendar?, daysAgo: Int): ChangeResult =
        withContext(Dispatchers.IO) {
            val changedAt = changedAt(daysAgo)
            repository.setLastChanged(part.type, changedAt)
            val updated = part.copy(lastChanged = changedAt)
            refreshReminder()
            val minutes = repository.state.first().noteMinutes
            val note = calendar?.let { CalendarWriter.insertChangeNote(app, it.id, updated, minutes) }
            ChangeResult(
                part = updated,
                previous = part.lastChanged,
                calendarEventId = (note as? NoteResult.Written)?.eventId,
                calendarName = (note as? NoteResult.Written)?.calendarName,
                calendarHidden = (note as? NoteResult.Written)?.hidden == true,
                calendarError = (note as? NoteResult.Failed)?.reason
            )
        }

    fun undo(result: ChangeResult) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setLastChanged(result.part.type, result.previous)
            result.calendarEventId?.let { CalendarWriter.deleteEvent(app, it) }
            refreshReminder()
        }
    }

    /** Delenes rettelser fra Indstillinger. De skrives ikke i kalenderen; de er ikke nye skift. */
    fun saveSettings(intervals: Map<PartType, Int>, lastChanged: Map<PartType, Instant>) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveSettings(intervals, lastChanged)
            refreshReminder()
        }
    }

    // Kalender, notens varighed og påmindelse gemmes, så snart de vælges, og huskes derefter.
    // Bestillingsinfo gemmes med sin egen »Gem« (eller »Husk« på bestillingssiden).

    fun saveCalendar(calendar: SelectedCalendar?) {
        viewModelScope.launch(Dispatchers.IO) { repository.setCalendar(calendar) }
    }

    fun saveNoteMinutes(minutes: Int) {
        viewModelScope.launch(Dispatchers.IO) { repository.setNoteMinutes(minutes) }
    }

    fun saveMaxAndroidVersion(version: Int?) {
        viewModelScope.launch(Dispatchers.IO) { repository.setMaxAndroidVersion(version) }
    }

    fun saveOrderInfo(info: OrderInfo) {
        viewModelScope.launch(Dispatchers.IO) { repository.setOrderInfo(info) }
    }

    fun saveReminder(reminder: ReminderSettings) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setReminder(reminder)
            Reminders.schedule(app, reminder)
        }
    }

    /** Fjerner eller opdaterer en påmindelse, der står i notifikationerne, når skift er registreret. */
    private suspend fun refreshReminder() {
        val now = Instant.now()
        Reminders.refresh(app, partsToRemind(repository.state.first().parts, now), now)
    }
}
