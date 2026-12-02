package dk.ypsopump.reminder

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReminderViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val repository = ReminderRepository(application)

    /** Null until the stored data has been loaded. */
    val state: StateFlow<AppState?> = repository.state
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * Restarts the countdown for [part] as if it was replaced [daysAgo] days ago (0 = now)
     * and writes a calendar note on that day if a calendar is chosen.
     */
    suspend fun markChanged(part: PartState, calendar: SelectedCalendar?, daysAgo: Int): ChangeResult =
        withContext(Dispatchers.IO) {
            val changedAt = changedAt(daysAgo)
            repository.setLastChanged(part.type, changedAt)
            val updated = part.copy(lastChanged = changedAt)
            val eventId = calendar?.let { CalendarWriter.insertChangeNote(app, it.id, updated) }
            ChangeResult(
                part = updated,
                previous = part.lastChanged,
                calendarEventId = eventId,
                calendarFailed = calendar != null && eventId == null
            )
        }

    fun undo(result: ChangeResult) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setLastChanged(result.part.type, result.previous)
            result.calendarEventId?.let { CalendarWriter.deleteEvent(app, it) }
        }
    }

    fun saveSettings(intervals: Map<PartType, Int>, calendar: SelectedCalendar?) {
        viewModelScope.launch { repository.saveSettings(intervals, calendar) }
    }
}
