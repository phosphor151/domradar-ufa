package ru.domradar.ufa.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.domradar.ufa.data.Complex
import ru.domradar.ufa.data.Quarter
import ru.domradar.ufa.data.Source
import ru.domradar.ufa.data.builtTitle
import ru.domradar.ufa.data.House
import ru.domradar.ufa.data.Status
import ru.domradar.ufa.data.dueMonth
import ru.domradar.ufa.data.isOverdue
import ru.domradar.ufa.data.isSoon
import ru.domradar.ufa.data.monthTitle
import ru.domradar.ufa.data.quarter

@Composable
fun DomRadarRoot(vm: MainViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = selectedId?.let(vm::find)

    var tab by rememberSaveable { mutableStateOf(Tab.LIST) }

    if (selected != null) {
        BackHandler { selectedId = null }
        DetailScreen(selected, onBack = { selectedId = null })
        return
    }
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(t.icon, null) },
                        label = { Text(t.title) },
                        colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer),
                    )
                }
            }
        },
    ) { padding ->
        when (tab) {
            Tab.LIST -> ListScreen(
                state = state,
                onFilter = vm::setFilter,
                onQuery = vm::setQuery,
                onRefresh = { vm.refresh() },
                onOpen = { selectedId = it.id },
                onMessageShown = vm::messageShown,
                modifier = Modifier.padding(padding),
            )
            Tab.MAP -> MapScreen(state.items, onOpen = { selectedId = it.id }, modifier = Modifier.padding(padding))
        }
    }
}

private enum class Tab(val title: String, val icon: ImageVector) {
    LIST("Список", Icons.AutoMirrored.Filled.List),
    MAP("Карта", Icons.Default.Map),
}

// ------------------------------------------------------------------ список

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ListScreen(
    state: UiState,
    onFilter: (Filter) -> Unit,
    onQuery: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpen: (Complex) -> Unit,
    onMessageShown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); onMessageShown() }
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.statusBars,
        modifier = modifier,
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            // Шапка
            Row(
                Modifier.fillMaxWidth().padding(start = Gap, end = 4.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("ДомРадар", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.size(8.dp))
                        Text(
                            "Уфа",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(bottom = 3.dp),
                        )
                    }
                    Text(
                        "Без центральных кондиционеров" +
                            (state.updatedAt?.let { " · ${prettyDate(it)}" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, "Обновить") }
            }

            // Поиск
            TextField(
                value = state.query,
                onValueChange = onQuery,
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = {
                    if (state.query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Default.Clear, "Очистить") }
                },
                placeholder = { Text("ЖК, улица, застройщик") },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = Gap, vertical = 12.dp),
            )

            // Категории (с количеством)
            // Категории — в один ряд (если экран узкий, ряд прокручивается).
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Gap),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.filters.forEach { f ->
                    val sel = state.filter == f
                    FilterChip(
                        selected = sel,
                        onClick = { onFilter(f) },
                        label = { Text(if (state.loaded) "${f.title}  ${state.counts[f] ?: 0}" else f.title) },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = sel,
                            borderColor = MaterialTheme.colorScheme.outlineVariant,
                        ),
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                val soon = state.items.filter { it.isSoon() }
                val built = state.items.filterNot { it.isSoon() }
                val sections = state.filter == Filter.ALL && soon.isNotEmpty() && built.isNotEmpty()
                LazyColumn(
                    contentPadding = PaddingValues(start = Gap, end = Gap, top = 14.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (!state.loaded) {
                        item { Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator() } }
                    } else if (state.items.isEmpty()) {
                        item { EmptyState(state) }
                    }
                    if (sections) item(key = "h-soon") { SectionTitle("Сдаются сейчас") }
                    items(soon, key = { it.id }) { ComplexCard(it, onClick = { onOpen(it) }) }
                    if (sections) item(key = "h-built") { SectionTitle("Сданы недавно") }
                    items(built, key = { it.id }) { ComplexCard(it, onClick = { onOpen(it) }) }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, start = 2.dp),
    )
}

