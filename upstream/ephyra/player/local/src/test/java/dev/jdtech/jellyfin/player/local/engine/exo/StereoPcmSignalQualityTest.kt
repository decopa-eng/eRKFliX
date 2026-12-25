package dev.jdtech.jellyfin.player.local.engine.exo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Deterministic synthetic signal checks, not listening tests or standardized THD+N certification. */
class StereoPcmSignalQualityTest {
    private val rate = 48000

    private data class Fit(val amplitude: Double, val residualRatio: Double)

    // Exactly one second, integer-Hz sinusoidal projection. Includes all residual
    // energy (quantization, DC, harmonics and modulation), not only harmonics.
    private fun fit(signal: DoubleArray, hz: Int): Fit {
        require(signal.size == rate)
        var a = 0.0
        var b = 0.0
        for (i in signal.indices) {
            val phase = 2 * PI * hz * i / rate
            a += signal[i] * sin(phase)
            b += signal[i] * cos(phase)
        }
        a *= 2.0 / rate
        b *= 2.0 / rate
        var energy = 0.0
        for (i in signal.indices) {
            val phase = 2 * PI * hz * i / rate
            val residual = signal[i] - a * sin(phase) - b * cos(phase)
            energy += residual * residual
        }
        val amplitude = hypot(a,b)
        require(amplitude > 0)
        return Fit(amplitude, sqrt(energy/rate) / (amplitude/sqrt(2.0)))
    }

    @Test fun settledNightToneReducesResidualComparedWithPreviousStaticCurve() {
        val input = ShortArray(rate*4) { i ->
            (26000 * sin(2*PI*997*(i/2)/rate)).toInt().toShort()
        }
        val result = input.copyOf()
        StereoPcmEnhancement(rate).process(result,0,result.size,StereoEnhancement.NIGHT)
        val source = DoubleArray(rate) { input[(rate+it)*2].toDouble() }
        val old = DoubleArray(rate) { i ->
            val v = source[i].toInt()
            val peak = abs(v)
            if (peak <= 8192) v.toDouble()
            else (v * (8192+(peak-8192)/3) / peak).toDouble()
        }
        val observed = DoubleArray(rate) { result[(rate+it)*2].toDouble() }
        val reference = fit(old,997)
        val actual = fit(observed,997)
        val inputFit = fit(source,997)
        println("DSP steady-tone input_residual=${inputFit.residualRatio} static_residual=${reference.residualRatio} envelope_residual=${actual.residualRatio} amplitude=${actual.amplitude}")
        assertTrue(reference.residualRatio > 0.10)
        assertTrue(actual.residualRatio < 0.001 && actual.residualRatio < reference.residualRatio/20)
        assertTrue(actual.amplitude in 14000.0..14200.0)
        assertTrue(result.indices.step(2).all { result[it] == result[it+1] })
        assertTrue(result.all { abs(it.toInt()) <= 14128 })
    }

    @Test fun centreEmphasisMaintainsMidAndHalvesSideWithoutMixingFrequencies() {
        val input = ShortArray(rate*2)
        for (i in 0 until rate) {
            val mid = (10000*sin(2*PI*440*i/rate)).toInt()
            val side = (8000*sin(2*PI*880*i/rate)).toInt()
            input[i*2]=(mid+side).toShort()
            input[i*2+1]=(mid-side).toShort()
        }
        val result=input.copyOf()
        StereoPcmEnhancement(rate).process(result,0,result.size,StereoEnhancement.CENTRE_EMPHASIS)
        fun mid(data: ShortArray)=DoubleArray(rate) { (data[it*2].toInt()+data[it*2+1].toInt())/2.0 }
        fun side(data: ShortArray)=DoubleArray(rate) { (data[it*2].toInt()-data[it*2+1].toInt())/2.0 }
        val inMid=fit(mid(input),440)
        val inSide=fit(side(input),880)
        val outMid=fit(mid(result),440)
        val outSide=fit(side(result),880)
        val midDb=20*log10(outMid.amplitude/inMid.amplitude)
        val sideDb=20*log10(outSide.amplitude/inSide.amplitude)
        println("DSP mid_gain_db=$midDb side_gain_db=$sideDb mid_residual=${outMid.residualRatio} side_residual=${outSide.residualRatio}")
        assertTrue(abs(midDb)<0.01)
        assertTrue(sideDb in -6.04..-6.00)
        assertTrue(outMid.residualRatio<0.001 && outSide.residualRatio<0.001)
        assertTrue(result.all { abs(it.toInt())<=18000 })
    }

    @Test fun quietSignalAndSilenceRemainExactWhenNoAttenuationIsRequired() {
        val input=ShortArray(rate*2) { i ->
            (4000*sin(2*PI*997*(i/2)/rate)).toInt().toShort()
        }
        val actual=input.copyOf()
        val processor=StereoPcmEnhancement(rate)
        processor.process(actual,0,actual.size,StereoEnhancement.NIGHT)
        assertArrayEquals(input,actual)
        processor.process(shortArrayOf(-32768,32767),0,2,StereoEnhancement.NIGHT)
        val silence=ShortArray(rate*2)
        processor.process(silence,0,silence.size,StereoEnhancement.NIGHT)
        assertTrue(silence.all { it==0.toShort() })
    }
}
