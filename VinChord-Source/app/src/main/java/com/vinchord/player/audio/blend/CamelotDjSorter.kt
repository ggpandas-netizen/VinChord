package com.vinchord.player.audio.blend

import com.vinchord.player.data.local.TrackEntity
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Clean-room MIT Camelot Wheel + Two-Wave Energy Arc DJ playlist sorter with deterministic
 * simulated annealing (ported from MIT `smixs/dj-mix` `src/core.js`).
 */
data class CamelotKey(val number: Int, val letter: Char) {
    override fun toString(): String = "$number$letter"
}

object CamelotDjSorter {

    private val KEY_TO_CAMELOT: Map<String, CamelotKey> = mapOf(
        "abm" to CamelotKey(1, 'A'), "g#m" to CamelotKey(1, 'A'),
        "ebm" to CamelotKey(2, 'A'), "d#m" to CamelotKey(2, 'A'),
        "bbm" to CamelotKey(3, 'A'), "a#m" to CamelotKey(3, 'A'),
        "fm" to CamelotKey(4, 'A'),
        "cm" to CamelotKey(5, 'A'),
        "gm" to CamelotKey(6, 'A'),
        "dm" to CamelotKey(7, 'A'),
        "am" to CamelotKey(8, 'A'),
        "em" to CamelotKey(9, 'A'),
        "bm" to CamelotKey(10, 'A'),
        "f#m" to CamelotKey(11, 'A'), "gbm" to CamelotKey(11, 'A'),
        "c#m" to CamelotKey(12, 'A'), "dbm" to CamelotKey(12, 'A'),
        "b" to CamelotKey(1, 'B'), "cb" to CamelotKey(1, 'B'),
        "f#" to CamelotKey(2, 'B'), "gb" to CamelotKey(2, 'B'),
        "db" to CamelotKey(3, 'B'), "c#" to CamelotKey(3, 'B'),
        "ab" to CamelotKey(4, 'B'), "g#" to CamelotKey(4, 'B'),
        "eb" to CamelotKey(5, 'B'), "d#" to CamelotKey(5, 'B'),
        "bb" to CamelotKey(6, 'B'), "a#" to CamelotKey(6, 'B'),
        "f" to CamelotKey(7, 'B'),
        "c" to CamelotKey(8, 'B'),
        "g" to CamelotKey(9, 'B'),
        "d" to CamelotKey(10, 'B'),
        "a" to CamelotKey(11, 'B'),
        "e" to CamelotKey(12, 'B')
    )

    fun parseKey(raw: String?): CamelotKey? {
        if (raw.isNullOrBlank()) return null
        val clean = raw.trim()
            .replace(" minor", "m", ignoreCase = true)
            .replace(" min", "m", ignoreCase = true)
            .replace(" major", "", ignoreCase = true)
            .replace(" maj", "", ignoreCase = true)
            .replace(" ", "")
        val camMatch = Regex("^([1-9]|1[0-2])([aAbB])$").matchEntire(clean)
        if (camMatch != null) {
            return CamelotKey(camMatch.groupValues[1].toInt(), camMatch.groupValues[2][0].uppercaseChar())
        }
        return KEY_TO_CAMELOT[clean.lowercase()]
    }

    /**
     * Exact `dj-mix` Camelot wheel transition cost (0.0 = same key, 0.1 = ±1 or relative,
     * 0.35 = +2 boost, 0.4 = diagonal, 2.0 = off-wheel clash).
     */
    fun harmonicCost(from: CamelotKey?, to: CamelotKey?): Double {
        if (from == null && to == null) return 1.0
        if (from == null || to == null) return 0.5
        val diff = ((to.number - from.number) % 12 + 12) % 12
        val circDist = min(diff, 12 - diff)
        val sameRing = from.letter == to.letter
        return when {
            circDist == 0 -> if (sameRing) 0.0 else 0.10
            circDist == 1 && sameRing -> 0.10
            circDist == 1 -> 0.40
            diff == 2 && sameRing -> 0.35
            else -> 2.0
        }
    }

    /**
     * Exact `dj-mix` two-wave DJ energy arc over normalized set position x in [0, 1]:
     * calm opening -> wave 1 -> dip -> higher wave 2 -> cool-down.
     */
    fun targetEnergyAt(progress: Double): Double {
        val x = progress.coerceIn(0.0, 1.0)
        return (0.15 + 0.7 * x + 0.15 * sin(x * 4.0 * PI - PI / 2.0)).coerceIn(0.0, 1.0)
    }

    private fun baseTitle(track: TrackEntity): String =
        track.title.lowercase().replace(Regex("\\s*[-(\\[].*$"), "").trim()

    private fun mainArtist(track: TrackEntity): String =
        track.artist.lowercase().trim()

