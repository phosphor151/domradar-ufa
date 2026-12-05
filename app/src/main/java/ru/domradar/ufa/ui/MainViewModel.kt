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
import ru.domradar.ufa.data.Quarter
import ru.domradar.ufa.data.RefreshResult
import ru.domradar.ufa.data.Status
import ru.domradar.ufa.data.hasMax
import ru.domradar.ufa.data.isSoon
import ru.domradar.ufa.data.quarter
import ru.domradar.ufa.sync.Notifier

enum class Filter(val title: String) {
    ALL("Все"), BUILDING("Строится"), SOON("Скоро сдача"), PARTLY_BUILT("Сдан частично"), WITH_MAX("Чат в MAX")
}

data class UiState(
    val items: List<Complex> = emptyList(),
    val total: Int = 0,
    val updatedAt: String? = null,
    val filter: Filter = Filter.ALL,
    val query: String = "",
    val refreshing: Boolean = false,
    val message: String? = null,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = FeedRepository.get(app)
    private val controls = MutableStateFlow(UiState())

    val state: StateFlow<UiState> = combine(repo.feed, controls) { feed, c ->
        val all = feed?.complexes.orEmpty()
        val filtered = all
            .filter { cx ->
                when (c.filter) {
                    Filter.ALL -> true
                    Filter.BUILDING -> cx.status == Status.BUILDING
                    Filter.SOON -> cx.isSoon()
                    Filter.PARTLY_BUILT -> cx.status == Status.PARTLY_BUILT
                    Filter.WITH_MAX -> cx.hasMax
                }
            }
            .filter { cx ->
                c.query.isBlank() || (listOfNotNull(cx.name, cx.developer, cx.address, cx.district, cx.microdistrict) + cx.altNames)
                    .any { it.contains(c.query.trim(), ignoreCase = true) }
            }
            .sortedWith(compareBy<Complex, Quarter?>(nullsLast()) { it.quarter }.thenBy { it.name })
        c.copy(items = filtered, total = all.size, updatedAt = feed?.updatedAt)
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
                    if (r.diff.isEmpty) (if (silent) null else "Список актуален") else "Обновлено: +${r.diff.added.size} новых"
                }
                RefreshResult.NoSource -> if (silent) null else "Онлайн-источник ещё не подключён — показаны встроенные данные"
                is RefreshResult.Failed -> "Не удалось обновить: ${r.message}"
            }
            controls.update { it.copy(refreshing = false, message = msg) }
        }
    }

    fun find(id: String): Complex? = repo.feed.value?.complexes?.firstOrNull { it.id == id }
}
