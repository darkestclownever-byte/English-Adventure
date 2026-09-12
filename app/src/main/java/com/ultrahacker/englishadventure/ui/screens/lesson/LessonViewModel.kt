package com.ultrahacker.englishadventure.ui.screens.lesson

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.util.UiState
import com.ultrahacker.englishadventure.data.model.LessonSpec
import com.ultrahacker.englishadventure.di.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Loads the [LessonSpec] for the teach cards and fires the `lesson_started`
 * analytics event exactly once per session.
 */
class LessonViewModel(private val container: AppContainer, lessonId: String) : ViewModel() {

    private val _state = MutableStateFlow<UiState<LessonSpec>>(UiState.Loading)
    val state: StateFlow<UiState<LessonSpec>> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val lesson = try {
                withContext(Dispatchers.Default) { container.contentRepository.lesson(lessonId) }
            } catch (_: Throwable) {
                null
            }
            _state.value = if (lesson == null || lesson.questions.isEmpty()) {
                UiState.Error(LOAD_ERROR)
            } else {
                runCatching { container.analyticsTracker.logLessonStarted(lesson.id) }
                UiState.Success(lesson)
            }
        }
    }

    companion object {
        const val LOAD_ERROR = "lesson_not_found"
    }
}
