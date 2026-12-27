package com.cybai.musicplayer.recommend

import com.cybai.musicplayer.data.LibraryIndex
import com.cybai.musicplayer.data.PlayEvent
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.mood.Mood
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

enum class SectionStyle { MIX, SPEED_DIAL, QUICK_PICKS, CARDS }

/** What the listener asked autoplay to lean towards. */
enum class RadioTuning(val label: String) {
    ALL("All"), SIMILAR("More like this"), CALMER("Calmer"), UPBEAT("More upbeat")
}

/** [reasons] maps song id to a short "why this" line, such as "You often play this in the evening". */
data class HomeSection(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val style: SectionStyle,
    val songs: List<Song>,
    val reasons: Map<Long, String> = emptyMap()
)

data class ListeningMoment(val nowMs: Long, val hourOfDay: Int, val dayOfWeek: Int)

/** Pure and deterministic: same inputs and seed, same output. */
object Recommender {
    /** Never returns an empty section. [mood] null means "all". */
    fun home(songs: List<Song>, events: List<PlayEvent>, moment: ListeningMoment, mood: Mood?, seed: Long): List<HomeSection> {
        val taste = TasteModel(songs, events, moment, seed)
        val pool = if (mood == null) taste.profiles else taste.profiles.filter { mood in it.moods }
        if (pool.isEmpty()) return emptyList()

        val quickPicks = quickPicks(pool, taste)
        val candidates = listOfNotNull(
            speedDial(pool),
            quickPicks,
            aroundNow(pool, taste),
            moreFromArtist(pool, taste),
            rediscover(pool, taste),
            notPlayedYet(pool, taste),
            recentlyAdded(pool, taste)
        ) + if (mood == null) moodMixes(pool, taste) else emptyList()

        val kept = mutableListOf(quickPicks)
        for (section in candidates) {
            if (section !== quickPicks && kept.none { nearDuplicate(it, section) }) kept += section
        }
        return candidates.filter { candidate -> kept.any { it === candidate } }
    }

    /** One tap of music for this part of the day. Null when the library is too small to choose from. */
    fun momentMix(songs: List<Song>, events: List<PlayEvent>, moment: ListeningMoment, seed: Long): HomeSection? {
        val taste = TasteModel(songs, events, moment, seed)
        val part = taste.dayPart
        val pool = taste.profiles.filter { !it.disliked }
        val fitting = pool.filter { it.heardThisDayPart >= 2 || it.moods.any(part.moods::contains) }
        val habits = fitting.count { it.heardThisDayPart >= 2 }
        val (from, subtitle) = when {
            fitting.size < MIN_MIX -> pool to "Songs picked for right now"
            habits * 2 >= fitting.size -> fitting to "What you usually play ${part.phrase}"
            else -> fitting to part.mixText
        }
        if (from.size < MIN_MIX) return null
        val ranked = from.map { Ranked(it, it.score + it.jitter + if (it.heardThisDayPart >= 2) 0.5 else 0.0) }
        return HomeSection(
            "moment_mix", "Your ${part.name.lowercase(Locale.ROOT)} mix", subtitle, SectionStyle.MIX,
            pickVaried(ranked, MIX_SONGS).map { it.song }
        )
    }

