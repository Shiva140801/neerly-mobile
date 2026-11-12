package com.neerly.mobile.feature.driver

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neerly.mobile.R
import com.neerly.mobile.core.util.userMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

private val IST: ZoneId = ZoneId.of("Asia/Kolkata")

/** One day block on "Past drops": the header uses the server's day totals when it has them. */
data class PastDayGroup(val date: String, val drops: Int, val notDelivered: Int, val earned: BigDecimal, val rows: List<PastDrop>)

/** Rows (newest first) into day blocks, totals from [days] (same as the Money tab) or, missing that, the rows. */
fun groupPastDrops(rows: List<PastDrop>, days: Map<String, PastDay>): List<PastDayGroup> =
    rows.groupBy { it.day }.map { (date, list) ->
        val d = days[date]
        PastDayGroup(date,
            drops = d?.drops ?: list.count { it.outcome == "DELIVERED" },
            notDelivered = d?.notDelivered ?: list.count { it.outcome != "DELIVERED" },
            earned = d?.earned ?: list.fold(BigDecimal.ZERO) { a, r -> a + r.yourPay },
            rows = list)
    }

/** "Today", "Yesterday" or null (then the screen writes the date). */
fun dayWord(date: String, today: LocalDate = LocalDate.now(IST)): Int? = when (runCatching { LocalDate.parse(date) }.getOrNull()) {
    today -> R.string.drv_past_today
    today.minusDays(1) -> R.string.drv_yesterday
    else -> null
}

/**
 * DRoute's finished drops, oldest first: the first and last are shown, the run between
 * folds into "+ 7 more done between 7:20 and 9:30" until tapped. Three or fewer show all.
 */
sealed interface DoneLine {
    data class Row(val drop: PastDrop) : DoneLine
    data class Folded(val count: Int, val fromIso: String, val toIso: String) : DoneLine
}

fun foldDone(oldestFirst: List<PastDrop>, expanded: Boolean): List<DoneLine> {
    if (expanded || oldestFirst.size <= 3) return oldestFirst.map { DoneLine.Row(it) }
    val middle = oldestFirst.subList(1, oldestFirst.size - 1)
    return listOf(DoneLine.Row(oldestFirst.first()), DoneLine.Folded(middle.size, middle.first().endedAt, middle.last().endedAt),
        DoneLine.Row(oldestFirst.last()))
}

// ---------------------------------------------------------------- "Past drops" list

data class PastDropsState(
    val loading: Boolean = true,
    val rows: List<PastDrop> = emptyList(),
    val days: Map<String, PastDay> = emptyMap(),
    /** ALL / DELIVERED / NOT_DELIVERED. */
    val filter: String = "ALL",
    /** Opened from a day (Money tab / DOff): only that day, until "Show all days". */
    val onlyDay: String? = null,
    val page: Int = 0,
    val hasMore: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null
) {
    val groups: List<PastDayGroup> get() = groupPastDrops(rows, days)
}

@HiltViewModel
class DriverPastDropsViewModel @Inject constructor(
    private val api: DriverHistoryApi,
    private val strings: com.neerly.mobile.core.util.Strings,
    saved: SavedStateHandle
) : ViewModel() {
    private val _state = MutableStateFlow(PastDropsState(onlyDay = saved.get<String>("date")?.takeIf { it.isNotBlank() && it != "all" }))
    val state = _state.asStateFlow()
    private var job: Job? = null

    init { reload(); loadDays() }

    fun setFilter(f: String) { if (f != _state.value.filter) { _state.value = _state.value.copy(filter = f); reload() } }
    fun showAllDays() { _state.value = _state.value.copy(onlyDay = null); reload() }

    private fun loadDays() = viewModelScope.launch {
        runCatching { api.days(weeks = 12) }.onSuccess { d -> _state.value = _state.value.copy(days = d.associateBy { it.date }) }
    }

    fun reload() {
        job?.cancel()
        _state.value = _state.value.copy(loading = true, rows = emptyList(), page = 0, hasMore = false, error = null)
        job = viewModelScope.launch { fetch(0) }
    }

    /** Infinite scroll: the list asks for the next page as its end comes into view. */
    fun loadMore() {
        val s = _state.value
        if (!s.hasMore || s.loadingMore || s.loading) return
        _state.value = s.copy(loadingMore = true)
        job = viewModelScope.launch { fetch(s.page + 1) }
    }

    private suspend fun fetch(page: Int) {
        val s = _state.value
        runCatching { api.history(status = s.filter.takeIf { it != "ALL" }, from = s.onlyDay, to = s.onlyDay, page = page, size = PAGE) }
            .onSuccess { p ->
                _state.value = _state.value.copy(loading = false, loadingMore = false, page = page, hasMore = p.hasMore,
                    rows = if (page == 0) p.items else (_state.value.rows + p.items).distinctBy { it.orderId })
            }
            .onFailure {
                _state.value = _state.value.copy(loading = false, loadingMore = false,
                    error = it.userMessage(context = "driver history", fallback = strings.get(R.string.drv_past_err)))
            }
    }

    companion object { const val PAGE = 20 }
}

