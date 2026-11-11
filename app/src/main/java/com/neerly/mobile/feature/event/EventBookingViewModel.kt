package com.neerly.mobile.feature.event

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neerly.mobile.R
import com.neerly.mobile.core.util.userMessage
import com.neerly.mobile.data.dto.AddressResponse
import com.neerly.mobile.data.dto.OpenEventRequest
import com.neerly.mobile.data.repo.CustomerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject

/** Board EventBooking's chips; the server keeps the code. */
enum class EventKind(val code: String, val label: Int) {
    Wedding("WEDDING", R.string.cust_ev_kind_wedding),
    Puja("PUJA", R.string.cust_ev_kind_puja),
    Office("OFFICE", R.string.cust_ev_kind_office),
    Other("OTHER", R.string.cust_ev_kind_other)
}

data class EventBookingUiState(
    val loading: Boolean = true,
    val kind: EventKind = EventKind.Wedding,
    val date: LocalDate = LocalDate.now(IST).plusDays(7),
    val arriveBy: LocalTime = LocalTime.of(7, 0),
    val guests: Int = 100,
    val venue: String = "",
    val addresses: List<AddressResponse> = emptyList(),
    val address: AddressResponse? = null,
    val submitting: Boolean = false,
    val error: String? = null
) {
    companion object { val IST: ZoneId = ZoneId.of("Asia/Kolkata") }
}

/**
 * Board EventBooking — one page: what kind of event, when to arrive, how many guests (the
 * jars follow), where. "Ask shops for a price" sends it to nearby shops in turn; no shop is
 * picked here (the old 5-step wizard made the customer choose one shop first).
 */
@HiltViewModel
class EventBookingViewModel @Inject constructor(
    private val repo: CustomerRepository,
    private val strings: com.neerly.mobile.core.util.Strings
) : ViewModel() {

    private val _state = MutableStateFlow(EventBookingUiState())
    val state: StateFlow<EventBookingUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            runCatching { repo.addresses() }
                .onSuccess { a -> _state.value = _state.value.copy(loading = false, addresses = a,
                    address = a.firstOrNull { it.isPrimary } ?: a.firstOrNull()) }
                .onFailure { _state.value = _state.value.copy(loading = false,
                    error = it.userMessage("event addresses", R.string.cust_ev_load_failed, strings)) }
        }
    }

    fun kind(k: EventKind) { _state.value = _state.value.copy(kind = k) }
    fun date(d: LocalDate) { _state.value = _state.value.copy(date = d, error = null) }
    fun arriveBy(t: LocalTime) { _state.value = _state.value.copy(arriveBy = t, error = null) }
    fun guests(n: Int) { _state.value = _state.value.copy(guests = n.coerceIn(MIN_GUESTS, MAX_GUESTS)) }
    fun venue(v: String) { _state.value = _state.value.copy(venue = v.take(200)) }
    fun address(a: AddressResponse) { _state.value = _state.value.copy(address = a) }

    fun submit(guestsPerJar: Int, onCreated: (String) -> Unit) {
        val s = _state.value
        val addr = s.address ?: return
        if (s.submitting) return
        _state.value = s.copy(submitting = true, error = null)
        viewModelScope.launch {
            runCatching {
                repo.requestEventQuote(OpenEventRequest(
                    addressId = addr.id, eventType = s.kind.code,
                    eventStart = s.date.atTime(s.arriveBy).atZone(EventBookingUiState.IST).toInstant().toString(),
                    expectedGuests = s.guests, jars = suggestedJars(s.guests, guestsPerJar),
                    venue = s.venue.trim().ifBlank { null }))
            }.onSuccess { _state.value = _state.value.copy(submitting = false); onCreated(it.id) }
             .onFailure { _state.value = _state.value.copy(submitting = false,
                 error = it.userMessage("event request", R.string.cust_ev_send_failed, strings)) }
        }
    }

    companion object {
        const val MIN_GUESTS = 10
        const val MAX_GUESTS = 5000
        const val GUEST_STEP = 10
        /** "We suggest about 1 jar per 15 people", rounded up. */
        fun suggestedJars(guests: Int, perJar: Int): Int = ((guests + perJar - 1) / perJar.coerceAtLeast(1)).coerceAtLeast(1)
    }
}
