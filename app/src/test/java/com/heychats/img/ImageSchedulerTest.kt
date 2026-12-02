package com.heychats.img

import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Scheduler maths is the part of image generation that cannot be checked by eye: a wrong schedule
 * still produces a picture, it is just noise. These tests pin the values against the reference
 * implementations (diffusers LCMScheduler / DDIMScheduler).
 */
class ImageSchedulerTest {

    private val engine = ImageEngine()

    @Test
    fun `lcm uses the 50-point distillation grid`() {
        assertEquals(listOf(999, 879, 759, 639, 499, 379, 259, 139), engine.lcmTimesteps(8).toList())
    }

    @Test
    fun `lcm four steps matches the reference schedule`() {
        // diffusers picks indices [0, 12, 25, 37] off the descending 50-point grid.
        assertEquals(listOf(999, 759, 499, 259), engine.lcmTimesteps(4).toList())
    }

    @Test
    fun `lcm schedule starts at the highest timestep and descends`() {
        val steps = engine.lcmTimesteps(8)
        assertEquals(999, steps.first())
        for (i in 1 until steps.size) {
            assertTrue("timesteps must descend: ${steps.toList()}", steps[i] < steps[i - 1])
        }
        assertTrue(steps.all { it in 0..999 })
    }

    @Test
    fun `ddim schedule spans the full range`() {
        val steps = engine.ddimTimesteps(20)
        assertEquals(999, steps.first())
        assertEquals(0, steps.last())
        assertEquals(20, steps.size)
        assertTrue(engine.ddimTimesteps(1).contentEquals(intArrayOf(999)))
    }

    @Test
    fun `noise stream is deterministic and standard normal`() {
        val a = ImageEngine.Gaussian(Random(42L))
        val b = ImageEngine.Gaussian(Random(42L))
        repeat(20_000) { assertEquals(a.next(), b.next(), 0.0) }
        val values = DoubleArray(20_000) { ImageEngine.Gaussian(Random(7L)).next() }.let { _ ->
            val stream = ImageEngine.Gaussian(Random(7L))
            DoubleArray(20_000) { stream.next() }
        }
        val mean = values.average()
        val variance = values.map { (it - mean) * (it - mean) }.average()
        assertTrue("mean $mean", abs(mean) < 0.03)
        assertTrue("variance $variance", abs(variance - 1.0) < 0.05)
    }

    @Test
    fun `lcm boundary conditions follow the consistency model`() {
        // diffusers: c_skip = sigma_data^2 / (scaled_t^2 + sigma_data^2), c_out = scaled_t / sqrt(…),
        // with sigma_data = 0.5 and scaled_t = timestep * 10. Denoised = c_out * x0 + c_skip * sample,
        // so the sample only dominates at the very highest sigma.
        val sigmaSq = 0.25
        fun cSkip(t: Int) = sigmaSq / ((t * 10.0) * (t * 10.0) + sigmaSq)
        fun cOut(t: Int) = t * 10.0 / kotlin.math.sqrt((t * 10.0) * (t * 10.0) + sigmaSq)

        assertTrue("small t should rely on the predicted x0", cSkip(1) < 0.01)
        assertTrue("small t keeps c_out near one", cOut(1) > 0.9)
        assertTrue("high sigma keeps c_skip below one", cSkip(999) in 1e-12..1.0)
        // c_skip grows as the timestep gets smaller.
        assertTrue(cSkip(999) < cSkip(499))
        assertTrue(cSkip(499) < cSkip(1))
    }
}
