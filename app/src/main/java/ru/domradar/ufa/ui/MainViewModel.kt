package ru.domradar.ufa.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.domradar.ufa.data.Complex
import ru.domradar.ufa.data.FeedRepository
import ru.domradar.ufa.data.RefreshResult
import ru.domradar.ufa.data.builtDate
import ru.domradar.ufa.data.dueMonth
import ru.domradar.ufa.data.hasMax
import ru.domradar.ufa.data.isRecentlyBuilt
import ru.domradar.ufa.data.isRelevant
import ru.domradar.ufa.data.isSoon
import ru.domradar.ufa.data.lastBuiltQuarter
import ru.domradar.ufa.sync.Notifier
import java.time.LocalDate

enum class Filter(val title: String) {
    ALL("Все"), SOON("Скоро сдача"), BUILT("Сданы недавно"), WITH_MAX("Чат в MAX")
}

data class UiState(
    val items: List<Complex> = emptyList(),
    val counts: Map<Filter, Int> = emptyMap(),
    val updatedAt: String? = null,
    val loaded: Boolean = false,
    val filter: Filter = Filter.ALL,
    val query: String = "",
    val refreshing: Boolean = false,
    val message: String? = null,
    /** Вкладки: «Чат в MAX» появляется сама, когда чаты есть хотя бы у [MIN_MAX_CHATS] ЖК из списка. */
    val filters: List<Filter> = Filter.entries - Filter.WITH_MAX,
)

/** Пока чатов в MAX единицы, отдельная вкладка для них не нужна. */
const val MIN_MAX_CHATS = 5

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = FeedRepository.get(app)
    private val controls = MutableStateFlow(UiState())

    val state: StateFlow<UiState> = combine(repo.feed, controls) { feed, c ->
        val today = LocalDate.now()
        // В приложении только ЖК, где дом сдадут в ближайшие 2 недели (или уже сдают), либо сдали в этом или прошлом году.
        val all = feed?.complexes.orEmpty().filter { it.isRelevant(today) }
        fun match(f: Filter, cx: Complex) = when (f) {
            Filter.ALL -> true
            Filter.SOON -> cx.isSoon(today)
            Filter.BUILT -> cx.isRecentlyBuilt(today) && !cx.isSoon(today)
            Filter.WITH_MAX -> cx.hasMax
        }
        val withMax = all.count { it.hasMax }
        val active = if (c.filter == Filter.WITH_MAX && withMax < MIN_MAX_CHATS) Filter.ALL else c.filter
        val filtered = all
            .filter { match(active, it) }
            .filter { cx ->
                c.query.isBlank() || (listOfNotNull(cx.name, cx.developer, cx.address, cx.district, cx.microdistrict) + cx.altNames)
                    .any { it.contains(c.query.trim(), ignoreCase = true) }
            }
            // Сначала те, что сдаются сейчас (по сроку), потом сданные — свежие выше.
            .sortedWith(
                compareByDescending<Complex> { it.isSoon(today) }
                    .thenBy(nullsLast()) { if (it.isSoon(today)) it.dueMonth else null }
                    .thenByDescending { it.builtDate ?: it.lastBuiltQuarter?.let { q -> LocalDate.of(q.year, q.q * 3, 1) } }
                    .thenBy { it.name }
            )
        val counts = Filter.entries.associateWith { f -> all.count { match(f, it) } }
        c.copy(
            items = filtered,
            filter = active,
            filters = Filter.entries.filter { it != Filter.WITH_MAX || (counts[it] ?: 0) >= MIN_MAX_CHATS },
            counts = counts,
            updatedAt = feed?.updatedAt,
            loaded = feed != null,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    init {
        viewModelScope.launch {
            repo.load()
            refresh(silent = true)
        }
    }

    fun setFilter(f: Filter) = controls.update { it.copy(filter = f) }
    fun setQuery(q: String) = controls.update { it.copy(query = q) }
    fun messageShown() = controls.update { it.copy(message = null) }

    fun refresh(silent: Boolean = false) {
        viewModelScope.launch {
            controls.update { it.copy(refreshing = true) }
            val msg = when (val r = repo.refresh()) {
                is RefreshResult.Updated -> {
                    Notifier.notifyDiff(getApplication(), r.diff)
                    if (silent) null else "Список обновлён"
                }
                RefreshResult.NoSource -> null
                is RefreshResult.Failed -> if (silent) null else "Нет связи — показан сохранённый список"
            }
            controls.update { it.copy(refreshing = false, message = msg) }
        }
    }

    fun find(id: String): Complex? = repo.feed.value?.complexes?.firstOrNull { it.id == id }
}
