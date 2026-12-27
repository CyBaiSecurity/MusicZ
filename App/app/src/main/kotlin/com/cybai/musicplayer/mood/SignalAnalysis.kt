package com.cybai.musicplayer.mood

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Measures a stream of audio. Samples are reduced to about 11 kHz mono on arrival and only one short window
 * plus one number per 10 ms is kept, so memory does not grow with the size of the decoded audio.
 */
class SignalAnalysis(private val sampleRate: Int) {
    private val decimation = max(1, (sampleRate / 11025f).roundToInt())
    private val rate = sampleRate.toFloat() / decimation
    private val hop = max(1, (rate / 100f).roundToInt())
    private val framesPerSecond = rate / hop

    private var pending = 0f
    private var pendingCount = 0
    private var inputSamples = 0L

    private val ring = FloatArray(WINDOW)
    private var samples = 0L
    private var sumSquares = 0.0

    private val fft = Fft(WINDOW)
    private val re = FloatArray(WINDOW)
    private val im = FloatArray(WINDOW)
    private val hann = FloatArray(WINDOW) { (0.5 - 0.5 * cos(2 * PI * it / WINDOW)).toFloat() }
    private val bandEdges = bandEdges()
    /** The last two band spectra; comparing two frames back keeps slow attacks visible. */
    private val history = Array(FLUX_LAG) { FloatArray(bandEdges.size - 1) }
    private var frames = 0
    private var onset = FloatArray(1024)
    private var weightedFrequency = 0.0
    private var totalMagnitude = 0.0

    val seconds: Float get() = inputSamples.toFloat() / sampleRate

    /** Mono samples in -1..1. */
    fun add(mono: FloatArray, count: Int = mono.size) {
        for (i in 0 until count) add(mono[i])
    }

    /** Interleaved PCM between the buffer's position and limit. */
    fun addPcm(buffer: ByteBuffer, channels: Int, isFloat: Boolean) {
        buffer.order(ByteOrder.nativeOrder())
        if (isFloat) {
            val pcm = buffer.asFloatBuffer()
            repeat(pcm.remaining() / channels) {
                var sum = 0f
                repeat(channels) { sum += pcm.get() }
                add(sum / channels)
            }
        } else {
            val pcm = buffer.asShortBuffer()
            repeat(pcm.remaining() / channels) {
                var sum = 0
                repeat(channels) { sum += pcm.get() }
                add(sum / (32768f * channels))
            }
        }
    }

    private fun add(sample: Float) {
        inputSamples++
        // One broken float sample would otherwise turn every result into NaN.
        pending += if (sample.isFinite()) sample.coerceIn(-1f, 1f) else 0f
        if (++pendingCount < decimation) return
        val value = pending / decimation
        pending = 0f
        pendingCount = 0
        ring[(samples % WINDOW).toInt()] = value
        samples++
        sumSquares += value * value
        if (samples >= WINDOW && (samples - WINDOW) % hop == 0L) frame()
    }

    private fun frame() {
        val start = (samples % WINDOW).toInt()
        for (i in 0 until WINDOW) {
            re[i] = ring[(start + i) % WINDOW] * hann[i]
            im[i] = 0f
        }
        fft.transform(re, im)

        val previous = history[frames % FLUX_LAG]
        var flux = 0f
        for (band in previous.indices) {
            var power = 0f
            for (bin in bandEdges[band] until bandEdges[band + 1]) {
                val binPower = re[bin] * re[bin] + im[bin] * im[bin]
                val magnitude = sqrt(binPower)
                power += binPower
                weightedFrequency += magnitude * bin
                totalMagnitude += magnitude
            }
            val level = ln(LEVEL_FLOOR + sqrt(power) * 4f / WINDOW)
            if (frames >= FLUX_LAG) flux += max(0f, level - previous[band])
            previous[band] = level
        }
        if (frames == onset.size) onset = onset.copyOf(frames * 2)
        onset[frames++] = flux / previous.size
    }

    /** Null when there was too little sound to say anything. */
    fun result(): AudioFeatures? {
        if (seconds < MIN_SECONDS || frames == 0) return null
        val rms = sqrt(sumSquares / samples)
        if (rms < 1e-4) return null

        val loudnessDb = 20 * log10(rms).toFloat()
        val loudness = scale(loudnessDb, -32f, -9f)
        val centroid = if (totalMagnitude > 0) (weightedFrequency / totalMagnitude * rate / WINDOW).toFloat() else 0f
        val brightness = scale(centroid, 500f, 2000f)
        val smoothed = localMean()
        val density = scale(onsetsPerSecond(smoothed), 0.5f, 5f)
        return AudioFeatures(
            energy = (0.45f * loudness + 0.2f * brightness + 0.35f * density).coerceIn(0f, 1f),
            tempoBpm = tempo(smoothed),
            loudnessDb = loudnessDb
        )
    }

