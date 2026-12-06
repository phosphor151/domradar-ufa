package ru.domradar.ufa.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.YearMonth

/** Весь список ЖК, который приложение скачивает из интернета (или берёт встроенный). */
@Serializable
data class Feed(
    val schemaVersion: Int = 1,
    /** Дата формирования списка, ГГГГ-ММ-ДД. */
    val updatedAt: String,
    /** Точное время сборки (ISO-8601), чтобы выбрать более свежий из кэша и встроенного. */
    val generatedAt: String? = null,
    val complexes: List<Complex>,
)

/** Ключ свежести списка: generatedAt, иначе дата. */
val Feed.freshness: String get() = generatedAt ?: updatedAt

@Serializable
data class Complex(
    /** Стабильный идентификатор: по нему находим новые ЖК и изменения. */
    val id: String,
    val name: String,
    val altNames: List<String> = emptyList(),
    val developer: String? = null,
    val district: String? = null,
    val microdistrict: String? = null,
    val address: String? = null,
    val housingClass: String? = null,
    val floors: String? = null,
    val status: Status = Status.UNKNOWN,
    /** Плановый срок сдачи последнего дома, формат «2026-Q3». */
    val completion: String? = null,
    /** Сколько всего домов в ЖК и сколько из них уже сдано. */
    val housesTotal: Int? = null,
    val housesBuilt: Int? = null,
    /** Год ввода последнего сданного дома (если источник его пишет). */
    val builtYear: Int? = null,
    /** Ближайший срок сдачи дома, «2026-12». */
    val nextDue: String? = null,
    /** Когда сборщик заметил, что в ЖК сдали дом, «2026-12-06». */
    val builtAt: String? = null,
    /** Квартал сдачи последнего сданного дома, «2026-Q2» (по ufa.1kvartal.ru). */
    val builtQuarter: String? = null,
    /** Дома ЖК со статусом и кварталом сдачи. */
    val houses: List<House> = emptyList(),
    /** Фото (рендер застройщика), ссылка. */
    val photo: String? = null,
    /** Кондиционирование: CENTRAL — своя центральная система (такие ЖК не показываем), NOT_FOUND — на сайте
     *  застройщика её нет, кондиционеры ставят жильцы; UNKNOWN — проверить не удалось. */
    val ac: String? = null,
    val acSource: String? = null,
    val acNote: String? = null,
    /** Всего квартир в ЖК. */
    val apartments: Int? = null,
    val priceFromRub: Long? = null,
    val pricePerM2: Long? = null,
    val soldPercent: Double? = null,
    val salesStart: String? = null,
    val note: String? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val officialSite: String? = null,
    val domrfUrl: String? = null,
    val buildings: List<Building> = emptyList(),
    val chats: List<Chat> = emptyList(),
    val sources: List<Source> = emptyList(),
    /** true — данные сверены с официальным источником (наш.дом.рф / застройщик). */
    val verified: Boolean = false,
)

/** Чат жильцов: Telegram, WhatsApp, «Соседи», MAX. */
@Serializable
data class Chat(
    val title: String,
    val url: String,
    val kind: String = "OTHER",
    /** Страница-каталог, где нашли ссылку. */
    val via: String? = null,
    /** Как привязали: name — по названию, name~ — по похожему названию, geo — по адресу на карте. */
    val match: String? = null,
) {
    val kindTitle: String
        get() = when (kind) {
            "TELEGRAM" -> "Telegram"
            "WHATSAPP" -> "WhatsApp"
            "SOSEDI" -> "Соседи"
            "MAX" -> "MAX"
            else -> "Чат"
        }
}

@Serializable
data class Building(
    val name: String,
    val status: Status = Status.UNKNOWN,
    val completion: String? = null,
)

@Serializable
data class House(
    val house: String,
    val status: Status = Status.UNKNOWN,
    val quarter: String? = null,
    val url: String? = null,
    /** «Уссурийская улица, 31» (по OpenStreetMap). */
    val address: String? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val photo: String? = null,
)

@Serializable
data class Source(val title: String, val url: String)

@Serializable
enum class Status {
    @SerialName("BUILT") BUILT,
    @SerialName("PARTLY_BUILT") PARTLY_BUILT,
    @SerialName("BUILDING") BUILDING,
    @SerialName("UNKNOWN") UNKNOWN;

    val title: String
        get() = when (this) {
            BUILT -> "Сдан"
            PARTLY_BUILT -> "Сдан частично"
            BUILDING -> "Строится"
            UNKNOWN -> "Статус уточняется"
        }
}

/** Квартал сдачи «2026-Q3». */
data class Quarter(val year: Int, val q: Int) : Comparable<Quarter> {
    override fun compareTo(other: Quarter) = compareValuesBy(this, other, { it.year }, { it.q })
    fun plus(n: Int): Quarter {
        val idx = year * 4 + (q - 1) + n
        return Quarter(idx / 4, idx % 4 + 1)
    }
    val title: String get() = "$q кв. $year"