@Composable
private fun EmptyState(state: UiState) {
    val text = when {
        state.query.isNotBlank() -> "Ничего не найдено"
        state.filter == Filter.SOON -> "Сейчас ни один дом не сдаётся в ближайшие 2 недели. Появится — придёт уведомление."
        state.filter == Filter.BUILT -> "За последний год сданных ЖК в данных нет."
        else -> "Сейчас нет ЖК, которые сдаются или недавно сданы."
    }
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(8.dp),
    )
}

@Composable
fun ComplexCard(c: Complex, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Photo(c.photo, Modifier.fillMaxWidth().height(160.dp))
        Column(Modifier.padding(Gap), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    c.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            AddressLine(c.address)
            listOfNotNull(c.developer, c.district).takeIf { it.isNotEmpty() }?.let {
                Text(
                    it.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                DatePill(c)
                Spacer(Modifier.weight(1f))
                housesShort(c)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** «📍 Уссурийская улица, 31». */
@Composable
private fun AddressLine(address: String?, modifier: Modifier = Modifier) {
    if (address.isNullOrBlank()) return
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Place, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(4.dp))
        Text(address, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Фото ЖК. Пока грузится или если фото нет — спокойная заглушка с силуэтом дома, чтобы карточки были одинаковые. */
@Composable
private fun Photo(url: String?, modifier: Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        Icon(
            Icons.Default.Apartment,
            null,
            Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
        )
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        }
    }
}

/** Единый отступ от краёв экрана и внутри карточек. */
private val Gap = 16.dp

private enum class Tone { Soon, Built, Warn }

/** Плашка со сроком: «Сдача · декабрь 2026», «Сдан в 2025», «Срок был сентябрь 2026». */
@Composable
private fun DatePill(c: Complex) {
    val due = c.dueMonth
    when {
        c.isSoon() && c.isOverdue() && due != null -> Pill("Срок был ${monthTitle(due)}", Tone.Warn, Icons.Default.DateRange)
        c.isSoon() && due != null -> Pill("Сдача · ${monthTitle(due)}", Tone.Soon, Icons.Default.DateRange)
        else -> Pill(c.builtTitle() ?: "Сдан", Tone.Built, Icons.Default.Done)
    }
}

@Composable
private fun Pill(text: String, tone: Tone, icon: ImageVector) {
    val (bg, fg) = when (tone) {
        Tone.Soon -> SoonBg to SoonFg
        Tone.Built -> BuiltBg to BuiltFg
        Tone.Warn -> WarnBg to WarnFg
    }
    Row(
        Modifier.background(bg, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(15.dp), tint = fg)
        Spacer(Modifier.size(5.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg)
    }
}

/** Что известно о кондиционировании (ЖК с центральной системой в списке не показываем). */
private fun acLine(c: Complex): String = when (c.ac) {
    "NOT_FOUND" -> "Центральной системы нет — ставят жильцы"
    "CENTRAL" -> "Центральная система"
    else -> "Застройщик не указывает"
}

/** «3 дома · 455 кв.» */
private fun housesShort(c: Complex): String? {
    val parts = buildList {
        c.housesTotal?.let { add(plural(it, "дом", "дома", "домов")) }
        c.apartments?.let { add("%,d кв.".format(it).replace(',', ' ')) }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

/** «3 дома, сдано 2 · 558 квартир». */
private fun housesLine(c: Complex): String? {
    val parts = buildList {
        c.housesTotal?.let { total ->
            val built = c.housesBuilt
            add(plural(total, "дом", "дома", "домов") + if (built != null && total > 1) ", сдано $built" else "")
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

/** «2026-12-05» → «5 декабря». */
private fun prettyDate(iso: String): String = runCatching {
    val d = java.time.LocalDate.parse(iso.take(10))
    val months = listOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря")
    "${d.dayOfMonth} ${months[d.monthValue - 1]}"
}.getOrDefault(iso)

// ------------------------------------------------------------------ карточка ЖК

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailScreen(c: Complex, onBack: () -> Unit) {
    val uri = LocalUriHandler.current
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Gap),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Photo(c.photo, Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(22.dp)))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(c.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                AddressLine(
                    c.address,
                    Modifier.clickable(enabled = c.lat != null) {
                        runCatching { uri.openUri("https://yandex.ru/maps/?pt=${c.lon},${c.lat}&z=17&l=map") }
                    },
                )
                listOfNotNull(c.developer, c.district).takeIf { it.isNotEmpty() }?.let {
                    Text(it.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(2.dp))
                DatePill(c)
            }

            // Ключевые цифры
            InfoCard {
                Fact("Кондиционеры", acLine(c))
                Fact("Дома", housesLine(c))
                if (c.isSoon()) c.dueMonth?.let { Fact("Ближайшая сдача", monthTitle(it)) }
                if (!c.isSoon()) Fact("Сдача", c.builtTitle())
                Fact("Последний корпус", c.quarter?.title ?: c.completion?.let { Quarter.parse(it)?.title ?: it })
                c.priceFromRub?.let { Fact("Квартиры", "от %,d ₽".format(it).replace(',', ' ')) }
                c.pricePerM2?.let { Fact("Цена за м²", "%,d ₽".format(it).replace(',', ' ')) }
                c.soldPercent?.let { Fact("Продано", "${it.toString().removeSuffix(".0")}%") }
            }
            InfoCard {
                Fact("Застройщик", c.developer)
                Fact("Район", listOfNotNull(c.district, c.microdistrict).joinToString(", ").ifBlank { null })
                Fact("Адрес", c.address)
                Fact("Класс", c.housingClass)
                Fact("Этажность", c.floors)
                Fact("Старт продаж", c.salesStart)
            }
            HousesCard(c)
            c.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = WarnFg) }

            val links = buildList {
                c.officialSite?.let { add(Source("Сайт ЖК", it)) }
                c.domrfUrl?.let { add(Source("Карточка на наш.дом.рф", it)) }
                addAll(c.sources)
            }
            if (links.isNotEmpty()) {
                InfoCard {
                    links.forEachIndexed { i, s ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            Modifier.fillMaxWidth().clickable { runCatching { uri.openUri(s.url) } }.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(s.title, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            Text(
                "Данные собраны автоматически из открытых источников (ЕИСЖС через ufa-jk.ru, сроки и фото домов — ufa.1kvartal.ru, адреса — OpenStreetMap, кондиционирование — сайты застройщиков) и могут содержать ошибки. Перед сделкой сверяйте с наш.дом.рф и застройщиком.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Дома ЖК по срокам: сначала строящиеся (ближайшие выше), потом сданные (свежие выше). */
@Composable
private fun HousesCard(c: Complex) {
    if (c.houses.isEmpty()) return
    val sorted = c.houses.sortedWith(
        compareBy<House> { it.status == Status.BUILT }
            .thenComparator { a, b ->
                val qa = Quarter.parse(a.quarter); val qb = Quarter.parse(b.quarter)
                val r = compareValues(qa, qb)
                if (a.status == Status.BUILT) -r else r
            }
    )
    val shown = sorted.take(MAX_HOUSES)
    Text("Дома", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    InfoCard {
        shown.forEach { h ->
            val q = Quarter.parse(h.quarter)?.title
            Fact(
                h.house,
                if (h.status == Status.BUILT) "Сдан" + (q?.let { " · $it" } ?: "") else "Сдача" + (q?.let { " · $it" } ?: " — срок уточняется"),
                sub = h.address,
            )
        }
        if (sorted.size > shown.size) Fact("И ещё", "${sorted.size - shown.size}")
    }
}

private const val MAX_HOUSES = 12

@Composable
private fun InfoCard(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { content() }
    }
}

/** Строка «подпись — значение»; пустые значения не показываем. */
@Composable
private fun Fact(label: String, value: String?, sub: String? = null) {
    if (value.isNullOrBlank()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(0.42f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)) }
        }
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(0.58f))
    }
}
