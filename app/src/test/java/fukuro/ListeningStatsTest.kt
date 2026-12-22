package fukuro

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class ListeningStatsTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    @Test
    fun `daily totals load even when unused session metadata varies`() {
        val stats = json.decodeFromString<ListeningStats>(
            """{
                "totalTime": 120,
                "days": {"2026-12-21": 45, "2026-12-22": 75},
                "items": {"book": {"mediaMetadata": {"author": {"name": "Author"}}}},
                "recentSessions": [{"displayAuthor": null}],
                "dayOfWeek": {"Tuesday": 75},
                "today": 75
            }"""
        )

        assertEquals(120.0, stats.totalTime, 0.001)
        assertEquals(45.0, stats.days["2026-12-21"]!!, 0.001)
        assertEquals(75.0, stats.days["2026-12-22"]!!, 0.001)
    }
}
