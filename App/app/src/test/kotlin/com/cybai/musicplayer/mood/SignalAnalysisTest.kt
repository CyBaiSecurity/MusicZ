package com.cybai.musicplayer.mood

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

class SignalAnalysisTest {
    private fun sine(rate: Int, seconds: Int, hz: Double, level: Double) =
        FloatArray(rate * seconds) { (level * sin(2 * PI * hz * it / rate)).toFloat() }

    private fun noise(rate: Int, seconds: Int, level: Double): FloatArray {
        val random = Random(7)
        return FloatArray(rate * seconds) { (level * (random.nextDouble() * 2 - 1)).toFloat() }
    }

    /** Short decaying noise bursts; every second one at [offbeat] of the full level, halfway between beats. */
    private fun clicks(rate: Int, seconds: Int, bpm: Double, offbeat: Double = 0.0): FloatArray {
        val random = Random(3)
        val beat = rate * 60 / bpm
        return FloatArray(rate * seconds) {
            fun burst(position: Double) = exp(-position / rate * 80)
            val level = burst(it % beat) + offbeat * burst((it + beat / 2) % beat)
            (0.6 * level * (random.nextDouble() * 2 - 1)).toFloat()
        }
    }

    private fun analyze(samples: FloatArray, rate: Int) = SignalAnalysis(rate).apply { add(samples) }.result()

    @Test
    fun findsTempoOfClickTracks() {
        for (rate in listOf(22050, 44100, 48000)) {
            for (bpm in listOf(63.0, 75.0, 90.0, 120.0, 128.0, 150.0, 174.0)) {
                val tempo = analyze(clicks(rate, 30, bpm), rate)?.tempoBpm
                assertNotNull("$bpm at $rate", tempo)
                assertEquals("$bpm at $rate", bpm.toFloat(), tempo!!, 2f)
            }
        }
    }

    @Test
    fun measuresLoudnessInDecibels() {
        // A sine's average level is 3 dB below its peak, and halving the level takes off 6 dB.
        assertEquals(-9f, analyze(sine(44100, 10, 440.0, 0.5), 44100)!!.loudnessDb!!, 0.3f)
        assertEquals(-15f, analyze(sine(44100, 10, 440.0, 0.25), 44100)!!.loudnessDb!!, 0.3f)
    }

    @Test
    fun quietOffbeatsDoNotDoubleTheTempo() {
        assertEquals(80f, analyze(clicks(44100, 30, 80.0, offbeat = 0.1), 44100)!!.tempoBpm!!, 2f)
    }

    @Test
    fun findsTempoUnderSustainedSound() {
        val click = clicks(44100, 40, 100.0)
        val pad = sine(44100, 40, 220.0, 0.2)
        val mix = FloatArray(click.size) { click[it] * 0.6f + pad[it] }
        assertEquals(100f, analyze(mix, 44100)!!.tempoBpm!!, 2f)
    }

    @Test
    fun noTempoWithoutBeat() {
        assertNull(analyze(sine(44100, 30, 440.0, 0.5), 44100)!!.tempoBpm)
        assertNull(analyze(sine(44100, 30, 60.0, 0.5), 44100)!!.tempoBpm)
        assertNull(analyze(noise(44100, 30, 0.5), 44100)!!.tempoBpm)
        assertNull(analyze(noise(44100, 9, 0.5), 44100)!!.tempoBpm)
    }

    @Test
    fun noTempoWithIrregularOnsets() {
        val random = Random(11)
        val samples = FloatArray(44100 * 40)
        var at = 0
        while (at < samples.size) {
            for (i in 0 until minOf(2000, samples.size - at)) {
                samples[at + i] = (0.6 * exp(-i / 500.0) * (random.nextDouble() * 2 - 1)).toFloat()
            }
            at += random.nextInt(9000, 60000)
        }
        assertNull(analyze(samples, 44100)!!.tempoBpm)
    }

    @Test
    fun energyFollowsLoudnessBrightnessAndOnsets() {
        val calm = analyze(sine(44100, 20, 220.0, 0.05), 44100)!!.energy
        val louder = analyze(sine(44100, 20, 220.0, 0.4), 44100)!!.energy
        val brighter = analyze(sine(44100, 20, 2500.0, 0.4), 44100)!!.energy
        val pad = noise(44100, 20, 0.4)
        val beats = clicks(44100, 20, 170.0, offbeat = 0.9)
        val busy = analyze(FloatArray(pad.size) { pad[it] * 0.3f + beats[it] * 1.5f }, 44100)!!.energy
        assertTrue("$calm", calm < 0.2f)
        assertTrue("$louder", louder > calm)
        assertTrue("$brighter", brighter > louder)
        assertTrue("$busy", busy > 0.6f)
        assertTrue(listOf(calm, louder, brighter, busy).all { it in 0f..1f })
    }

    @Test
    fun rejectsSilenceAndTinyInput() {
        assertNull(analyze(FloatArray(44100 * 10), 44100))
        assertNull(analyze(sine(44100, 1, 440.0, 0.5), 44100))
        assertNull(SignalAnalysis(44100).result())
    }

    @Test
    fun shortFileGivesEnergyButNoTempo() {
        val result = analyze(clicks(44100, 4, 120.0), 44100)
        assertNotNull(result)
        assertNull(result!!.tempoBpm)
    }

    @Test
    fun brokenFloatSamplesDoNotPoisonTheResult() {
        val samples = sine(44100, 10, 440.0, 0.3)
        samples[5000] = Float.NaN
        samples[6000] = Float.POSITIVE_INFINITY
        assertTrue(analyze(samples, 44100)!!.energy.isFinite())
    }

    @Test
    fun stereo16BitFloatAndMonoAgree() {
        val rate = 44100
        val mono = clicks(rate, 15, 120.0)
        val expected = analyze(mono, rate)!!
        val shorts = ByteBuffer.allocateDirect(mono.size * 4).order(ByteOrder.nativeOrder())
        val floats = ByteBuffer.allocateDirect(mono.size * 8).order(ByteOrder.nativeOrder())
        mono.forEach { sample ->
            repeat(2) {
                shorts.putShort((sample * 32767).toInt().toShort())
                floats.putFloat(sample)
            }
        }
        shorts.flip()
        floats.flip()
        for ((buffer, isFloat) in listOf(shorts to false, floats to true)) {
            val analysis = SignalAnalysis(rate).apply { addPcm(buffer, 2, isFloat) }
            assertEquals(15f, analysis.seconds, 0.01f)
            assertEquals(expected.energy, analysis.result()!!.energy, 0.01f)
            assertEquals(expected.tempoBpm!!, analysis.result()!!.tempoBpm!!, 0.5f)
        }
    }
}
