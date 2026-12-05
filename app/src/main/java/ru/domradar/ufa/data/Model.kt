package ru.domradar.ufa.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.LocalDate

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

/** Сдаётся «скоро»: не сдан полностью и срок — текущий или один из двух следующих кварталов. */
fun Complex.isSoon(today: LocalDate = LocalDate.now()): Boolean {
    if (status == Status.BUILT) return false
    val now = Quarter.of(today)
    val qs = buildList {
        quarter?.let(::add)
        buildings.filter { it.status != Status.BUILT }.mapNotNull { Quarter.parse(it.completion) }.forEach(::add)
    }
    return qs.any { it >= now && it <= now.plus(2) }
}

/** Срок прошёл, а полностью не сдан — стоит перепроверить. */
fun Complex.isOverdue(today: LocalDate = LocalDate.now()): Boolean {
    val q = quarter ?: return false
    return status != Status.BUILT && q < Quarter.of(today)
}