    /** Songs that go well after [current], best first, without [exclude]. */
    fun radio(
        current: Song, songs: List<Song>, events: List<PlayEvent>, moment: ListeningMoment,
        exclude: Set<Long>, limit: Int, seed: Long, tuning: RadioTuning = RadioTuning.ALL
    ): List<Song> {
        if (limit <= 0) return emptyList()
        // The current song may already be gone from the library but still be playing.
        val taste = TasteModel(songs + current, events, moment, seed)
        val now = taste.profiles.first { it.song.id == current.id }
        val nowTags = tagsOf(current)
        val together = playedTogether(current.id, events)

        val scored = taste.profiles
            .filter { it.song.id != current.id && it.song.id !in exclude }
            .map { p ->
                var likeness = energyMatch(current.energy, p.song.energy) + tempoMatch(current.tempoBpm, p.song.tempoBpm)
                if (now.artist != null && p.artist == now.artist) likeness += 0.9
                if (now.moods.isNotEmpty() && p.moods.isNotEmpty()) likeness += 0.8 * jaccard(now.moods, p.moods) - 0.2
                if (nowTags.isNotEmpty()) likeness += 0.6 * jaccard(nowTags, tagsOf(p.song))
                var score = 0.4 * p.score.coerceIn(-1.0, 3.0) + 1.5 * (together[p.song.id] ?: 0.0)
                score += when (tuning) {
                    RadioTuning.ALL -> likeness
                    RadioTuning.SIMILAR -> 2.5 * likeness
                    RadioTuning.CALMER -> 0.4 * likeness - 3 * liveliness(p)
                    RadioTuning.UPBEAT -> 0.4 * likeness + 3 * liveliness(p)
                }
                if (p.heardJustNow) score -= 0.8
                // So the radio of a song is not the same list every time.
                Ranked(p, score + p.jitter)
            }
        val middle = taste.profiles.map(::liveliness).sorted().let { it[it.size / 2] }
        val wanted = when (tuning) {
            RadioTuning.CALMER -> scored.filter { liveliness(it.profile) <= middle }
            RadioTuning.UPBEAT -> scored.filter { liveliness(it.profile) >= middle }
            else -> scored
        }
        return pickVaried(wanted, limit).map { it.song }
    }

    /** Song id to the clearest thing it shares with [current]. Songs with nothing to point at are left out. */
    fun connections(current: Song, songs: List<Song>, events: List<PlayEvent>): Map<Long, String> {
        val together = playedTogether(current.id, events)
        val artist = current.artist?.let(LibraryIndex::artistKey)
        val moods = Mood.parse(current.moods)
        return songs.filter { it.id != current.id }.mapNotNull { song ->
            val sharedMood = Mood.parse(song.moods).firstOrNull { it in moods }
            val reason = when {
                (together[song.id] ?: 0.0) >= 0.4 -> "Often played together"
                artist != null && song.artist?.let(LibraryIndex::artistKey) == artist -> "Same artist"
                tempoMatch(current.tempoBpm, song.tempoBpm) >= 0.26 -> "Similar tempo"
                energyMatch(current.energy, song.energy) >= 0.36 -> "Same energy"
                sharedMood != null -> "Same mood: ${sharedMood.label}"
                else -> null
            }
            reason?.let { song.id to it }
        }.toMap()
    }

    /** What to offer next to [current]. Sections are never empty, but there may be none. */
    fun related(current: Song, songs: List<Song>, events: List<PlayEvent>, moment: ListeningMoment, seed: Long): List<HomeSection> {
        val alike = radio(current, songs, events, moment, setOf(current.id), RELATED, seed, RadioTuning.SIMILAR)
        val taste = TasteModel(songs + current, events, moment, seed)
        val now = taste.profiles.first { it.song.id == current.id }
        val others = taste.profiles.filter { it.song.id != current.id && !it.disliked }.ranked().sortedWith(RANKING).map { it.profile }
        val sameArtist = now.artist?.let { key -> others.filter { it.artist == key } }.orEmpty()
        val mood = now.moods.maxByOrNull { mood -> others.count { mood in it.moods } }
        return listOfNotNull(
            HomeSection(
                "related_alike", "You might also like", null, SectionStyle.QUICK_PICKS, alike, connections(current, alike, events)
            ),
            now.artist?.let { key ->
                HomeSection("related_artist", "More from ${taste.nameOf(key)}", null, SectionStyle.CARDS, sameArtist.take(CARDS).map { it.song })
            },
            mood?.let {
                HomeSection(
                    "related_mood", "More ${it.label.lowercase(Locale.ROOT)} songs", null, SectionStyle.CARDS,
                    others.filter { p -> it in p.moods }.take(CARDS).map { p -> p.song }
                )
            }
        ).filter { it.songs.isNotEmpty() }
    }

    // --- Home sections ---

