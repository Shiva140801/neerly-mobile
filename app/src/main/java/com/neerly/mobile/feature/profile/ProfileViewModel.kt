package com.neerly.mobile.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neerly.mobile.data.api.NeerlyApi
import com.neerly.mobile.data.auth.AuthRepository
import com.neerly.mobile.data.dto.UserSummary
import com.neerly.mobile.data.repo.CustomerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProfileUiState(
    val loading: Boolean = true,
    val user: UserSummary? = null,
    val stats: com.neerly.mobile.data.dto.ProfileStats? = null,
    val wallet: java.math.BigDecimal? = null,
    val error: String? = null,
    val grantedRoles: List<String> = emptyList(),
    /** "Home, Parents' place, Work" — the row value on board Profile. */
    val addressLabels: List<String> = emptyList(),
    /** Row values on the redesigned Profile ("None pending", "2 open"); null when unknown. */
    val pendingRefunds: Int? = null,
    val openRequests: Int? = null
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val repo: CustomerRepository,
    private val auth: AuthRepository,
    private val api: NeerlyApi
) : ViewModel() {

    private val _state = MutableStateFlow(ProfileUiState())
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    init { load() }

    fun load() {
        _state.value = _state.value.copy(loading = true, error = null, grantedRoles = auth.getGrantedRoles())
        viewModelScope.launch {
            runCatching { repo.me() }
                .onSuccess { _state.value = _state.value.copy(loading = false, user = it, grantedRoles = auth.getGrantedRoles(),
                    stats = runCatching { api.profileStats() }.getOrNull(),
                    wallet = runCatching { repo.wallet().availableAmount }.getOrNull(),
                    addressLabels = runCatching { repo.addresses() }.getOrNull().orEmpty().map { it.label },
                    pendingRefunds = runCatching { api.myRefunds().content.count { it.status in PENDING_REFUND } }.getOrNull(),
                    openRequests = runCatching { api.myComplaints().count { it.status !in CLOSED_COMPLAINT } }.getOrNull()) }
                .onFailure { _state.value = _state.value.copy(loading = false, error = it.message) }
        }
    }

    private companion object {
        val PENDING_REFUND = setOf("REQUESTED", "APPROVED", "PROCESSING")
        val CLOSED_COMPLAINT = setOf("CLOSED", "WITHDRAWN", "RESOLVED")
    }

    fun updateLanguage(code: String) {
        viewModelScope.launch {
            runCatching {
                api.updateProfile(com.neerly.mobile.data.dto.UpdateProfileRequest(preferredLanguage = code))
            }.onSuccess { _state.value = _state.value.copy(user = it) }
        }
    }

    fun deleteAccount(onDone: () -> Unit) {
        viewModelScope.launch {
            runCatching { repo.deleteAccount() }
                .onSuccess { auth.logout(); onDone() }
                .onFailure { _state.value = _state.value.copy(error = it.message) }
        }
    }

    fun logout(onDone: () -> Unit) {
        viewModelScope.launch {
            auth.logout()
            onDone()
        }
    }
}
