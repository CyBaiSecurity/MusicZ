package com.cybai.musicplayer.mood

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import android.util.Log
import java.text.Normalizer

/** energy: 0 calm to 1 intense. tempoBpm: null when no steady beat was found. loudnessDb: average level, 0 is full scale. */
data class AudioFeatures(val energy: Float, val tempoBpm: Float?, val loudnessDb: Float? = null)

/** Reads moods from words first; the audio settles unclear words and only speaks alone at its extremes. */
object MoodClassifier {
    private const val ENOUGH = 2f
    private const val AUDIO_HINT = 0.5f
    private const val MAX_MOODS = 3

    private val calm = setOf(Mood.RELAX, Mood.FOCUS, Mood.SLEEP)
    private val lively = setOf(Mood.ENERGIZE, Mood.WORKOUT, Mood.PARTY)

    private val marks = Regex("\\p{M}+")
    private val apostrophes = Regex("['\u2019\u2018`\u00B4]")
    private val breaks = Regex("[,;:|/()\\[\\]{}\"\u201C\u201D\u2022\\n]|\\s[-\u2013\u2014~]\\s")
    private val separators = Regex("[^\\p{L}\\p{N}]+")

    fun classify(title: String, artist: String?, tags: String?, features: AudioFeatures?): Set<Mood> {
        val artistName = segments(artist.orEmpty()).flatten()
        val evidence = mutableMapOf<Mood, MutableMap<List<String>, Float>>()
        collect(segments(title), artistName, evidence) { it != WordScope.TAG }
        collect(segments(tags.orEmpty()), artistName, evidence) { true }
        collect(segments(artist.orEmpty()), emptyList(), evidence) { it == WordScope.STYLE }

        val scores = evidence.mapValues { (mood, phrases) ->
            // Uploaders repeat themselves in tags, so more of the same adds little.
            phrases.values.max() + (0.5f * (phrases.size - 1)).coerceAtMost(1f) + audioHint(mood, features)
        }.filterValues { it >= ENOUGH }.toMutableMap()

        keepStronger(scores, calm, lively)
        keepStronger(scores, setOf(Mood.SAD), setOf(Mood.FEEL_GOOD))

        for (mood in audioMoods(features)) {
            val opposite = if (mood in calm) lively else calm
            if (mood !in scores && scores.keys.none { it in opposite }) scores[mood] = 1f
        }
        return scores.entries.sortedWith(compareByDescending<Map.Entry<Mood, Float>> { it.value }.thenBy { it.key })
            .take(MAX_MOODS).mapTo(linkedSetOf()) { it.key }
    }

    private fun segments(text: String): List<List<String>> {
        val plain = Normalizer.normalize(text.replace(apostrophes, ""), Normalizer.Form.NFKD)
            .replace(marks, "").lowercase()
        return plain.split(breaks)
            .map { segment -> segment.split(separators).filter { it.isNotEmpty() } }
            .filter { it.isNotEmpty() }
    }

    private fun collect(
        segments: List<List<String>>, artist: List<String>,
        evidence: MutableMap<Mood, MutableMap<List<String>, Float>>, accepts: (WordScope) -> Boolean
    ) {
        for (words in segments) {
            val ignored = BooleanArray(words.size)
            // An artist called "Sleep" must not make every song a sleep song.
            for (phrase in if (artist.isEmpty()) MoodLexicon.misleading else MoodLexicon.misleading.plusElement(artist)) {
                for (at in words.indices) if (words.matches(phrase, at)) ignored.fill(true, at, at + phrase.size)
            }
            for (at in words.indices) {
                for (phrase in MoodLexicon.byFirstWord[words[at]].orEmpty()) {
                    if (!accepts(phrase.scope) || !words.matches(phrase.words, at)) continue
                    if ((at until at + phrase.words.size).any { ignored[it] } || isNegated(words, at)) continue
                    phrase.weights.forEach { (mood, weight) ->
                        evidence.getOrPut(mood) { mutableMapOf() }.merge(phrase.words, weight, ::maxOf)
                    }
                }
            }
        }
    }

    private fun List<String>.matches(phrase: List<String>, at: Int): Boolean =
        at + phrase.size <= size && phrase.indices.all { this[at + it] == phrase[it] }

    private fun isNegated(words: List<String>, at: Int): Boolean {
        var i = at - 1
        while (i >= 0 && words[i] in MoodLexicon.negationFillers) i--
        return i >= 0 && words[i] in MoodLexicon.negations
    }

