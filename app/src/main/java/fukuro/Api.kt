package fukuro

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import java.io.InputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.time.Instant
import java.time.ZoneId

/**
 * Minimal Audiobookshelf REST client.
 * All calls are suspend + Dispatchers.IO; throws ApiException on non-2xx.
 */
class AbsApi(private val store: Store) {

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** Very short-fused client used only to answer "is the server there?". */
    private val probe: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .build()

    /**
     * One 2-second probe instead of letting four library calls time out in turn —
     * this is what makes the app usable immediately when the server is away.
     */
    suspend fun reachable(): Boolean = withContext(Dispatchers.IO) {
        val base = store.serverUrl() ?: return@withContext false
        try {
            val req = Request.Builder().url(base.trimEnd('/') + "/ping").get().build()
            probe.newCall(req).execute().use { it.isSuccessful }
        } catch (_: Exception) { false }
    }

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val listeningSyncLock = Mutex()
    private val jsonType = "application/json".toMediaType()

    class ApiException(val code: Int, message: String) : Exception(message)

    private suspend fun bearer(preferApiKey: Boolean = false): String {
        if (preferApiKey) {
            store.apiKey()?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return store.token() ?: throw ApiException(401, "Not logged in")
    }

    private suspend fun raw(
        method: String,
        path: String,
        body: String? = null,
        auth: Boolean = true,
        preferApiKey: Boolean = false,
    ): String =
        withContext(Dispatchers.IO) {
            val base = store.serverUrl() ?: throw ApiException(0, "No server configured")
            val b = Request.Builder().url(base.trimEnd('/') + path)
            if (auth) {
                b.header("Authorization", "Bearer ${bearer(preferApiKey)}")
            }
            when (method) {
                "GET" -> b.get()
                "POST" -> b.post((body ?: "").toRequestBody(jsonType))
                "PATCH" -> b.patch((body ?: "").toRequestBody(jsonType))
                "DELETE" -> b.delete()
            }
            http.newCall(b.build()).execute().use { resp ->
                val text = resp.body?.string() ?: ""
                if (!resp.isSuccessful) throw ApiException(resp.code, "HTTP ${resp.code}: ${text.take(200)}")
                text
            }
        }

    suspend fun login(server: String, username: String, password: String): AbsUser {
        store.setServerUrl(server)
        val body = buildJsonObject { put("username", username); put("password", password) }.toString()
        val resp = raw("POST", "/login", body, auth = false)
        val user = json.decodeFromString<LoginResponse>(resp).user
        store.setToken(user.token)
        store.setUsername(user.username)
        return user
    }

    suspend fun ping(): Boolean = try {
        raw("GET", "/ping", auth = false); true
    } catch (e: Exception) { false }

    suspend fun libraries(): List<AbsLibrary> =
        json.decodeFromString<LibrariesResponse>(raw("GET", "/api/libraries")).libraries

    suspend fun scanLibrary(libraryId: String, force: Boolean = false) {
        raw("POST", "/api/libraries/$libraryId/scan?force=${if (force) 1 else 0}", preferApiKey = true)
    }

    suspend fun activeTasks(): List<AbsTask> =
        json.decodeFromString<AbsTasksResponse>(raw("GET", "/api/tasks", preferApiKey = true)).tasks

    /** Same non-mutating provider search used by the ABS manual Match screen. */
    suspend fun bookMatchCandidates(item: LibraryItem, provider: String): List<AbsBookMatch> {
        fun encoded(value: String) = URLEncoder.encode(value, StandardCharsets.UTF_8.toString())
        val metadata = item.media.metadata
        val selectedProvider = provider.ifBlank { "audible.uk" }
        val audibleAsin = metadata.asin?.takeIf {
            selectedProvider.startsWith("audible") && it.isNotBlank()
        }
        val title = audibleAsin ?: metadata.title.orEmpty()
        val author = if (audibleAsin == null) metadata.authorName.orEmpty() else ""
        val path = "/api/search/books?provider=${encoded(selectedProvider)}" +
            "&fallbackTitleOnly=1&title=${encoded(title)}&author=${encoded(author)}&id=${encoded(item.id)}"
        return json.decodeFromString(raw("GET", path, preferApiKey = true))
    }

    /** Apply the fields explicitly accepted in Fukuro's review popup. */
    suspend fun applyBookMatch(review: MetadataMatchReview, selected: Set<MatchField>) {
        val current = review.item
        val proposed = review.suggestion
        val fields = selected.intersect(proposedMatchFields(review))
        require(fields.isNotEmpty()) { "Select at least one metadata field" }
        val body = buildJsonObject {
            if (MatchField.COVER in fields) {
                put("url", proposed.cover)
            }
            putJsonObject("metadata") {
                if (MatchField.TITLE in fields) {
                    put("title", proposed.title)
                }
                if (MatchField.SUBTITLE in fields) {
                    put("subtitle", proposed.subtitle)
                }
                if (MatchField.AUTHOR in fields) {
                    putJsonArray("authors") {
                        proposed.author.orEmpty().split(',', ';', '&').map(String::trim)
                            .filter(String::isNotBlank).forEachIndexed { index, name ->
                                add(buildJsonObject {
                                    put("id", "new-fukuro-$index")
                                    put("name", name)
                                })
                            }
                    }
                }
                if (MatchField.GENRES in fields) {
                    putJsonArray("genres") { proposed.genres.orEmpty().forEach { add(JsonPrimitive(it)) } }
                }
                if (MatchField.DESCRIPTION in fields) {
                    put("description", proposed.description)
                }
                if (MatchField.PUBLISHER in fields) {
                    put("publisher", proposed.publisher)
                }
                if (MatchField.YEAR in fields) {
                    put("publishedYear", proposed.publishedYear)
                }
                if (MatchField.ISBN in fields) put("isbn", proposed.isbn)
                if (MatchField.ASIN in fields) put("asin", proposed.asin)
                if (MatchField.LANGUAGE in fields) {
                    put("language", proposed.language)
                }
            }
            if (MatchField.TAGS in fields) {
                putJsonArray("tags") { proposed.tags.orEmpty().forEach { add(JsonPrimitive(it)) } }
            }
        }.toString()
        raw("PATCH", "/api/items/${current.id}/media", body, preferApiKey = true)
    }

    suspend fun users(): List<AbsUser> =
        json.decodeFromString<UsersResponse>(raw("GET", "/api/users", preferApiKey = true)).users

    suspend fun onlineUsers(): OnlineUsersResponse =
        json.decodeFromString(raw("GET", "/api/users/online", preferApiKey = true))

    suspend fun libraryItems(libraryId: String): List<LibraryItem> =
        json.decodeFromString<ItemsResponse>(
            raw("GET", "/api/libraries/$libraryId/items?limit=1000&sort=media.metadata.title&minified=0")
        ).results

    /** Match maintenance must cover the whole library, not just the home screen's first page. */
    suspend fun allLibraryItems(libraryId: String): List<LibraryItem> {
        val result = mutableListOf<LibraryItem>()
        val limit = 500
        var page = 0
        while (true) {
            val response = json.decodeFromString<ItemsResponse>(
                raw("GET", "/api/libraries/$libraryId/items?limit=$limit&page=$page&sort=media.metadata.title&minified=0")
            )
            result += response.results
            if (response.results.size < limit || result.size >= response.total) break
            page++
        }
        return result.distinctBy { it.id }
    }

    /**
     * Pulls the first chunk of an audio file and throws it away. That opens the
     * connection, resolves DNS/TLS and gets the server reading the file, so the
     * player has far less to do when the user actually presses play.
     */
    suspend fun warmUp(itemId: String, ino: String) = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(fileUrl(itemId, ino))
                .header("Range", "bytes=0-262143")
                .get().build()
            http.newCall(req).execute().use { resp -> resp.body?.source()?.readByteArray() }
        } catch (_: Exception) { /* warming is best effort */ }
        Unit
    }

    /** Authors with their (optional) portrait; imagePath == null means no photo on the server. */
    suspend fun libraryAuthors(libraryId: String): List<AbsAuthor> =
        json.decodeFromString<AuthorsResponse>(raw("GET", "/api/libraries/$libraryId/authors")).authors

    fun authorImageUrl(authorId: String): String {
        val base = store.serverUrlBlocking()?.trimEnd('/') ?: ""
        val token = store.tokenBlocking() ?: ""
        return "$base/api/authors/$authorId/image?token=$token"
    }

    /** The item-list endpoint omits full series info; this endpoint has the real grouping. */
    suspend fun librarySeries(libraryId: String): List<AbsSeries> =
        json.decodeFromString<SeriesListResponse>(
            raw("GET", "/api/libraries/$libraryId/series?limit=200&sort=name")
        ).results

    suspend fun item(itemId: String): LibraryItem =
        json.decodeFromString(raw("GET", "/api/items/$itemId?expanded=1"))

    suspend fun me(): MeResponse = json.decodeFromString(raw("GET", "/api/me"))

    suspend fun listeningStats(): ListeningStats =
        json.decodeFromString(raw("GET", "/api/me/listening-stats"))

    /** Fetch the entire account history; ABS returns listening sessions in pages. */
    suspend fun listeningSessions(pageSize: Int = 1000): List<ListeningSession> {
        val history = linkedMapOf<String, ListeningSession>()
        var page = 0
        while (true) {
            val response = json.decodeFromString<ListeningSessionsResponse>(
                raw("GET", "/api/me/listening-sessions?itemsPerPage=$pageSize&page=$page")
            )
            if (response.sessions.isEmpty()) break
            response.sessions.forEach { session -> history[session.id] = session }
            page++
            if (response.total > 0 && page.toLong() * pageSize >= response.total) break
            if (response.total == 0 && response.sessions.size < pageSize) break
        }
        return history.values.toList()
    }

    /**
     * Pushes Fukuro's durable local-session queue into ABS. The endpoint upserts by UUID,
     * so sending the full cumulative session is retry-safe and historical sessions only
     * contribute the difference once.
     */
    suspend fun syncListeningSessions(refreshStats: Boolean = true): Unit = listeningSyncLock.withLock {
        val pending = store.listeningSessionsForSync().filter {
            !LocalLibrary.isLocal(it.itemId) && it.timeListening > it.syncedTimeListening + 0.01
        }
        if (pending.isEmpty()) return@withLock

        val userId = me().id
        val needsLookup = pending.any { it.libraryId.isBlank() || it.duration <= 0.0 }
        val itemLookup: Map<String, Pair<String, LibraryItem>> = if (needsLookup) {
            libraries().flatMap { library ->
                libraryItems(library.id).map { item -> item.id to (library.id to item) }
            }.toMap()
        } else emptyMap()

        val localProgress = store.localProgress()
        // Keep each request comfortably below ABS/Express's JSON body limit. Historical
        // queues can contain many sessions after extended offline listening.
        pending.chunked(25).forEach { batch ->
            val sent = mutableMapOf<String, Double>()
            val sessions = buildJsonArray {
              batch.forEach sessionLoop@ { session ->
                val found = itemLookup[session.itemId]
                val libraryId = session.libraryId.ifBlank { found?.first.orEmpty() }
                if (libraryId.isBlank()) return@sessionLoop
                val item = found?.second
                val duration = session.duration.takeIf { it > 0.0 } ?: item?.media?.duration ?: 0.0
                val title = session.title.ifBlank { item?.media?.metadata?.title.orEmpty() }
                val author = session.author.ifBlank { item?.media?.metadata?.authorName.orEmpty() }
                val currentTime = session.currentTime.takeIf { it > 0.0 }
                    ?: localProgress[session.itemId]?.pos ?: 0.0
                val startTime = session.startTime.takeIf { it > 0.0 }
                    ?: (currentTime - session.timeListening).coerceAtLeast(0.0)
                val started = Instant.ofEpochMilli(session.startedAt).atZone(ZoneId.systemDefault())
                add(buildJsonObject {
                    put("id", session.id)
                    put("userId", userId)
                    put("libraryId", libraryId)
                    put("libraryItemId", session.itemId)
                    put("mediaType", "book")
                    putJsonObject("mediaMetadata") {
                        put("title", title)
                        put("author", author)
                    }
                    putJsonArray("chapters") {}
                    put("displayTitle", title)
                    put("displayAuthor", author)
                    put("coverPath", "")
                    put("duration", duration)
                    put("playMethod", 3)
                    put("mediaPlayer", "Fukuro")
                    putJsonObject("deviceInfo") {
                        put("deviceId", "fukuro-android")
                        put("clientName", "Fukuro")
                        put("clientVersion", BuildConfig.VERSION_NAME)
                    }
                    put("date", started.toLocalDate().toString())
                    put("dayOfWeek", started.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() })
                    put("timeListening", session.timeListening)
                    put("startTime", startTime)
                    put("currentTime", currentTime)
                    put("startedAt", session.startedAt)
                    put("updatedAt", session.updatedAt)
                })
                sent[session.id] = session.timeListening
              }
            }
            if (sent.isEmpty()) return@forEach
            val body = buildJsonObject { put("sessions", sessions) }.toString()
            val response = json.decodeFromString<SyncLocalSessionsResponse>(
                raw("POST", "/api/session/local-all", body)
            )
            val acknowledged = response.results.filter { it.success }.mapNotNull { result ->
                sent[result.id]?.let { result.id to it }
            }.toMap()
            store.markListeningSessionsSynced(acknowledged)
        }
        if (refreshStats) refreshListeningStatsLocked()
    }

    /** Cache account totals even if the session history request fails. */
    suspend fun refreshListeningStats(): Unit = listeningSyncLock.withLock {
        refreshListeningStatsLocked()
    }

    private suspend fun refreshListeningStatsLocked() {
        val sessions = try {
            listeningSessions()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        val stats = listeningStats()
        store.cacheServerListeningStats(stats, sessions)
    }

    suspend fun updateProgress(itemId: String, currentTime: Double, duration: Double) {
        val progress = if (duration > 0) currentTime / duration else 0.0
        val body = buildJsonObject {
            put("currentTime", currentTime); put("duration", duration); put("progress", progress)
        }.toString()
        raw("PATCH", "/api/me/progress/$itemId", body)
    }

    suspend fun markFinished(itemId: String, finished: Boolean) {
        val body = buildJsonObject { put("isFinished", finished) }.toString()
        raw("PATCH", "/api/me/progress/$itemId", body)
    }

    /**
     * Deletes a progress record. NOTE the path takes the *media progress* id, not the
     * library item id — passing an item id returns HTTP 200 and silently deletes nothing.
     */
    suspend fun resetProgress(progressId: String) {
        try { raw("DELETE", "/api/me/progress/$progressId") } catch (e: ApiException) {
            if (e.code != 404) throw e // 404 = already gone, fine
        }
    }

    suspend fun renameItem(itemId: String, newTitle: String) {
        val body = buildJsonObject {
            putJsonObject("metadata") { put("title", newTitle) }
        }.toString()
        raw("PATCH", "/api/items/$itemId/media", body)
    }

    /** One file selected for upload: name/size plus a fresh-stream provider (content resolver). */
    class UploadFile(val name: String, val size: Long, val mime: String, val open: () -> InputStream)

    /**
     * Upload a new book via POST /api/upload (multipart).
     * Uses the user's stored ABS API key when set, else the login token.
     */
    suspend fun uploadBook(
        title: String, author: String?, series: String?, files: List<UploadFile>,
    ): Unit = withContext(Dispatchers.IO) {
        val base = store.serverUrl() ?: throw ApiException(0, "No server configured")
        val auth = store.apiKey()?.takeIf { it.isNotBlank() } ?: store.token()
            ?: throw ApiException(401, "Not logged in")
        val lib = libraries().firstOrNull() ?: throw ApiException(0, "No library on server")
        val folder = lib.folders.firstOrNull() ?: throw ApiException(0, "Library has no folders")

        val mp = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("title", title)
            .addFormDataPart("library", lib.id)
            .addFormDataPart("folder", folder.id)
        if (!author.isNullOrBlank()) mp.addFormDataPart("author", author)
        if (!series.isNullOrBlank()) mp.addFormDataPart("series", series)
        files.forEachIndexed { i, f ->
            val body = object : RequestBody() {
                override fun contentType() = f.mime.toMediaType()
                override fun contentLength() = f.size
                override fun writeTo(sink: BufferedSink) {
                    f.open().use { input ->
                        val buf = ByteArray(256 * 1024)
                        while (true) {
                            val n = input.read(buf); if (n < 0) break
                            sink.write(buf, 0, n)
                        }
                    }
                }
            }
            mp.addFormDataPart("$i", f.name, body)
        }
        val req = Request.Builder()
            .url(base.trimEnd('/') + "/api/upload")
            .header("Authorization", "Bearer $auth")
            .post(mp.build())
            .build()
        // long timeout client: big audio files
        http.newBuilder().writeTimeout(30, TimeUnit.MINUTES).readTimeout(5, TimeUnit.MINUTES).build()
            .newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw ApiException(resp.code, "Upload failed HTTP ${resp.code}: ${resp.body?.string()?.take(200)}")
                }
            }
    }

    /** Direct stream URL for one audio file of an item (token as query for ExoPlayer/Coil). */
    fun fileUrl(itemId: String, ino: String): String {
        val base = store.serverUrlBlocking()?.trimEnd('/') ?: ""
        val token = store.tokenBlocking() ?: ""
        return "$base/api/items/$itemId/file/$ino?token=$token"
    }

    fun coverUrl(itemId: String): String {
        val base = store.serverUrlBlocking()?.trimEnd('/') ?: ""
        val token = store.tokenBlocking() ?: ""
        return "$base/api/items/$itemId/cover?token=$token&width=400"
    }
}