    private fun speedDial(pool: List<Profile>): HomeSection? {
        val songs = pool.filter { (it.finished >= 2 || it.untrackedPlays >= 3) && !it.disliked }
            .sortedWith(compareByDescending<Profile> { it.returns }.thenBy { it.song.id })
            .take(9)
        // Three tiles to a row; a row with one tile looks broken.
        return section("speed_dial", "Speed dial", SectionStyle.SPEED_DIAL, songs)
            ?.let { it.copy(songs = it.songs.take(it.songs.size / 3 * 3)) }
    }

    private fun quickPicks(pool: List<Profile>, taste: TasteModel): HomeSection {
        val fresh = pool.filterNot { it.heardJustNow }
        val picks = pickVaried(fresh.ranked(), QUICK_PICKS, surfaceUnplayed = true).toMutableList()
        // A tiny library would otherwise go blank right after being played through.
        if (picks.size < MIN_SECTION) {
            picks += pickVaried(pool.filter { it.heardJustNow }.ranked(), MIN_SECTION - picks.size)
        }
        return HomeSection(
            "quick_picks", "Quick picks", null, SectionStyle.QUICK_PICKS, picks.map { it.song }, reasons(picks, taste)
        )
    }

    private fun aroundNow(pool: List<Profile>, taste: TasteModel): HomeSection? {
        val part = taste.dayPart
        val songs = pool.filter { it.heardThisDayPart >= 2 && !it.disliked }
            .sortedWith(
                compareByDescending<Profile> { it.heardThisDayPart.toDouble() * it.heardThisDayPart / it.heard }
                    .thenByDescending { it.score }.thenBy { it.song.id }
            )
            .take(CARDS)
        return section("time_${part.name.lowercase(Locale.ROOT)}", part.title, SectionStyle.CARDS, songs, "What you usually play around now")
    }

    private fun moreFromArtist(pool: List<Profile>, taste: TasteModel): HomeSection? {
        val (artist, songs) = pool.filter { it.artist != null }.groupBy { it.artist!! }
            .filter { (artist, songs) -> songs.size >= MIN_SECTION && taste.likesArtist(artist) }
            .maxWithOrNull(compareBy({ taste.artistTaste(it.key) }, { it.key })) ?: return null
        val ordered = songs.ranked().sortedWith(RANKING).map { it.profile }.sortedBy { it.heardJustNow }
        return section("artist_$artist", "More from ${taste.nameOf(artist)}", SectionStyle.CARDS, ordered.take(CARDS))
    }

    private fun rediscover(pool: List<Profile>, taste: TasteModel): HomeSection? {
        val songs = pool.filter { p ->
            val loved = p.finished >= 3 || (p.song.isFavorite && p.finished >= 1) || p.untrackedPlays >= 5
            // Without any event we only know it has rested once tracking itself is old enough.
            val rested = (p.lastPlayedAge ?: taste.trackedFor) >= LONG_REST
            loved && rested && !p.disliked
        }.map { Ranked(it, ln(1.0 + it.finished + it.untrackedPlays * 0.3) + (if (it.song.isFavorite) 0.5 else 0.0) + it.jitter) }
        return section(
            "rediscover", "Rediscover", SectionStyle.CARDS, pickVaried(songs, CARDS), "Old favorites you have not played in a while"
        )
    }

    private fun notPlayedYet(pool: List<Profile>, taste: TasteModel): HomeSection? {
        if (!taste.hasHistory) return null
        return section("not_played", "Not played yet", SectionStyle.CARDS, pickVaried(pool.filter { it.neverPlayed }.ranked(), CARDS))
    }

    private fun recentlyAdded(pool: List<Profile>, taste: TasteModel): HomeSection? {
        val songs = pool.sortedWith(compareByDescending<Profile> { it.song.dateAdded }.thenByDescending { it.song.id }).take(CARDS)
        return section("recently_added", "Recently added", SectionStyle.CARDS, songs)?.copy(reasons = reasons(songs, taste))
    }

