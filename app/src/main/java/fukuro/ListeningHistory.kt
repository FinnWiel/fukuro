package fukuro

import java.time.Instant
import java.time.ZoneId

internal fun LocalListeningSession.recordedDays(zone: ZoneId): Map<String, Double> {
    if (dailySeconds.isNotEmpty()) return dailySeconds
    val day = Instant.ofEpochMilli(startedAt).atZone(zone).toLocalDate().toString()
    return mapOf(day to timeListening)
}

/** The part of each day's local listening that still needs to be represented. */
internal fun LocalListeningSession.remainingDays(
    representedSeconds: Double,
    zone: ZoneId,
): Map<String, Double> {
    var represented = representedSeconds.coerceAtLeast(0.0)
    return recordedDays(zone).toSortedMap().mapValues { (_, seconds) ->
        val covered = minOf(seconds, represented)
        represented -= covered
        seconds - covered
    }
}

/** Older Fukuro builds kept daily totals even after their session history was trimmed. */
internal fun legacyListeningDays(
    localDays: Map<String, Double>,
    localSessions: List<LocalListeningSession>,
    zone: ZoneId,
): Map<String, Double> {
    val remaining = localDays.toMutableMap()
    localSessions.forEach { session ->
        session.remainingDays(session.syncedTimeListening, zone).forEach { (day, seconds) ->
            remaining[day] = ((remaining[day] ?: 0.0) - seconds).coerceAtLeast(0.0)
        }
    }
    return remaining.filterValues { it > 0.0 }
}

internal fun mergeListeningDays(
    serverDays: Map<String, Double>,
    serverSessions: List<ListeningSession>,
    localDays: Map<String, Double>,
    localSessions: List<LocalListeningSession>,
    zone: ZoneId = ZoneId.systemDefault(),
    completeServerHistory: Boolean = true,
): Map<String, Double> {
    val merged = serverDays.toMutableMap()
    val remoteById = serverSessions.associateBy { it.id }
    val localById = localSessions.associateBy { it.id }
    val remoteDates = remoteById.mapNotNull { (id, remote) ->
        val day = remote.date.takeIf { it.isNotBlank() } ?: (remote.startedAt.takeIf { it > 0 }
            ?: localById[id]?.startedAt)?.let {
            Instant.ofEpochMilli(it).atZone(zone).toLocalDate().toString()
        }
        day?.let { id to it }
    }.toMap()
    val unattributed = serverDays.toMutableMap()
    val sessionDays = mutableMapOf<String, Double>()
    remoteById.forEach { (id, remote) ->
        val day = remoteDates[id] ?: return@forEach
        sessionDays[day] = (sessionDays[day] ?: 0.0) + remote.timeListening
    }
    sessionDays.forEach { (day, seconds) ->
        merged[day] = maxOf(merged[day] ?: 0.0, seconds)
        unattributed[day] = ((unattributed[day] ?: 0.0) - seconds).coerceAtLeast(0.0)
    }
    fun add(days: Map<String, Double>) {
        days.forEach { (day, seconds) ->
            if (seconds > 0.0) merged[day] = (merged[day] ?: 0.0) + seconds
        }
    }
    add(legacyListeningDays(localDays, localSessions, zone))

    localSessions.forEach { session ->
        val remote = remoteById[session.id]
        val represented = remote?.timeListening ?: 0.0
        val missing = session.remainingDays(represented, zone).toMutableMap()
        if (!completeServerHistory) {
            // An aggregate may include a session whose page was unavailable. Reserve only
            // previously acknowledged time that could be part of the unaccounted total.
            val pending = session.remainingDays(maxOf(represented, session.syncedTimeListening), zone)
            missing.forEach { (day, seconds) ->
                val covered = minOf((seconds - (pending[day] ?: 0.0)).coerceAtLeast(0.0),
                    unattributed[day] ?: 0.0)
                missing[day] = seconds - covered
                unattributed[day] = ((unattributed[day] ?: 0.0) - covered).coerceAtLeast(0.0)
            }
        }
        val remoteDay = remoteDates[session.id]
        if (remoteDay != null) {
            // ABS assigns a whole session to one date. Restore Fukuro's actual day
            // split for the overlapping time, without adding the session twice.
            val covered = minOf(represented, session.timeListening)
            merged[remoteDay] = ((merged[remoteDay] ?: 0.0) - covered).coerceAtLeast(0.0)
            val uncovered = session.remainingDays(covered, zone)
            session.recordedDays(zone).forEach { (day, seconds) ->
                val representedOnDay = seconds - (uncovered[day] ?: 0.0)
                missing[day] = (missing[day] ?: 0.0) + representedOnDay
            }
        }
        add(missing)
    }
    return merged.filterValues { it > 0.0 }
}