    /**
     * Deterministic simulated annealing DJ set optimizer (ported from MIT `smixs/dj-mix`).
     * Preserves [anchorFirstTrackId] at index 0 when specified (e.g., reordering upcoming queue live).
     */
    fun sortPlaylist(
        tracks: List<TrackEntity>,
        summaries: Map<Long, AutoMixTrackSummary>,
        anchorFirstTrackId: Long? = null,
        steps: Int = 45_000
    ): List<TrackEntity> {
        val n = tracks.size
        if (n <= 2) return tracks

        val keys = Array(n) { parseKey(summaries[tracks[it].id]?.keyLabel) }
        val bpms = DoubleArray(n) { summaries[tracks[it].id]?.bpm ?: 0.0 }
        val titles = Array(n) { baseTitle(tracks[it]) }
        val artists = Array(n) { mainArtist(tracks[it]) }

        // Energy rank [0..1] across the playlist (from BeatWeave RMS loudness)
        val energyRank = DoubleArray(n) { 0.5 }
        val withEnergy = tracks.indices
            .mapNotNull { i -> summaries[tracks[i].id]?.loudnessDb?.let { db -> db to i } }
            .sortedBy { it.first }
        if (withEnergy.size > 1) {
            // Tracks with identical measured loudness are tied, not distinct energy ranks.
            // Assign the group's average rank so stable input order does not create an
            // artificial energy penalty that can defeat artist/key transition quality.
            var groupStart = 0
            while (groupStart < withEnergy.size) {
                var groupEnd = groupStart + 1
                val groupDb = withEnergy[groupStart].first
                while (groupEnd < withEnergy.size &&
                    abs(withEnergy[groupEnd].first - groupDb) <= 1e-6
                ) {
                    groupEnd++
                }
                val averageRank = (groupStart + groupEnd - 1) / 2.0
                val normalizedRank = averageRank / (withEnergy.size - 1).toDouble()
                for (rankIndex in groupStart until groupEnd) {
                    energyRank[withEnergy[rankIndex].second] = normalizedRank
                }
                groupStart = groupEnd
            }
        }

        val order = tracks.indices.sortedBy { energyRank[it] }.toIntArray()
        val lockedFirst = anchorFirstTrackId != null
        if (lockedFirst) {
            val anchorPos = order.indexOfFirst { tracks[it].id == anchorFirstTrackId }
            if (anchorPos > 0) {
                val tmp = order[0]
                order[0] = order[anchorPos]
                order[anchorPos] = tmp
            }
        }

        val denom = (n - 1).coerceAtLeast(1).toDouble()
        fun localCost(pos: Int): Double {
            val cur = order[pos]
            var c = 1.5 * abs(energyRank[cur] - targetEnergyAt(pos / denom))
            if (pos > 0) {
                val prev = order[pos - 1]
                c += harmonicCost(keys[prev], keys[cur])
                val b1 = bpms[prev]
                val b2 = bpms[cur]
                if (b1 > 40.0 && b2 > 40.0) {
                    val folded = SpotifyAutoMixPlanner.foldBpmOctave(b1, b2)
                    c += 0.15 * max(0.0, abs(folded - b1) - 2.0)
                }
                if (titles[prev].isNotBlank() && titles[prev] == titles[cur]) {
                    c += 1.5
                } else if (artists[prev].isNotBlank() && artists[prev] == artists[cur]) {
                    c += 0.5
                }
            }
            return c
        }

        // Deterministic Park-Miller LCG (same PRNG family as dj-mix)
        var seed = 1L
        fun rnd(): Double {
            seed = (seed * 16_807L) % 2_147_483_647L
            return (seed - 1L).toDouble() / 2_147_483_646.0
        }

        val minIdx = if (lockedFirst) 1 else 0
        val span = n - minIdx
        if (span >= 2) {
            val touched = IntArray(4)
            for (s in 0 until steps) {
                val temp = 0.003.pow(s.toDouble() / steps.toDouble())
                val i = minIdx + (rnd() * span).toInt().coerceIn(0, span - 1)
                val j = minIdx + (rnd() * span).toInt().coerceIn(0, span - 1)
                if (i == j) continue

                var tLen = 0
                fun addUnique(k: Int) {
                    if (k >= n) return
                    for (m in 0 until tLen) if (touched[m] == k) return
                    touched[tLen++] = k
                }
                addUnique(i); addUnique(i + 1); addUnique(j); addUnique(j + 1)

                var before = 0.0
                for (m in 0 until tLen) before += localCost(touched[m])

                val tmp = order[i]; order[i] = order[j]; order[j] = tmp

                var after = 0.0
                for (m in 0 until tLen) after += localCost(touched[m])

                val delta = after - before
                if (delta > 0.0 && rnd() > exp(-delta / temp)) {
                    val rev = order[i]; order[i] = order[j]; order[j] = rev
                }
            }
        }

        return order.map { tracks[it] }
    }
}
