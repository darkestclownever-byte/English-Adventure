package com.ultrahacker.englishadventure.ui.screens.profilesetup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.AvatarDef
import com.ultrahacker.englishadventure.data.repo.RepoResult
import com.ultrahacker.englishadventure.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** One editable onboarding draft + save pipeline state. */
data class ProfileSetupUiState(
    val avatars: List<AvatarDef> = emptyList(),
    val name: String = "",
    val avatarId: String = "fox",
    val gradeLevel: Int = 3,
    val saving: Boolean = false,
    val nameError: Boolean = false,
    val saveError: String? = null,
    val saved: Boolean = false,
)

/**
 * Collects chosen name / avatar / grade and persists the profile via the
 * transactional ensureProfile, then patches the selected grade.
 */
class ProfileSetupViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(ProfileSetupUiState(avatars = container.contentRepository.avatars()))
    val state: StateFlow<ProfileSetupUiState> = _state.asStateFlow()

    fun onNameChange(raw: String) {
        if (_state.value.saving) return
        // Hard cap of 20 characters; emoji-safe truncation by code unit is fine here.
        val trimmed = raw.take(MAX_NAME_CHARS)
        _state.value = _state.value.copy(name = trimmed, nameError = false)
    }

    fun onAvatarPick(avatarId: String) {
        if (_state.value.saving) return
        _state.value = _state.value.copy(avatarId = avatarId)
    }

    fun onGradePick(grade: Int) {
        if (_state.value.saving) return
        _state.value = _state.value.copy(gradeLevel = grade.coerceIn(MIN_GRADE, MAX_GRADE))
    }

    fun save(lang: Lang) {
        val current = _state.value
        if (current.saving || current.saved) return
        if (current.name.isBlank()) {
            _state.value = current.copy(nameError = true)
            return
        }
        val user = container.authRepository.authState.value ?: run {
            _state.value = current.copy(saveError = "signed_out")
            return
        }
        _state.value = current.copy(saving = true, saveError = null)
        viewModelScope.launch {
            val ensured = container.profileRepository.ensureProfile(user, current.name.trim(), current.avatarId, lang)
            when (ensured) {
                is RepoResult.Success -> {
                    // Grade selection is cosmetic-on-top; never blocks onboarding.
                    runCatching {
                        container.profileRepository.updateBasics(
                            uid = user.uid,
                            gradeLevel = current.gradeLevel,
                        )
                    }.onFailure { e -> android.util.Log.e("ProfileSetupVM", "updateBasics failed", e) }
                    _state.value = _state.value.copy(saving = false, saved = true)
                }
                is RepoResult.Error -> {
                    // Log the detailed error for debugging
                    android.util.Log.e("ProfileSetupVM", "ensureProfile error: ${ensured.cause}")
                    _state.value = _state.value.copy(saving = false, saveError = ensured.cause)
                }
            }
        }
    }

    companion object {
        const val MAX_NAME_CHARS = 20
        const val MIN_GRADE = 3
        const val MAX_GRADE = 5
    }
}
