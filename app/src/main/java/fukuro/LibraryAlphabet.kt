package fukuro

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.Normalizer
import java.util.Locale

private val libraryLetters = ('A'..'Z').map { it.toString() } + "#"

internal fun librarySortName(item: LibraryItem, sortBy: String): String? = when (sortBy) {
    "author" -> item.media.metadata.authorName
    "narrator" -> item.media.metadata.narratorName
    else -> item.media.metadata.titleIgnorePrefix ?: item.media.metadata.title
}

private fun normalizedLibraryName(name: String?): String =
    Normalizer.normalize(name.orEmpty().trim(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .uppercase(Locale.ROOT)

private fun libraryLetter(name: String?): String =
    normalizedLibraryName(name).firstOrNull()?.takeIf { it in 'A'..'Z' }?.toString() ?: "#"

internal fun libraryAlphabetKey(name: String?): String {
    val normalized = normalizedLibraryName(name)
    // Keep numbers, symbols, other scripts and missing names together under #.
    return (if (libraryLetter(name) == "#") "1" else "0") + normalized
}

internal fun libraryAlphabetSections(items: List<LibraryItem>, sortBy: String): Map<String, List<LibraryItem>> =
    items.groupBy { libraryLetter(librarySortName(it, sortBy)) }

internal fun libraryAlphabetPositions(sections: Map<String, List<LibraryItem>>): Map<String, Int> {
    val positions = linkedMapOf<String, Int>()
    var index = 1 // The library title and search occupy the first grid item.
    sections.forEach { (letter, books) ->
        positions[letter] = index
        index += 1 + books.size // Section heading and books.
    }
    return positions
}

@Composable
internal fun LibraryAlphabetRail(
    positions: Map<String, Int>,
    activeLetter: String?,
    onLetterSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Fukuro.colors
    val select by rememberUpdatedState(onLetterSelected)
    val available by rememberUpdatedState(positions)
    Box(
        modifier.width(28.dp).fillMaxHeight(0.82f).heightIn(max = 420.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var last: String? = null
                    fun choose(y: Float) {
                        val index = (y / size.height * libraryLetters.size)
                            .toInt().coerceIn(libraryLetters.indices)
                        val letter = libraryLetters[index]
                        if (letter in available && letter != last) {
                            last = letter
                            select(letter)
                        }
                    }
                    choose(down.position.y)
                    down.consume()
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        choose(change.position.y)
                        change.consume()
                    } while (change.pressed)
                }
            },
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight()) {
            libraryLetters.forEach { letter ->
                val enabled = letter in positions
                val active = letter == activeLetter
                Box(
                    Modifier.fillMaxWidth().weight(1f)
                        .semantics {
                            if (enabled) onClick { select(letter); true }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        letter,
                        fontSize = 11.sp,
                        lineHeight = 11.sp,
                        color = when {
                            active -> colors.accent
                            enabled -> colors.onBackground
                            else -> colors.tertiaryText.copy(alpha = 0.45f)
                        },
                    )
                }
            }
        }
    }
}