    private fun moodMixes(pool: List<Profile>, taste: TasteModel): List<HomeSection> =
        Mood.entries
            .mapNotNull { mood ->
                val songs = pickVaried(pool.filter { mood in it.moods && !it.disliked }.ranked(), CARDS)
                if (songs.size < MIN_SECTION) return@mapNotNull null
                val fit = songs.take(8).map { it.score }.average() + if (mood in taste.dayPart.moods) 0.3 else 0.0
                val mix = HomeSection(
                    "mood_${mood.name}", "${mood.label} mix", null, SectionStyle.CARDS, songs.map { it.song }, reasons(songs, taste)
                )
                fit to mix
            }
            .sortedByDescending { it.first }
            .fold(emptyList<HomeSection>()) { mixes, (_, mix) ->
                if (mixes.size == 3 || mixes.any { nearDuplicate(it, mix) }) mixes else mixes + mix
            }

    private fun section(id: String, title: String, style: SectionStyle, songs: List<Profile>, subtitle: String? = null) =
        if (songs.size < MIN_SECTION) null else HomeSection(id, title, subtitle, style, songs.map { it.song })

    private fun nearDuplicate(a: HomeSection, b: HomeSection): Boolean =
        jaccard(a.songs.mapTo(HashSet()) { it.id }, b.songs.mapTo(HashSet()) { it.id }) >= 0.7

    private fun reasons(songs: List<Profile>, taste: TasteModel): Map<Long, String> =
        songs.mapNotNull { p -> taste.reasonFor(p)?.let { p.song.id to it } }.toMap()

    // --- Picking ---

    private class Ranked(val profile: Profile, val score: Double)

    private val RANKING = compareByDescending<Ranked> { it.score }.thenBy { it.profile.song.id }

    private fun List<Profile>.ranked() = map { Ranked(it, it.score + it.jitter) }

    /**
     * Best first, but an artist heard in the last few picks has to be clearly better to come again, and never
     * comes three times running while another artist has something the listener does not dislike.
     * With [surfaceUnplayed], at least every fifth pick is a never-played song, if there are any.
     */
    private fun pickVaried(ranked: List<Ranked>, limit: Int, surfaceUnplayed: Boolean = false): List<Profile> {
        val left = ranked.sortedWith(RANKING).toMutableList()
        val picks = ArrayList<Profile>(min(limit, left.size))
        while (picks.size < limit && left.isNotEmpty()) {
            val recent = picks.takeLast(4)
            val tired = recent.takeLast(2).takeIf { it.size == 2 && it[0].artist == it[1].artist }?.get(0)?.artist
            val wantsUnplayed = surfaceUnplayed && picks.size % 5 == 4 && recent.none { it.neverPlayed }

            val next = bestIndex(left, recent) { (!wantsUnplayed || it.neverPlayed) && !(tired != null && (it.artist == tired || it.disliked)) }
                ?: bestIndex(left, recent) { tired == null || (it.artist != tired && !it.disliked) }
                ?: 0
            picks += left.removeAt(next).profile
        }
        return picks
    }

    private inline fun bestIndex(left: List<Ranked>, recent: List<Profile>, allowed: (Profile) -> Boolean): Int? {
        var best = -1
        var bestScore = Double.NEGATIVE_INFINITY
        for (i in left.indices) {
            val candidate = left[i]
            // Sorted, and penalties only lower a score, so nothing further down can win.
            if (candidate.score <= bestScore) break
            if (!allowed(candidate.profile)) continue
            val artist = candidate.profile.artist
            val score = candidate.score - if (artist == null) 0.0 else 0.35 * recent.count { it.artist == artist }
            if (score > bestScore) {
                best = i
                bestScore = score
            }
        }
        return best.takeIf { it >= 0 }
    }

    // --- Similarity ---

    /** 0..1 per song: how reliably it is heard within 30 minutes of [songId]. One coincidence counts little. */
    private fun playedTogether(songId: Long, events: List<PlayEvent>): Map<Long, Double> {
        val listens = events.filterNot { it.skipped && !it.completed }.sortedWith(compareBy({ it.startedAt }, { it.id }))
        val totals = HashMap<Long, Int>()
        listens.forEach { totals.merge(it.songId, 1, Int::plus) }
        val own = totals[songId] ?: return emptyMap()

        val near = HashMap<Long, Int>()
        for (i in listens.indices) {
            if (listens[i].songId != songId) continue
            val seen = HashSet<Long>()
            for (step in intArrayOf(-1, 1)) {
                var j = i + step
                // The hop limit keeps a pile of events with one broken timestamp from going quadratic.
                while (j in listens.indices && abs(j - i) <= 40 && abs(listens[j].startedAt - listens[i].startedAt) <= SESSION) {
                    seen += listens[j].songId
                    j += step
                }
            }
            seen.forEach { near.merge(it, 1, Int::plus) }
        }
        return near.mapValues { (id, count) -> min(1.0, count / (sqrt(own.toDouble() * totals.getValue(id)) + 2)) }
    }

