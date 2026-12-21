package fukuro

import kotlinx.serialization.Serializable

/** One user-selected card on the mixed Custom Home shelf. */
@Serializable
data class CustomShelfEntry(
    val type: String,
    val id: String,
    val title: String,
)

@Serializable
data class LoginResponse(val user: AbsUser)

@Serializable
data class AbsUser(
    val id: String = "",
    val username: String = "",
    val token: String = "",
    val type: String = "user",
    val permissions: AbsUserPermissions = AbsUserPermissions(),
)

@Serializable
data class AbsUserPermissions(
    val download: Boolean = true,
    val update: Boolean = true,
    val delete: Boolean = false,
    val upload: Boolean = false,
    val accessAllLibraries: Boolean = true,
    val accessAllTags: Boolean = true,
    val accessExplicitContent: Boolean = true,
)

@Serializable
data class UsersResponse(val users: List<AbsUser> = emptyList())

@Serializable
data class OnlineUsersResponse(
    val usersOnline: List<AbsOnlineUser> = emptyList(),
    val openSessions: List<AbsOpenSession> = emptyList(),
)

@Serializable
data class AbsOnlineUser(
    val id: String = "",
    val username: String = "",
    val type: String = "user",
    val lastSeen: Long? = null,
)

@Serializable
data class AbsOpenSession(
    val id: String = "",
    val userId: String = "",
    val libraryItemId: String = "",
    val displayTitle: String = "",
    val displayAuthor: String = "",
    val updatedAt: Long = 0L,
)

@Serializable
data class LibrariesResponse(val libraries: List<AbsLibrary>)

@Serializable
data class AbsLibrary(
    val id: String,
    val name: String,
    val mediaType: String = "book",
    val provider: String = "google",
    val folders: List<LibFolder> = emptyList(),
)

@Serializable
data class AbsBookMatch(
    val id: String? = null,
    val title: String = "",
    val subtitle: String? = null,
    val author: String? = null,
    val publisher: String? = null,
    val publishedYear: String? = null,
    val description: String? = null,
    val cover: String? = null,
    val isbn: String? = null,
    val asin: String? = null,
    val language: String? = null,
    val genres: List<String>? = null,
    val tags: List<String>? = null,
    val matchConfidence: Double? = null,
)

data class MetadataMatchReview(
    val item: LibraryItem,
    val provider: String,
    val suggestion: AbsBookMatch,
    val replaceExisting: Boolean = false,
)

enum class MatchField(val label: String) {
    TITLE("Title"), SUBTITLE("Subtitle"), AUTHOR("Author"), GENRES("Genres"), TAGS("Tags"),
    DESCRIPTION("Description"), PUBLISHER("Publisher"), YEAR("Year"), ISBN("ISBN"),
    ASIN("ASIN"), LANGUAGE("Language"), COVER("Cover"),
}

/** The exact fields the match would add or replace, before the user selects a subset. */
fun proposedMatchFields(review: MetadataMatchReview): Set<MatchField> {
    val current = review.item.media.metadata
    val suggestion = review.suggestion
    fun changed(old: String?, new: String?): Boolean =
        !new.isNullOrBlank() && (old.isNullOrBlank() ||
            (review.replaceExisting && !old.trim().equals(new.trim(), ignoreCase = true)))
    fun changedList(old: List<String>, new: List<String>?): Boolean =
        !new.isNullOrEmpty() && (old.isEmpty() ||
            (review.replaceExisting && old.map { it.trim().lowercase() }.toSet() !=
                new.map { it.trim().lowercase() }.toSet()))
    return buildSet {
        if (changed(current.title, suggestion.title)) add(MatchField.TITLE)
        if (changed(current.subtitle, suggestion.subtitle)) add(MatchField.SUBTITLE)
        if (changed(current.authorName, suggestion.author)) add(MatchField.AUTHOR)
        if (changedList(current.genres, suggestion.genres)) add(MatchField.GENRES)
        if (changedList(review.item.tags, suggestion.tags)) add(MatchField.TAGS)
        if (changed(current.description, suggestion.description)) add(MatchField.DESCRIPTION)
        if (changed(current.publisher, suggestion.publisher)) add(MatchField.PUBLISHER)
        if (changed(current.publishedYear, suggestion.publishedYear)) add(MatchField.YEAR)
        if (changed(current.isbn, suggestion.isbn)) add(MatchField.ISBN)
        if (changed(current.asin, suggestion.asin)) add(MatchField.ASIN)
        if (changed(current.language, suggestion.language)) add(MatchField.LANGUAGE)
        if (review.item.media.coverPath.isNullOrBlank() && !suggestion.cover.isNullOrBlank()) {
            add(MatchField.COVER)
        }
    }
}

@Serializable
data class AbsTasksResponse(val tasks: List<AbsTask> = emptyList())

@Serializable
data class AbsTask(
    val id: String = "",
    val action: String = "",
    val data: AbsTaskData = AbsTaskData(),
)

@Serializable
data class AbsTaskData(val libraryId: String = "")

@Serializable
data class LibFolder(val id: String = "", val fullPath: String = "")

@Serializable
data class SeriesListResponse(val results: List<AbsSeries> = emptyList())

@Serializable
data class AuthorsResponse(val authors: List<AbsAuthor> = emptyList())

