package fukuro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryGroupsTest {
    private fun book(id: String, title: String, series: String? = null, sequence: String? = null) =
        LibraryItem(
            id = id,
            media = Media(metadata = Metadata(
                title = title,
                series = if (series == null) emptyList() else listOf(SeriesRef(name = series, sequence = sequence)),
            )),
        )

    @Test
    fun groupsAtFirstMatchingBookAndOrdersBySequence() {
        val books = listOf(
            book("2", "Second", "Mistborn", "2"),
            book("x", "Standalone"),
            book("1", "First", "Mistborn", "1"),
        )
        val groups = libraryGroups(books, true)
        assertEquals(2, groups.size)
        assertEquals("Mistborn", groups[0].seriesName)
        assertEquals(listOf("1", "2"), groups[0].books.map { it.id })
        assertNull(groups[1].seriesKey)
    }

    @Test
    fun leavesBooksSeparateWhenDisabledOrSeriesHasOneBook() {
        val books = listOf(book("1", "First", "Series", "1"), book("2", "Second", "Series", "2"))
        assertEquals(listOf("1", "2"), libraryGroups(books, false).map { it.first.id })
        assertNull(libraryGroups(books.take(1), true).single().seriesKey)
    }
}