    private fun energyMatch(a: Float?, b: Float?): Double {
        if (a == null || b == null || !a.isFinite() || !b.isFinite()) return 0.0
        return 0.4 * (1 - 2 * abs(a - b).coerceAtMost(1f))
    }

    /** -0.5 (calm) to 0.5 (lively), from the sound, or else from the moods. */
    private fun liveliness(p: Profile): Double {
        p.song.energy?.takeIf { it.isFinite() }?.let { return it.coerceIn(0f, 1f) - 0.5 }
        return 0.3 * (p.moods.count { it in LIVELY }.coerceAtMost(1) - p.moods.count { it in CALM }.coerceAtMost(1))
    }

    /** Half and double time feel alike (and are easily confused by detection), so compare within an octave. */
    private fun tempoMatch(a: Float?, b: Float?): Double {
        if (a == null || b == null || !a.isFinite() || !b.isFinite() || a <= 0f || b <= 0f) return 0.0
        val octaves = abs(ln(a.toDouble() / b) / ln(2.0)) % 1.0
        return 0.3 * (1 - 4 * min(octaves, 1 - octaves))
    }

    private fun tagsOf(song: Song): Set<String> =
        song.tags?.split(',')?.mapNotNullTo(HashSet()) { it.trim().lowercase(Locale.ROOT).ifEmpty { null } }.orEmpty()

    private fun <T> jaccard(a: Set<T>, b: Set<T>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val shared = a.count { it in b }
        return shared.toDouble() / (a.size + b.size - shared)
    }

    private val LIVELY = setOf(Mood.ENERGIZE, Mood.WORKOUT, Mood.PARTY)
    private val CALM = setOf(Mood.RELAX, Mood.SLEEP, Mood.SAD, Mood.FOCUS)

    private const val QUICK_PICKS = 20
    private const val RELATED = 12
    private const val MIX_SONGS = 25
    private const val MIN_MIX = 5
    private const val CARDS = 15
    private const val MIN_SECTION = 3
    private const val SESSION = 30 * MINUTE
    private const val LONG_REST = 30 * DAY
}

private const val MINUTE = 60_000L
private const val DAY = 24 * 60 * MINUTE
private const val HALF_LIFE_DAYS = 21.0
private const val JUST_NOW = 120 * MINUTE

private enum class DayPart(val title: String, val phrase: String, val mixText: String, val moods: Set<Mood>) {
    MORNING("Your mornings", "in the morning", "Bright songs to start the day", setOf(Mood.ENERGIZE, Mood.FEEL_GOOD)),
    AFTERNOON("Your afternoons", "in the afternoon", "Songs to keep you going", setOf(Mood.FOCUS, Mood.FEEL_GOOD)),
    EVENING("Your evenings", "in the evening", "Easy songs to wind down", setOf(Mood.RELAX, Mood.ROMANCE)),
    NIGHT("Your nights", "at night", "Calm songs for late hours", setOf(Mood.SLEEP, Mood.RELAX));

    companion object {
        fun of(hour: Int) = when (hour) {
            in 5..11 -> MORNING
            in 12..16 -> AFTERNOON
            in 17..21 -> EVENING
            else -> NIGHT
        }
    }
}

/** What the history says about one song. */
private class Profile(val song: Song, val artist: String?, val moods: Set<Mood>, val jitter: Double) {
    var events = 0
    var finished = 0
    var finishedThisWeek = 0
    /** Events that also raised [Song.playCount], by the rule in Listen.countsAsPlay. */
    var countedPlays = 0
    /** Listens that were not skipped, and how many of those fell in the current part of the day. */
    var heard = 0
    var heardThisDayPart = 0
    /** Different days among [heardThisDayPart]: one long evening is not a habit. */
    val daysThisDayPart = HashSet<Long>()
    var lastPlayedAge: Long? = null
    var heardJustNow = false

