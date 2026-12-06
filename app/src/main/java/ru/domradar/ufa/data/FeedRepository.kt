package ru.domradar.ufa.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import ru.domradar.ufa.BuildConfig
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Что изменилось после обновления — для уведомлений. */
data class FeedDiff(
    val added: List<Complex>,
    val becameBuilt: List<Complex>,
    val completionChanged: List<Pair<Complex, String?>>,
    /** ЖК, у которых появился новый чат жильцов. */
    val chatsAdded: List<Complex> = emptyList(),
    /** ЖК, у которых появился чат в MAX. */
    val maxAdded: List<Complex> = emptyList(),
    /** ЖК, которые только что попали в список «скоро сдача». */
    val entered: List<Complex> = emptyList(),
) {
    val isEmpty get() = added.isEmpty() && becameBuilt.isEmpty() && completionChanged.isEmpty() &&
        chatsAdded.isEmpty() && maxAdded.isEmpty() && entered.isEmpty()
}

sealed interface RefreshResult {
    data class Updated(val diff: FeedDiff) : RefreshResult
    data object NoSource : RefreshResult
    data class Failed(val message: String) : RefreshResult
}

/**
 * Хранит список ЖК: кэш на телефоне (files/feed.json) → встроенный seed_feed.json.
 * refresh() скачивает свежий список по FEED_URL и сравнивает со старым.
 */
class FeedRepository private constructor(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val cacheFile get() = File(context.filesDir, "feed.json")
    private val mutex = Mutex()

    private val _feed = MutableStateFlow<Feed?>(null)
    val feed: StateFlow<Feed?> = _feed.asStateFlow()

    val feedUrl: String get() = BuildConfig.FEED_URL

    suspend fun load(): Feed = mutex.withLock {
        _feed.value ?: withContext(Dispatchers.IO) { readBest() }.also { _feed.value = it }
    }

    /** Берём более свежий список: скачанный ранее или встроенный в новую версию приложения. */
    private fun readBest(): Feed {
        val seed = readSeed()
        val cache = readCache() ?: return seed
        return if (cache.freshness >= seed.freshness) cache else seed
    }

    suspend fun refresh(): RefreshResult {
        if (feedUrl.isBlank()) return RefreshResult.NoSource
        return try {
            val text = withContext(Dispatchers.IO) { download(feedUrl) }
            val fresh = json.decodeFromString(Feed.serializer(), text).onlyMaxChats()
            mutex.withLock {
                val old = _feed.value ?: withContext(Dispatchers.IO) { readBest() }
                // Скачанный список старее того, что уже есть (например, встроенного в новую версию) — не откатываемся.
                if (fresh.freshness < old.freshness) return@withLock RefreshResult.Updated(diff(old, old))
                withContext(Dispatchers.IO) { cacheFile.writeText(text) }
                _feed.value = fresh
                RefreshResult.Updated(diff(old, fresh))
            }
        } catch (e: Exception) {
            RefreshResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun readCache(): Feed? = runCatching {
        if (cacheFile.exists()) json.decodeFromString(Feed.serializer(), cacheFile.readText()).onlyMaxChats() else null
    }.getOrNull()

    private fun readSeed(): Feed =
        context.assets.open("seed_feed.json").bufferedReader().use { json.decodeFromString(Feed.serializer(), it.readText()) }.onlyMaxChats()

    private fun download(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.setRequestProperty("Accept", "application/json")
        try {
            if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        fun diff(old: Feed, new: Feed): FeedDiff {
            val before = old.complexes.associateBy { it.id }
            val added = new.complexes.filter { it.id !in before }
            val becameBuilt = new.complexes.filter { c ->
                val prev = before[c.id] ?: return@filter false
                val prevBuilt = prev.housesBuilt ?: prev.buildings.count { it.status == Status.BUILT }
                val nowBuilt = c.housesBuilt ?: c.buildings.count { it.status == Status.BUILT }
                (c.status == Status.BUILT && prev.status != Status.BUILT) || nowBuilt > prevBuilt
            }
            val completionChanged = new.complexes.mapNotNull { c ->
                val prev = before[c.id] ?: return@mapNotNull null
                if (prev.completion != c.completion && prev.completion != null) c to prev.completion else null
            }
            fun newChats(c: Complex): List<Chat> {
                val prev = before[c.id] ?: return emptyList()
                val known = prev.chats.map { it.url }.toSet()
                return c.chats.filter { it.url !in known }
            }
            val maxAdded = new.complexes.filter { c -> newChats(c).any { it.kind == "MAX" } }
            val today = java.time.LocalDate.now()
            val wasRelevant = old.complexes.filter { it.isRelevant(today) }.map { it.id }.toSet()
            val entered = new.complexes.filter { it.isRelevant(today) && it.id !in wasRelevant && it !in becameBuilt }
            return FeedDiff(added, becameBuilt, completionChanged, maxAdded = maxAdded, entered = entered)
        }

        @Volatile private var instance: FeedRepository? = null
        fun get(context: Context): FeedRepository =
            instance ?: synchronized(this) {
                instance ?: FeedRepository(context.applicationContext).also { instance = it }
            }
    }
}