@Serializable
data class AbsAuthor(
    val id: String = "",
    val name: String = "",
    val imagePath: String? = null,
    val numBooks: Int = 0,
)

@Serializable
data class AbsSeries(
    val id: String = "",
    val name: String = "",
    val books: List<LibraryItem> = emptyList(),
)

@Serializable
data class ItemsResponse(val results: List<LibraryItem>, val total: Int = 0)

@Serializable
data class LibraryItem(
    val id: String,
    val libraryId: String = "",
    val relPath: String = "",
    val addedAt: Long = 0,
    val media: Media = Media(),
) {
    /** ABS stores book tags on media, not on the library item itself. */
    val tags: List<String> get() = media.tags
}

@Serializable
data class Media(
    val metadata: Metadata = Metadata(),
    val coverPath: String? = null,
    val tags: List<String> = emptyList(),
    val duration: Double = 0.0,
    val numAudioFiles: Int = 0,
    val audioFiles: List<AudioFile> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
)

@Serializable
data class Chapter(
    val id: Int = 0,
    val start: Double = 0.0,
    val end: Double = 0.0,
    val title: String = "",
)

@Serializable
data class Metadata(
    val title: String? = null,
    val titleIgnorePrefix: String? = null,
    val subtitle: String? = null,
    val authorName: String? = null,
    val seriesName: String? = null,
    val series: List<SeriesRef> = emptyList(),
    val narratorName: String? = null,
    val description: String? = null,
    val publisher: String? = null,
    val publishedYear: String? = null,
    val genres: List<String> = emptyList(),
    val isbn: String? = null,
    val asin: String? = null,
    val language: String? = null,
)

@Serializable
data class SeriesRef(val id: String = "", val name: String = "", val sequence: String? = null)

@Serializable
data class AudioFile(
    val index: Int = 0,
    val ino: String = "",
    val duration: Double = 0.0,
    val metadata: FileMeta = FileMeta(),
)

@Serializable
data class FileMeta(val filename: String = "", val size: Long = 0)

@Serializable
data class MediaProgress(
    val id: String = "",
    val libraryItemId: String = "",
    val duration: Double = 0.0,
    val progress: Double = 0.0, // 0..1
    val currentTime: Double = 0.0,
    val isFinished: Boolean = false,
    val lastUpdate: Long = 0, // epoch ms; orders Continue Listening
)

/**
 * A position kept on the device. The device is the source that always answers — the
 * server only knows what it has been told, and offline it is told nothing — so every
 * position is written here first and pushed up when there is a connection. [updatedAt]
 * is what decides the winner against the server's own `lastUpdate`.
 */
@Serializable
data class LocalProgress(
    val pos: Double = 0.0,
    val updatedAt: Long = 0L,
    val finished: Boolean = false,
)

/** A small on-device audit trail for diagnosing unexpected resume positions. */
@Serializable
data class ProgressHistoryEntry(
    val itemId: String,
    val position: Double,
    val recordedAt: Long,
    val source: String,
    val previousPosition: Double? = null,
    val finished: Boolean = false,
)

@Serializable
data class MeResponse(
    val id: String = "",
    val username: String = "",
    val type: String = "user",
    val permissions: AbsUserPermissions = AbsUserPermissions(),
    val mediaProgress: List<MediaProgress> = emptyList(),
)

/** Aggregate returned by Audiobookshelf's /api/me/listening-stats endpoint. Times are seconds. */
@Serializable
data class ListeningStats(
    val totalTime: Double = 0.0,
    val items: Map<String, ListeningItemStat> = emptyMap(),
    val days: Map<String, Double> = emptyMap(),
    val dayOfWeek: Map<String, Double> = emptyMap(),
    val today: Double = 0.0,
    val recentSessions: List<ListeningSession> = emptyList(),
)

@Serializable
data class ListeningItemStat(
    val id: String = "",
    val timeListening: Double = 0.0,
    val mediaMetadata: ListeningMetadata = ListeningMetadata(),
)

@Serializable
data class ListeningMetadata(
    val title: String? = null,
    val author: String? = null,
    val authorName: String? = null,
)

@Serializable
data class ListeningSession(
    val id: String = "",
    val libraryItemId: String = "",
    val displayTitle: String = "",
    val displayAuthor: String = "",
    val timeListening: Double = 0.0,
    val date: String = "",
    val startedAt: Long = 0L,
    val updatedAt: Long = 0L,
)

@Serializable
data class ListeningSessionsResponse(
    val total: Int = 0,
    val sessions: List<ListeningSession> = emptyList(),
)

/** A session measured by Fukuro itself; needed because raw-file playback does not create an ABS session. */
@Serializable
data class LocalListeningSession(
    val id: String,
    val itemId: String,
    val title: String,
    val author: String = "",
    val startedAt: Long,
    val updatedAt: Long,
    val timeListening: Double,
    val syncedTimeListening: Double = 0.0,
    val libraryId: String = "",
    val duration: Double = 0.0,
    val startTime: Double = 0.0,
    val currentTime: Double = 0.0,
    val dailySeconds: Map<String, Double> = emptyMap(),
)

@Serializable
data class SyncLocalSessionResult(
    val id: String = "",
    val success: Boolean = false,
    val error: String? = null,
)

@Serializable
data class SyncLocalSessionsResponse(val results: List<SyncLocalSessionResult> = emptyList())