// ---------------------------------------------------------------- one past drop

data class PastDropDetailState(val loading: Boolean = true, val detail: PastDropDetail? = null, val error: String? = null)

@HiltViewModel
class DriverPastDropViewModel @Inject constructor(
    private val api: DriverHistoryApi,
    private val strings: com.neerly.mobile.core.util.Strings,
    saved: SavedStateHandle
) : ViewModel() {
    private val orderId: String = checkNotNull(saved["orderId"])
    private val _state = MutableStateFlow(PastDropDetailState())
    val state = _state.asStateFlow()

    init { load() }

    fun load() {
        _state.value = PastDropDetailState()
        viewModelScope.launch {
            runCatching { api.detail(orderId) }
                .onSuccess { _state.value = PastDropDetailState(loading = false, detail = it) }
                .onFailure { _state.value = PastDropDetailState(loading = false,
                    error = it.userMessage(context = "driver past drop", fallback = strings.get(R.string.drv_pd_err))) }
        }
    }
}

// ---------------------------------------------------------------- Round tab: today's done

@HiltViewModel
class DriverTodayDoneViewModel @Inject constructor(private val api: DriverHistoryApi) : ViewModel() {
    /** Today's finished drops, oldest first (DRoute reads top to bottom through the day). */
    private val _done = MutableStateFlow<List<PastDrop>>(emptyList())
    val done = _done.asStateFlow()

    fun load() = viewModelScope.launch {
        val today = LocalDate.now(IST).toString()
        runCatching { api.history(from = today, to = today, size = 50) }.onSuccess { _done.value = it.items.reversed() }
    }
}

// ---------------------------------------------------------------- delivery radius

data class GeofenceState(val status: DriverGeofence? = null, val asking: Boolean = false, val error: String? = null) {
    /** Unknown (not loaded yet / the call failed) never blocks — the server still checks. */
    val blocked: Boolean get() = status?.inside == false
}

/**
 * The drop / hand-over screens' "how far from the door" line, re-read every few seconds,
 * and the "customer is somewhere else?" request to the shop. The server is the one that
 * refuses — this only keeps the buttons honest.
 */
@HiltViewModel
class DriverGeofenceViewModel @Inject constructor(
    private val api: DriverHistoryApi,
    private val strings: com.neerly.mobile.core.util.Strings
) : ViewModel() {
    private val _state = MutableStateFlow(GeofenceState())
    val state = _state.asStateFlow()
    private var watching: String? = null
    private var poll: Job? = null

    fun watch(orderId: String) {
        if (watching == orderId && poll?.isActive == true) return
        watching = orderId
        poll?.cancel()
        _state.value = GeofenceState()
        poll = viewModelScope.launch {
            while (isActive) {
                runCatching { api.geofence(orderId) }.onSuccess { _state.value = _state.value.copy(status = it) }
                delay(if (_state.value.status?.overrideStatus == "PENDING") 4_000 else 8_000)
            }
        }
    }

    fun askShop(orderId: String, reason: String) {
        if (reason.isBlank() || _state.value.asking) return
        _state.value = _state.value.copy(asking = true, error = null)
        viewModelScope.launch {
            runCatching { api.askShop(orderId, mapOf("reason" to reason.trim())) }
                .onSuccess { _state.value = _state.value.copy(asking = false, status = it) }
                .onFailure { _state.value = _state.value.copy(asking = false,
                    error = it.userMessage(context = "geofence override", fallback = strings.get(R.string.drv_err_try_again))) }
        }
    }

    override fun onCleared() { poll?.cancel() }
}

/** "350 m" / "1.2 km". */
fun distanceText(m: Int): String = if (m < 1000) "$m m" else "%.1f km".format(java.util.Locale.ENGLISH, m / 1000.0)