    /** Sums where older listens fade. */
    var plays = 0.0
    var skips = 0.0
    var nearHour = 0.0
    var sameDayType = 0.0

    var score = 0.0

    /** Plays from before events were recorded. Known to have happened, but not when. */
    val untrackedPlays get() = (song.playCount - countedPlays).coerceAtLeast(0)
    val neverPlayed get() = events == 0 && song.playCount <= 0
    val ownTaste get() = ln(1 + plays) + 0.15 * ln(1.0 + untrackedPlays) - 0.35 * ln(1 + skips) + if (song.isFavorite) 0.6 else 0.0
    /** One skip can be a mistake or a mood, so it takes about two recent ones. */
    val disliked get() = ownTaste < 0 && skips > 1.2
    val returns get() = plays + 0.3 * ln(1.0 + untrackedPlays) - 0.3 * skips
}

private class TasteModel(songs: List<Song>, events: List<PlayEvent>, moment: ListeningMoment, seed: Long) {
    private class Artist(val name: String) {
        var taste = 0.0
        var finished = 0
        var likes = 0
    }

    private val artists = HashMap<String, Artist>()
    val profiles: List<Profile>
    val dayPart = DayPart.of(Math.floorMod(moment.hourOfDay, 24))
    /** How long ago the oldest known listen was. */
    val trackedFor: Long
    val hasHistory: Boolean

    init {
        val parsedArtists = HashMap<String, String?>()
        val parsedMoods = HashMap<String, Set<Mood>>()
        profiles = songs.distinctBy { it.id }.map { song ->
            val artist = song.artist?.let { raw ->
                parsedArtists.getOrPut(raw) {
                    LibraryIndex.artistKey(raw)?.also { key ->
                        val name = LibraryIndex.artistName(raw)
                        val known = artists[key]
                        // "Daft Punk" reads better than the "daftpunkVEVO" channel name.
                        if (known == null || (' ' in name && ' ' !in known.name)) artists[key] = Artist(name)
                    }
                }
            }
            val moods = song.moods?.let { parsedMoods.getOrPut(it) { Mood.parse(it) } }.orEmpty()
            Profile(song, artist, moods, JITTER * noise(seed, song.id))
        }

        trackedFor = addEvents(events, moment)
        for (p in profiles) {
            val artist = artists[p.artist ?: continue] ?: continue
            artist.taste += p.ownTaste
            artist.finished += p.finished
            if (p.song.isFavorite) artist.likes++
        }
        profiles.forEach { it.score = score(it, moment) }
        hasHistory = profiles.any { !it.neverPlayed }
    }

    private fun addEvents(events: List<PlayEvent>, moment: ListeningMoment): Long {
        val byId = profiles.associateBy { it.song.id }
        val weekend = isWeekend(moment.dayOfWeek)
        var oldest = 0L
        for (event in events) {
            val p = byId[event.songId] ?: continue
            val sinceStart = moment.nowMs - event.startedAt
            // A start well in the future means the clock was moved back. The listen happened, but its age is
            // unknown, so it gets a middling one instead of looking like it is playing right now.
            val age = when {
                sinceStart >= 0 -> sinceStart
                sinceStart >= -JUST_NOW -> 0
                else -> HALF_LIFE_DAYS.toLong() * DAY
            }
            val fade = 0.5.pow(age.toDouble() / DAY / HALF_LIFE_DAYS)
            oldest = maxOf(oldest, age)

            p.events++
            if (event.listenedMs >= 30_000 || (event.durationMs > 0 && event.listenedMs * 2 >= event.durationMs)) p.countedPlays++
            p.lastPlayedAge = minOf(p.lastPlayedAge ?: Long.MAX_VALUE, age)
            if (age < JUST_NOW) p.heardJustNow = true
            if (event.skipped && !event.completed) {
                p.skips += fade
                continue
            }
            p.heard++
            if (DayPart.of(Math.floorMod(event.hourOfDay, 24)) == dayPart) {
                p.heardThisDayPart++
                p.daysThisDayPart += Math.floorDiv(event.startedAt, DAY)
            }
            if (event.completed) {
                p.finished++
                if (age <= 7 * DAY) p.finishedThisWeek++
            }
            val weight = fade * if (event.completed) 1.0 else partialListen(event, p.song)
            val hoursApart = Math.floorMod(event.hourOfDay - moment.hourOfDay, 24).let { min(it, 24 - it) }
            p.plays += weight
            p.nearHour += weight * exp(-hoursApart * hoursApart / (2 * HOUR_SPREAD * HOUR_SPREAD))
            if (isWeekend(event.dayOfWeek) == weekend) p.sameDayType += weight
        }
        return oldest
    }