    private fun audioHint(mood: Mood, features: AudioFeatures?): Float {
        val energy = features?.energy ?: return 0f
        return when (mood) {
            in calm, Mood.SAD -> if (energy <= 0.45f) AUDIO_HINT else if (energy >= 0.7f) -AUDIO_HINT else 0f
            Mood.ROMANCE -> if (energy <= 0.5f) AUDIO_HINT else if (energy >= 0.75f) -AUDIO_HINT else 0f
            Mood.FEEL_GOOD -> if (energy >= 0.45f) AUDIO_HINT else 0f
            else -> if (energy >= 0.6f) AUDIO_HINT else if (energy <= 0.3f) -AUDIO_HINT else 0f
        }
    }

    private fun audioMoods(features: AudioFeatures?): List<Mood> {
        val energy = features?.energy ?: return emptyList()
        val tempo = features.tempoBpm
        return buildList {
            if (energy >= 0.7f) add(Mood.ENERGIZE)
            if (energy >= 0.75f && tempo != null && tempo >= 125f) add(Mood.WORKOUT)
            if (energy <= 0.3f) add(Mood.RELAX)
            if (energy <= 0.12f && (tempo == null || tempo < 80f)) add(Mood.SLEEP)
        }
    }

    private fun keepStronger(scores: MutableMap<Mood, Float>, one: Set<Mood>, other: Set<Mood>) {
        val first = one.maxOf { scores[it] ?: 0f }
        val second = other.maxOf { scores[it] ?: 0f }
        if (first > second) scores.keys.removeAll(other)
        if (second > first) scores.keys.removeAll(one)
    }
}

/** Decodes a slice of the file; blocking, call off the main thread. */
object AudioAnalyzer {
    private const val TAG = "AudioAnalyzer"
    private const val SLICE_SECONDS = 60
    private const val WAIT_US = 10_000L
    private const val TIME_LIMIT_MS = 45_000L

    /** Null when the file cannot be read. Interrupting the thread stops it with [InterruptedException]. */
    @Throws(InterruptedException::class)
    fun analyze(filePath: String): AudioFeatures? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(filePath)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            if (format.containsKey(MediaFormat.KEY_DURATION)) {
                val start = format.getLong(MediaFormat.KEY_DURATION) / 2 - SLICE_SECONDS * 500_000L
                if (start > 0) extractor.seekTo(start, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                // A cut-off file can end before the middle its header promises.
                if (extractor.sampleTime < 0) extractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            }
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(format, null, null, 0)
            codec.start()
            return decode(extractor, codec)?.result()
        } catch (e: InterruptedException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not analyze audio", e)
            return null
        } finally {
            try {
                codec?.release()
            } catch (e: Exception) {
                Log.w(TAG, "Could not release decoder", e)
            }
            extractor.release()
        }
    }

    private fun decode(extractor: MediaExtractor, codec: MediaCodec): SignalAnalysis? {
        val info = MediaCodec.BufferInfo()
        val deadline = SystemClock.elapsedRealtime() + TIME_LIMIT_MS
        var analysis: SignalAnalysis? = null
        var rate = 0
        var channels = 0
        var isFloat = false
        var formatChanged = false
        var inputDone = false

        while (SystemClock.elapsedRealtime() < deadline) {
            if (Thread.interrupted()) throw InterruptedException()
            if (!inputDone) {
                val index = codec.dequeueInputBuffer(WAIT_US)
                if (index >= 0) {
                    val size = codec.getInputBuffer(index)?.let { extractor.readSampleData(it, 0) } ?: -1
                    if (size < 0) {
                        codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }

            val index = codec.dequeueOutputBuffer(info, WAIT_US)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) formatChanged = true
            if (index < 0) continue
            if (info.size > 0) {
                if (analysis == null || formatChanged) {
                    // The decoder's own format is the truth: the file header can name another rate or channel count.
                    val output = codec.outputFormat
                    channels = output.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    val encoding = if (output.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        output.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    } else {
                        AudioFormat.ENCODING_PCM_16BIT
                    }
                    isFloat = encoding == AudioFormat.ENCODING_PCM_FLOAT
                    if (!isFloat && encoding != AudioFormat.ENCODING_PCM_16BIT) return null
                    val newRate = output.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    if (analysis == null || newRate != rate) analysis = SignalAnalysis(newRate)
                    rate = newRate
                    formatChanged = false
                }
                codec.getOutputBuffer(index)?.let {
                    it.position(info.offset)
                    it.limit(info.offset + info.size)
                    analysis.addPcm(it, channels, isFloat)
                }
            }
            codec.releaseOutputBuffer(index, false)
            val ended = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            if (ended || (analysis?.seconds ?: 0f) >= SLICE_SECONDS) break
        }
        return analysis
    }
}
