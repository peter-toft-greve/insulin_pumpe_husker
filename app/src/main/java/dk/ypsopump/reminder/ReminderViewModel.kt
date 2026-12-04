package dk.ypsopump.reminder

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReminderViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val repository = ReminderRepository(application)

    /** Null indtil de gemte data er indlæst. */
    val state: StateFlow<AppState?> = repository.state
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * Starter nedtællingen forfra for [part], som om den blev skiftet for [daysAgo] dage siden
     * (0 = nu), og skriver en kalendernote på den dag, hvis der er valgt en kalender.
     */
    suspend fun markChanged(part: PartState, calendar: SelectedCalendar?, daysAgo: Int): ChangeResult =
        withContext(Dispatchers.IO) {
            val changedAt = changedAt(daysAgo)
            repository.setLastChanged(part.type, changedAt)
            val updated = part.copy(lastChanged = changedAt)
            val note = calendar?.let { CalendarWriter.insertChangeNote(app, it.id, updated) }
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
        }
    }

    /** Rettelser fra Indstillinger skrives ikke i kalenderen; de er ikke nye skift. */
    fun saveSettings(
        intervals: Map<PartType, Int>,
        calendar: SelectedCalendar?,
        lastChanged: Map<PartType, Instant>
    ) {
        viewModelScope.launch { repository.saveSettings(intervals, calendar, lastChanged) }
    }
}