    private fun partialListen(event: PlayEvent, song: Song): Double {
        val duration = if (event.durationMs > 0) event.durationMs else song.durationMs
        return if (duration <= 0) 0.3 else 0.8 * (event.listenedMs.toDouble() / duration).coerceIn(0.0, 1.0)
    }

    private fun score(p: Profile, moment: ListeningMoment): Double {
        // Compared with a listener who has no habit; SMOOTHING imaginary habit-free listens mute thin evidence.
        val anyDay = if (isWeekend(moment.dayOfWeek)) 2 / 7.0 else 5 / 7.0
        val hourHabit = (p.nearHour + SMOOTHING * ANY_HOUR) / (p.plays + SMOOTHING) - ANY_HOUR
        val dayHabit = (p.sameDayType + SMOOTHING * anyDay) / (p.plays + SMOOTHING) - anyDay
        val others = (p.artist?.let { artists[it]?.taste } ?: p.ownTaste) - p.ownTaste
        val affinity = min(0.5, 0.25 * ln(1 + others.coerceAtLeast(0.0)))
        val exploration = if (p.neverPlayed) 0.35 else 0.0
        return p.ownTaste + 1.2 * hourHabit + 0.4 * dayHabit + affinity + exploration
    }

    fun artistTaste(key: String) = artists.getValue(key).taste
    fun nameOf(key: String) = artists.getValue(key).name
    fun likesArtist(key: String) = artists.getValue(key).let { it.taste > 0 && (it.finished >= 3 || it.likes >= 1) }

    /** Only claims the history backs up; null when there is nothing worth saying. */
    fun reasonFor(p: Profile): String? {
        val artist = p.artist?.let { artists[it] }
        val likesOthersByArtist = artist != null && artist.taste > p.ownTaste &&
            (artist.finished - p.finished >= 3 || artist.likes - (if (p.song.isFavorite) 1 else 0) >= 1)
        return when {
            p.disliked -> null
            p.finishedThisWeek >= 3 -> "On repeat lately"
            p.daysThisDayPart.size >= 3 && p.heardThisDayPart * 2 >= p.heard -> "You often play this ${dayPart.phrase}"
            p.song.isFavorite -> "You liked this"
            p.finished < 2 && likesOthersByArtist -> "Because you like ${artist!!.name}"
            hasHistory && p.neverPlayed -> "New to you"
            else -> null
        }
    }

    private companion object {
        const val JITTER = 0.12
        const val SMOOTHING = 3.0
        const val HOUR_SPREAD = 2.5
        /** Average closeness of a random hour: the bell curve's area spread over 24 hours. */
        const val ANY_HOUR = HOUR_SPREAD * 2.5066 / 24

        fun isWeekend(day: Int) = day == Calendar.SATURDAY || day == Calendar.SUNDAY

        /** Evenly spread in -1..1, decided by the seed and song alone so list order does not matter. */
        fun noise(seed: Long, id: Long): Double {
            var x = seed * -0x61c8864680b583ebL + id
            x = (x xor (x ushr 30)) * -0x40a7b892e31b1a47L
            x = (x xor (x ushr 27)) * -0x6b2fb644ecceee15L
            x = x xor (x ushr 31)
            return (x ushr 11) / (1L shl 52).toDouble() - 1
        }
    }
}
