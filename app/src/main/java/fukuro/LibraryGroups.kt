package fukuro

import java.util.Locale

/** A series appears at the first matching book's position in the current sort. */
internal data class LibraryGroup(
    val first: LibraryItem,
    val seriesName: String? = null,
    val seriesKey: String? = null,
    val books: List<LibraryItem> = emptyList(),
)

private fun primarySeries(item: LibraryItem): Pair<String, String?>? {
    val ref = item.media.metadata.series.firstOrNull { it.name.isNotBlank() }
    if (ref != null) return ref.name.trim() to ref.sequence
    val name = item.media.metadata.seriesName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val match = Regex("""^(.*?)\s+#([\d.]+)$""").matchEntire(name)
    return if (match != null) match.groupValues[1] to match.groupValues[2] else name to null
}

internal fun libraryGroups(items: List<LibraryItem>, groupSeries: Boolean): List<LibraryGroup> {
    if (!groupSeries) return items.map { LibraryGroup(it) }
    fun key(item: LibraryItem) = primarySeries(item)?.first?.lowercase(Locale.ROOT)
    val bySeries = items.mapNotNull { item -> key(item)?.let { it to item } }.groupBy({ it.first }, { it.second })
    val emitted = mutableSetOf<String>()
    return buildList {
        items.forEach { item ->
            val key = key(item)
            val books = bySeries[key]
            if (key == null || books == null || books.size < 2) {
                add(LibraryGroup(item))
            } else if (emitted.add(key)) {
                val ordered = books.sortedWith(
                    compareBy<LibraryItem> { primarySeries(it)?.second?.toDoubleOrNull() ?: Double.MAX_VALUE }
                        .thenBy { libraryAlphabetKey(it.media.metadata.title) }
                )
                add(LibraryGroup(item, primarySeries(item)?.first, key, ordered))
            }
        }
    }
}
