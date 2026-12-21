package fukuro

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class ListeningHistoryTest {
    private val zone = ZoneOffset.UTC
    private val oldDay = "2026-09-10"
    private val newDay = "2026-12-15"
    private val started = Instant.parse("2026-09-10T12:00:00Z").toEpochMilli()

    private fun session(synced: Double = 0.0, daily: Map<String, Double> = emptyMap()) =
        LocalListeningSession("local-session", "book-1", "Book", startedAt = started,
            updatedAt = started, timeListening = 3600.0, syncedTimeListening = synced,
            dailySeconds = daily)

    @Test
    fun keepsFukuroAndAbsHistory() {
        val result = mergeListeningDays(mapOf(newDay to 7200.0), emptyList(),
            mapOf(oldDay to 5400.0), listOf(session()), zone = zone)
        assertEquals(mapOf(oldDay to 5400.0, newDay to 7200.0), result)
    }

    @Test
    fun keepsAcknowledgedLocalSessionMissingFromServer() {
        val result = mergeListeningDays(mapOf(newDay to 7200.0), emptyList(),
            emptyMap(), listOf(session(3600.0)), zone = zone)
        assertEquals(mapOf(oldDay to 3600.0, newDay to 7200.0), result)
    }

    @Test
    fun doesNotCountSameSessionTwice() {
        val remote = ListeningSession(id = "local-session", timeListening = 1800.0)
        val result = mergeListeningDays(mapOf(oldDay to 1800.0), listOf(remote),
            mapOf(oldDay to 3600.0), listOf(session()), zone = zone)
        assertEquals(mapOf(oldDay to 3600.0), result)
    }

    @Test
    fun partialServerHistoryDoesNotDoubleCountAcknowledgedListening() {
        val result = mergeListeningDays(mapOf(oldDay to 3600.0, newDay to 7200.0), emptyList(),
            emptyMap(), listOf(session(3600.0)), zone = zone, completeServerHistory = false)
        assertEquals(mapOf(oldDay to 3600.0, newDay to 7200.0), result)
    }

    @Test
    fun syncedSessionKeepsActualLocalDaysEvenIfAbsGroupsItOnAnotherDay() {
        val nextDay = "2026-09-11"
        val local = session(3600.0, mapOf(oldDay to 300.0, nextDay to 3300.0))
        val remote = ListeningSession(id = local.id, timeListening = 3600.0, date = nextDay)
        val result = mergeListeningDays(mapOf(nextDay to 3600.0), listOf(remote),
            emptyMap(), listOf(local), zone = zone)
        assertEquals(mapOf(oldDay to 300.0, nextDay to 3300.0), result)
    }

    @Test
    fun acknowledgmentLeavesListeningOnCorrectDaysAcrossMidnight() {
        val nextDay = "2026-09-11"
        val local = session(daily = mapOf(oldDay to 300.0, nextDay to 3300.0))
        assertEquals(mapOf(oldDay to 0.0, nextDay to 3000.0), local.remainingDays(600.0, zone))
    }
}
