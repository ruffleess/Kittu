package io.github.ruffleess.kittu.data

import io.github.ruffleess.kittu.innertube.Song
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId

@Serializable
data class SongTime(val ms: Long = 0, val plays: Int = 0) {
    operator fun plus(other: SongTime) = SongTime(ms + other.ms, plays + other.plays)
}

@Serializable
data class DayStats(val songs: Map<String, SongTime> = emptyMap(), val hours: List<Long> = emptyList()) {
    val totalMs: Long get() = songs.values.sumOf { it.ms }
}

@Serializable
data class StatsData(val days: Map<Long, DayStats> = emptyMap(), val songs: Map<String, Song> = emptyMap())

object Stats : JsonStore<StatsData>("stats.json", StatsData.serializer(), StatsData()) {
    private val lock = Any()
    private val pendingSongs = mutableMapOf<Long, MutableMap<String, SongTime>>()
    private val pendingHours = mutableMapOf<Long, LongArray>()
    private val pendingMeta = mutableMapOf<String, Song>()

    fun listened(song: Song, ms: Long, now: Long = System.currentTimeMillis()) = add(song, SongTime(ms = ms), now)

    fun played(song: Song, now: Long = System.currentTimeMillis()) = add(song, SongTime(plays = 1), now)

    private fun add(song: Song, time: SongTime, now: Long) {
        if (!Prefs.state.value.saveHistory) return
        val moment = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
        val day = moment.toLocalDate().toEpochDay()
        synchronized(lock) {
            val songs = pendingSongs.getOrPut(day) { mutableMapOf() }
            songs[song.id] = (songs[song.id] ?: SongTime()) + time
            if (time.ms > 0) pendingHours.getOrPut(day) { LongArray(24) }[moment.hour] += time.ms
            pendingMeta[song.id] = song
        }
    }

    fun flush() {
        val songs: Map<Long, Map<String, SongTime>>
        val hours: Map<Long, LongArray>
        val meta: Map<String, Song>
        synchronized(lock) {
            if (pendingSongs.isEmpty()) return
            songs = pendingSongs.mapValues { it.value.toMap() }
            hours = pendingHours.toMap()
            meta = pendingMeta.toMap()
            pendingSongs.clear()
            pendingHours.clear()
            pendingMeta.clear()
        }
        update { data -> merge(data, songs, hours, meta) }
    }

    fun merge(data: StatsData, songs: Map<Long, Map<String, SongTime>>, hours: Map<Long, LongArray>, meta: Map<String, Song>): StatsData {
        val days = data.days.toMutableMap()
        for ((day, added) in songs) {
            val current = days[day] ?: DayStats()
            val merged = current.songs.toMutableMap()
            added.forEach { (id, time) -> merged[id] = (merged[id] ?: SongTime()) + time }
            val extra = hours[day]
            val hourList = List(24) { (current.hours.getOrNull(it) ?: 0L) + (extra?.get(it) ?: 0L) }
            days[day] = DayStats(merged, hourList)
        }
        return StatsData(days, data.songs + meta)
    }

    fun clear() {
        synchronized(lock) {
            pendingSongs.clear()
            pendingHours.clear()
            pendingMeta.clear()
        }
        set(StatsData())
    }
}