    private fun localMean(): FloatArray {
        val radius = (framesPerSecond / 2).toInt()
        val sums = DoubleArray(frames + 1)
        for (i in 0 until frames) sums[i + 1] = sums[i] + onset[i]
        return FloatArray(frames) {
            val from = max(0, it - radius)
            val to = min(frames, it + radius + 1)
            ((sums[to] - sums[from]) / (to - from)).toFloat()
        }
    }

    private fun onsetsPerSecond(mean: FloatArray): Float {
        var count = 0
        for (i in PEAK_RADIUS until frames - PEAK_RADIUS) {
            val value = onset[i]
            if (value < mean[i] * 1.5f + ONSET_FLOOR) continue
            // ">=" on one side only, so a flat top counts once.
            if ((1..PEAK_RADIUS).all { value > onset[i - it] && value >= onset[i + it] }) count++
        }
        return count * framesPerSecond / frames
    }

    private fun tempo(mean: FloatArray): Float? {
        if (frames / framesPerSecond < MIN_TEMPO_SECONDS) return null
        val peaks = FloatArray(frames) { max(0f, onset[it] - mean[it] - ONSET_FLOOR / 2) }
        // Beats rarely fall on whole frames; slightly wider peaks still line up with each other.
        val envelope = FloatArray(frames) {
            0.5f * peaks[it] + 0.25f * (peaks[max(0, it - 1)] + peaks[min(frames - 1, it + 1)])
        }
        val average = envelope.average().toFloat()
        for (i in envelope.indices) envelope[i] -= average

        val minLag = (60 * framesPerSecond / MAX_BPM).toInt()
        val maxLag = (60 * framesPerSecond / MIN_BPM).toInt() + 1
        val zeroLag = envelope.sumOf { (it * it).toDouble() } / frames
        if (zeroLag < 1e-7) return null
        val correlation = FloatArray(maxLag * 2 + 2) { lag ->
            var sum = 0.0
            if (lag >= minLag / 2) for (i in 0 until frames - lag) sum += envelope[i] * envelope[i + lag]
            (sum / (frames - lag) / zeroLag).toFloat()
        }

        // A beat also repeats at two beats; both together, leaning to 120 BPM, settle most octave mix-ups.
        var best = (minLag..maxLag).maxByOrNull { lag ->
            val octaves = ln(60 * framesPerSecond / lag / 120f) / ln(2f)
            exp(-0.5f * octaves * octaves) * (correlation[lag] + 0.5f * correlation[lag * 2])
        } ?: return null
        // When every half beat is just as strong as the beat, the half beat is the beat.
        val half = (best / 2 - 1..best / 2 + 1).filter { it >= minLag }.maxByOrNull { correlation[it] }
        if (half != null && correlation[half] >= 0.9f * correlation[best]) best = half

        if (correlation[best] < max(0.2f, 8f / sqrt(frames.toFloat()))) return null
        val left = correlation[best - 1]
        val centre = correlation[best]
        val right = correlation[best + 1]
        val curve = left - 2 * centre + right
        val shift = if (curve < 0) (0.5f * (left - right) / curve).coerceIn(-0.5f, 0.5f) else 0f
        return (60 * framesPerSecond / (best + shift)).coerceIn(MIN_BPM, MAX_BPM)
    }

    private companion object {
        const val WINDOW = 512
        const val FLUX_LAG = 2
        const val LEVEL_FLOOR = 0.005f
        const val ONSET_FLOOR = 0.08f
        const val PEAK_RADIUS = 4
        const val MIN_SECONDS = 2f
        const val MIN_TEMPO_SECONDS = 8f
        const val MIN_BPM = 60f
        const val MAX_BPM = 180f

        fun scale(value: Float, low: Float, high: Float) = ((value - low) / (high - low)).coerceIn(0f, 1f)

        /** About 20 bands, narrow for bass and wide for treble. */
        fun bandEdges(): IntArray =
            (0..20).map { (2 * 128.0.pow(it / 20.0)).roundToInt() }.distinct().toIntArray()
    }
}

/** In-place radix-2 transform; [size] must be a power of two. */
private class Fft(private val size: Int) {
    private val cosines = FloatArray(size / 2) { cos(2 * PI * it / size).toFloat() }
    private val sines = FloatArray(size / 2) { -sin(2 * PI * it / size).toFloat() }

    fun transform(re: FloatArray, im: FloatArray) {
        var j = 0
        for (i in 1 until size) {
            var bit = size shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                val r = re[i]; re[i] = re[j]; re[j] = r
                val m = im[i]; im[i] = im[j]; im[j] = m
            }
        }
        var length = 2
        while (length <= size) {
            val half = length / 2
            val step = size / length
            for (start in 0 until size step length) {
                for (k in 0 until half) {
                    val a = start + k
                    val b = a + half
                    val c = cosines[k * step]
                    val s = sines[k * step]
                    val r = re[b] * c - im[b] * s
                    val m = re[b] * s + im[b] * c
                    re[b] = re[a] - r
                    im[b] = im[a] - m
                    re[a] += r
                    im[a] += m
                }
            }
            length *= 2
        }
    }
}
