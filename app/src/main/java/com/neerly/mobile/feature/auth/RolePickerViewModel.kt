package com.neerly.mobile.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neerly.mobile.data.api.NeerlyApi
import com.neerly.mobile.data.dto.VendorGlance
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Loads the shop card's name and waiting count; the picker works the same without it. */
@HiltViewModel
class RolePickerViewModel @Inject constructor(private val api: NeerlyApi) : ViewModel() {
    private val _shop = MutableStateFlow<VendorGlance?>(null)
    val shop: StateFlow<VendorGlance?> = _shop.asStateFlow()

    private var loaded = false

    fun load(isOwner: Boolean) {
        if (!isOwner || loaded) return
        loaded = true
        viewModelScope.launch { _shop.value = runCatching { api.vendorGlance() }.getOrNull() }
    }
}
