package com.ultrahacker.englishadventure.ui.screens.shop

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.data.model.ShopItemDef
import com.ultrahacker.englishadventure.data.model.UserProfile
import com.ultrahacker.englishadventure.data.repo.RepoResult
import com.ultrahacker.englishadventure.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

data class ShopUiState(
    val loading: Boolean = true,
    val profile: UserProfile? = null,
    /** itemId -> owned quantity. */
    val inventory: Map<String, Int> = emptyMap(),
)

class ShopViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(ShopUiState())
    val state: StateFlow<ShopUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val uid = container.authRepository.authState.value?.uid
            if (uid == null) {
                _state.value = _state.value.copy(loading = false)
                return@launch
            }
            container.profileRepository.observeProfile(uid)
                .catch { emit(null) }
                .collect { profile ->
                    _state.value = _state.value.copy(loading = false, profile = profile)
                }
        }
        viewModelScope.launch {
            val uid = container.authRepository.authState.value?.uid ?: return@launch
            container.shopRepository.observeInventory(uid)
                .catch { emit(emptyMap<String, Int>()) }
                .collect { inventory ->
                    _state.value = _state.value.copy(inventory = inventory)
                }
        }
    }

    fun defs(): List<ShopItemDef> =
        try {
            container.shopRepository.defs()
        } catch (_: Throwable) {
            emptyList()
        }

    /**
     * Attempts a purchase; [onResult] receives null on success or a coarse
     * error cause ("not_enough_stars" etc.) for friendly UI handling.
     */
    fun buy(item: ShopItemDef, onResult: (cause: String?) -> Unit) {
        val uid = container.authRepository.authState.value?.uid ?: return
        viewModelScope.launch {
            val result = try {
                container.shopRepository.purchase(uid, item)
            } catch (_: Throwable) {
                RepoResult.error("purchase_failed")
            }
            when (result) {
                is RepoResult.Success -> onResult(null)
                is RepoResult.Error -> onResult(result.cause)
            }
        }
    }
}
