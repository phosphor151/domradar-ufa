package ru.domradar.ufa.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.graphics.Color
import ru.domradar.ufa.data.Source
import ru.domradar.ufa.data.hasMax
import ru.domradar.ufa.data.maxChats
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.domradar.ufa.data.Complex
import ru.domradar.ufa.data.Status
import ru.domradar.ufa.data.isOverdue
import ru.domradar.ufa.data.isSoon
import ru.domradar.ufa.data.quarter
import ru.domradar.ufa.data.Quarter

/** Фирменный синий цвет MAX. */
private val MaxBlue = Color(0xFF2B6BFF)

@Composable
fun DomRadarRoot(vm: MainViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = selectedId?.let(vm::find)

    if (selected != null) {
        BackHandler { selectedId = null }
        DetailScreen(selected, onBack = { selectedId = null })
    } else {
        ListScreen(
            state = state,
            onFilter = vm::setFilter,
            onQuery = vm::setQuery,
            onRefresh = { vm.refresh() },
            onOpen = { selectedId = it.id },
            onMessageShown = vm::messageShown,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListScreen(
    state: UiState,
    onFilter: (Filter) -> Unit,
    onQuery: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpen: (Complex) -> Unit,
    onMessageShown: () -> Unit,
) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); onMessageShown() }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("ДомРадар Уфа", fontWeight = FontWeight.SemiBold)
                        Text(
                            "${state.total} ЖК · скоро сдача: ${state.soonCount} · чат в MAX: ${state.maxCount} · любой чат: ${state.chatCount}" +
                                (state.updatedAt?.let { " · данные от $it" } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, "Обновить") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            OutlinedTextField(
                value = state.query,
                onValueChange = onQuery,
                leadingIcon = { Icon(Icons.Default.Search, null) },
                placeholder = { Text("ЖК, застройщик, улица") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(Filter.entries) { f ->
                    FilterChip(selected = state.filter == f, onClick = { onFilter(f) }, label = { Text(f.title) })
                }
            }
            PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (state.items.isEmpty()) {
                        item { Text("Ничего не найдено", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    items(state.items, key = { it.id }) { ComplexCard(it, onClick = { onOpen(it) }) }
                }
            }
        }
    }
}

@Composable
private fun ComplexCard(c: Complex, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                StatusBadge(c.status)
            }
            listOfNotNull(c.developer, c.district).takeIf { it.isNotEmpty() }?.let {
                Text(it.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            housesLine(c)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { CompletionLine(c) }
                if (c.hasMax) {
                    Surface(color = MaxBlue, contentColor = Color.White, shape = RoundedCornerShape(50)) {
                        Text("MAX", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                    Spacer(Modifier.size(6.dp))
                }
                if (c.chats.any { it.kind != "MAX" }) {
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(50)) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.AutoMirrored.Filled.Chat, null, Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text("чат", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

/** «3 дома, сдано 2 · 558 квартир». */
private fun housesLine(c: Complex): String? {
    val parts = buildList {
        c.housesTotal?.let { total ->
            val built = c.housesBuilt
            add(
                plural(total, "дом", "дома", "домов") +
                    if (built != null && total > 1) ", сдано $built" else ""
            )
        }
        c.apartments?.let { add(plural(it, "квартира", "квартиры", "квартир")) }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

private fun plural(n: Int, one: String, few: String, many: String): String {
    val m10 = n % 10
    val m100 = n % 100
    val w = when {
        m10 == 1 && m100 != 11 -> one
        m10 in 2..4 && m100 !in 12..14 -> few
        else -> many
    }
    return "%,d $w".format(n).replace(',', ' ')
}

@Composable
private fun CompletionLine(c: Complex) {
    val q = c.quarter ?: return
    val (label, color) = when {
        c.isSoon() -> "Скоро сдача · ${q.title}" to MaterialTheme.colorScheme.tertiary
        c.isOverdue() -> "Срок ${q.title} прошёл — статус уточняется" to MaterialTheme.colorScheme.error
        else -> "Срок сдачи: ${q.title}" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(label, style = MaterialTheme.typography.labelLarge, color = color)
}

@Composable
private fun StatusBadge(s: Status) {
    val color = s.color(isSystemInDarkTheme())
    Surface(color = color.copy(alpha = 0.15f), contentColor = color, shape = RoundedCornerShape(50)) {
        Text(s.title, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailScreen(c: Complex, onBack: () -> Unit) {
    val uri = LocalUriHandler.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(c.name) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatusBadge(c.status)

            // Главное — чат в MAX: отдельная крупная кнопка.
            c.maxChats.forEach { ch ->
                Button(
                    onClick = { runCatching { uri.openUri(ch.url) } },
                    colors = ButtonDefaults.buttonColors(containerColor = MaxBlue, contentColor = Color.White),
                    contentPadding = PaddingValues(vertical = 16.dp, horizontal = 20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Chat, null, Modifier.size(22.dp))
                    Spacer(Modifier.size(10.dp))
                    Text("Открыть чат в MAX", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
            }
            if (c.chats.isNotEmpty() && !c.hasMax) {
                Text(
                    "Чата в MAX пока не нашли — ниже чаты в других мессенджерах.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (c.chats.any { it.kind != "MAX" }) {
                Text(if (c.hasMax) "Другие чаты жильцов" else "Чаты жильцов", style = MaterialTheme.typography.titleSmall)
                val sorted = c.chats.filter { it.kind != "MAX" }.sortedBy { if (it.kind == "TELEGRAM") 0 else 1 }
                val sameLabel = sorted.groupingBy { it.kind + it.title }.eachCount()
                val seen = mutableMapOf<String, Int>()
                sorted.forEach { ch ->
                    val key = ch.kind + ch.title
                    val n = seen.merge(key, 1, Int::plus)!!
                    val label = "${ch.kindTitle}: ${ch.title}" + if ((sameLabel[key] ?: 0) > 1) " · чат $n" else ""
                    FilledTonalButton(
                        onClick = { runCatching { uri.openUri(ch.url) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Chat, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(label, Modifier.weight(1f), maxLines = 1)
                    }
                }
                Text(
                    "Ссылки из каталогов chatnovosela.ru и novostroykachat.ru" +
                        (if (c.chats.any { it.match == "geo" || it.match == "name~" }) "; часть привязана по адресу — проверьте, что чат именно этого дома." else "."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider()
            }

            Field("Застройщик", c.developer)
            Field("Дома и квартиры", housesLine(c))
            Field("Срок сдачи последнего дома", c.quarter?.title ?: c.completion)
            Field("Район", listOfNotNull(c.district, c.microdistrict).joinToString(", ").ifBlank { null })
            Field("Адрес / ближайшая улица", c.address)
            Field("Класс", c.housingClass)
            Field("Этажность", c.floors)
            c.priceFromRub?.let { Field("Квартиры", "от %,d ₽".format(it).replace(',', ' ')) }
            c.pricePerM2?.let { Field("Цена за м²", "%,d ₽".format(it).replace(',', ' ')) }
            c.soldPercent?.let { Field("Продано", "${it.toString().removeSuffix(".0")}%") }
            Field("Старт продаж", c.salesStart)
            c.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }

            if (c.buildings.isNotEmpty()) {
                HorizontalDivider()
                Text("Корпуса", style = MaterialTheme.typography.titleSmall)
                c.buildings.forEach { b ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(b.name, Modifier.weight(1f))
                        Quarter.parse(b.completion)?.let { Text(it.title + "  ", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        StatusBadge(b.status)
                    }
                }
            }

            if (!c.verified) {
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.WarningAmber, null, Modifier.size(20.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(
                            "Данные собраны автоматически из открытых источников (ЕИСЖС через ufa-jk.ru) и могут содержать ошибки. Перед сделкой сверяйте с наш.дом.рф и застройщиком.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            val links = buildList {
                c.officialSite?.let { add(Source("Сайт ЖК", it)) }
                c.domrfUrl?.let { add(Source("Карточка на наш.дом.рф (декларация, фото стройки)", it)) }
                addAll(c.sources)
            }
            if (links.isNotEmpty()) {
                HorizontalDivider()
                Text("Ссылки и источники", style = MaterialTheme.typography.titleSmall)
                links.forEach { s ->
                    Row(
                        Modifier.fillMaxWidth().clickable { runCatching { uri.openUri(s.url) } }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(s.title, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Field(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}