    companion object {
        private val RE = Regex("""^(\d{4})-Q([1-4])$""")
        fun parse(s: String?): Quarter? =
            s?.let { RE.matchEntire(it.trim()) }?.let { Quarter(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }

        fun of(date: LocalDate) = Quarter(date.year, (date.monthValue - 1) / 3 + 1)
    }
}

val Complex.quarter: Quarter? get() = Quarter.parse(completion)

val Complex.maxChats: List<Chat> get() = chats.filter { it.kind == "MAX" }
val Complex.hasMax: Boolean get() = chats.any { it.kind == "MAX" }

/** В приложении показываем только чаты в MAX — остальные (Telegram и т.п.) отбрасываем. */
fun Feed.onlyMaxChats(): Feed = copy(complexes = complexes.map { it.copy(chats = it.maxChats) })

/** ЖК появляется за 2 недели до месяца сдачи дома и остаётся, пока дом сдан в этом или прошлом году. */
const val DAYS_BEFORE_DUE = 14L
const val DAYS_AFTER_BUILT = 365L
const val BUILT_YEARS_BACK = 1
/** Если срок прошёл, а дом всё не сдан, держим ЖК в списке ещё полгода (сдают вот-вот). */
const val OVERDUE_MONTHS = 6L

/** Ближайший срок сдачи с точностью до месяца: из nextDue, иначе — последний месяц квартала. */
val Complex.dueMonth: YearMonth?
    get() = nextDue?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
        ?: quarter?.let { YearMonth.of(it.year, it.q * 3) }

/** Точная дата сдачи дома — её фиксирует сборщик, когда замечает сданный дом. */
val Complex.builtDate: LocalDate?
    get() = builtAt?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

/** Скоро сдача: до месяца сдачи меньше 2 недель, месяц уже идёт или срок недавно прошёл. */
fun Complex.isSoon(today: LocalDate = LocalDate.now()): Boolean {
    if (status == Status.BUILT) return false
    val due = dueMonth ?: return false
    val opens = due.atDay(1).minusDays(DAYS_BEFORE_DUE)
    val closes = due.plusMonths(OVERDUE_MONTHS).atEndOfMonth()
    return !today.isBefore(opens) && !today.isAfter(closes)
}

/** Квартал, когда сдали последний дом: из данных по домам, иначе — 4 квартал известного года сдачи. */
val Complex.lastBuiltQuarter: Quarter?
    get() = Quarter.parse(builtQuarter)
        ?: builtYear?.takeIf { status != Status.BUILDING }?.let { Quarter(it, 4) }

/** Сдан недавно: в этом или прошлом году (или сборщик сам заметил сдачу за последний год). */
fun Complex.isRecentlyBuilt(today: LocalDate = LocalDate.now()): Boolean {
    builtDate?.let { if (!it.isAfter(today) && !it.isBefore(today.minusDays(DAYS_AFTER_BUILT))) return true }
    val q = lastBuiltQuarter ?: return false
    return q.year >= today.year - BUILT_YEARS_BACK && q <= Quarter.of(today)
}

/** В ЖК своя центральная система кондиционирования — монтажникам там делать нечего. */
val Complex.hasCentralAc: Boolean get() = ac == "CENTRAL"

/** Только такие ЖК и показываем в приложении. */
fun Complex.isRelevant(today: LocalDate = LocalDate.now()): Boolean = isSoon(today) || isRecentlyBuilt(today)

/** Срок прошёл, а дом не сдан. */
fun Complex.isOverdue(today: LocalDate = LocalDate.now()): Boolean {
    val due = dueMonth ?: return false
    return status != Status.BUILT && due < YearMonth.from(today)
}

/** «Сдан 3 декабря» / «Сдан · 2 кв. 2026» / «Сдан в 2025». */
fun Complex.builtTitle(today: LocalDate = LocalDate.now()): String? {
    builtDate?.let { return "Сдан " + dayTitle(it) + if (it.year != today.year) " ${it.year}" else "" }
    Quarter.parse(builtQuarter)?.let { return "Сдан · ${it.title}" }
    return builtYear?.let { "Сдан в $it" }
}

private val MONTHS = listOf("январь", "февраль", "март", "апрель", "май", "июнь", "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь")
private val MONTHS_GEN = listOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря")

/** «декабрь 2026». */
fun monthTitle(m: YearMonth): String = "${MONTHS[m.monthValue - 1]} ${m.year}"

/** «3 декабря». */
fun dayTitle(d: LocalDate): String = "${d.dayOfMonth} ${MONTHS_GEN[d.monthValue - 1]}"
