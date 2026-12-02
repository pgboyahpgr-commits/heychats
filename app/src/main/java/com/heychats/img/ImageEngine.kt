package com.heychats.img

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import ai.onnxruntime.providers.NNAPIFlags
import java.util.EnumSet
import android.graphics.Bitmap
import android.util.Log
import com.heychats.data.ImageModelSpec
import com.heychats.data.ImageModels
import com.heychats.data.ImagePack
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.LongBuffer
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Text-to-image diffusion fully on device with ONNX Runtime.
 *
 * Expects a diffusers / transformers.js style ONNX export:
 *   tokenizer/vocab.json, tokenizer/merges.txt
 *   text_encoder/model.onnx
 *   unet/model.onnx (+ external weights.pb / model.onnx_data)
 *   vae_decoder/model.onnx
 *
 * Sampling is DDIM with classifier-free guidance. Input/output tensor names *and* element types
 * are detected dynamically, so fp32 exports and the smaller fp16 exports both work without code
 * changes. LCM-distilled checkpoints use the same DDIM update and simply run with fewer steps and
 * lower guidance (see [com.heychats.data.ImageModels]).
 */
class ImageEngine {

    // Created on first use: loading the 17 MB ONNX Runtime native library does not belong on the
    // main thread during app start.
    private val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }
    private var textEncoder: OrtSession? = null
    private var unet: OrtSession? = null
    private var vae: OrtSession? = null
    private var tokenizer: ClipTokenizer? = null
    private var currentDir: String? = null
    private var unetIO: UnetIO? = null

    /**
     * LCM-distilled checkpoints must be sampled with the consistency-model boundary conditions, not
     * a plain DDIM update. Detected from the checkpoint family first (see [ImageModelSpec.lcm]) and
     * from the graph itself as a fallback: LCM UNets take the extra `timestep_cond` input.
     */
    private var lcm = false

    data class Params(
        val prompt: String,
        val negative: String,
        val steps: Int,
        val guidance: Float,
        val size: Int,
        val seed: Long,
    )

    private data class UnetIO(
        val latentName: String,
        val timeName: String,
        val contextName: String,
        val timeType: OnnxJavaType,
        /**
         * Extra required inputs some exports declare, such as the `timestep_cond` zeros tensor that
         * LCM / SD-turbo UNets take. Feeding only three inputs made those graphs fail with
         * "Missing Input: timestep_cond".
         */
        val extraInputs: List<Pair<String, LongArray>>,
    )

    /** Which execution provider actually built the sessions; shown in logs and the UI. */
    var loadedAccelerator: String = "CPU"
        private set

    /**
     * Providers are tried in this order. XNNPACK accelerates the fp32 convolutions these exports
     * use and copes with dynamic batch shapes; NNAPI can reach a phone's NPU; plain CPU is the
     * guaranteed fallback. A provider that cannot build any of the three graphs is skipped
     * whole, so a device never ends up with a half-accelerated pack.
     */
    private enum class Accelerator(val label: String) { XNNPACK("XNNPACK"), NNAPI("NNAPI"), CPU("CPU") }

    private val accelOrder = listOf(Accelerator.XNNPACK, Accelerator.NNAPI, Accelerator.CPU)

    fun isLoadedFor(pack: ImagePack): Boolean = currentDir == pack.dir && unet != null

    fun isLoaded(): Boolean = unet != null

    fun load(pack: ImagePack): String? {
        if (isLoadedFor(pack)) return null
        close()
        val dir = File(pack.dir)
        val vocab = File(dir, "tokenizer/vocab.json")
        val merges = File(dir, "tokenizer/merges.txt")
        val te = File(dir, "text_encoder/model.onnx")
        val un = File(dir, "unet/model.onnx")
        val vd = File(dir, "vae_decoder/model.onnx")
        val missing = listOf(vocab, merges, te, un, vd).filterNot { it.exists() }
        if (missing.isNotEmpty()) {
            return "Image model is incomplete (missing ${missing.first().name}). Delete the pack and download it again."
        }
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 8)
        var lastError: Throwable? = null
        for (accel in accelOrder) {
            try {
                loadWith(accel, vocab, merges, te, un, vd, threads)
                val spec = ImageModels.forPack(pack)
                lcm = spec?.lcm ?: run {
                    val extra = unetIO?.extraInputs?.map { it.first.lowercase() } ?: emptyList()
                    extra.any { it.contains("timestep_cond") || it.contains("guidance") }
                }
                loadedAccelerator = accel.label
                currentDir = pack.dir
                Log.i("ImageEngine", "Image model loaded on ${accel.label} with $threads threads")
                return null
            } catch (t: Throwable) {
                lastError = t
                Log.w("ImageEngine", "${accel.label} could not load the pack; trying the next provider", t)
                close()
            }
        }
        return "Could not load the image model: ${lastError?.message ?: lastError?.javaClass?.simpleName ?: "unknown error"}"
    }

    /**
     * Builds all three graphs with one provider. Session options are created per attempt and left to
     * the GC: they are only read while a session is being built, and keeping the reference alive is
     * safer than closing a native handle a freshly built session may still hold.
     */
    private fun loadWith(
        accel: Accelerator,
        vocab: File,
        merges: File,
        te: File,
        un: File,
        vd: File,
        threads: Int,
    ) {
        tokenizer = ClipTokenizer.fromFiles(vocab.readText(), merges.readText())
        val opts = OrtSession.SessionOptions()
        try {
            opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            opts.setIntraOpNumThreads(threads)
            opts.setInterOpNumThreads(1)
            when (accel) {
                Accelerator.XNNPACK -> opts.addXnnpack(mapOf("num_threads" to threads.toString()))
                Accelerator.NNAPI -> opts.addNnapi(EnumSet.of(NNAPIFlags.USE_FP16))
                Accelerator.CPU -> Unit
            }
            textEncoder = env.createSession(te.absolutePath, opts)
            unet = env.createSession(un.absolutePath, opts)
            vae = env.createSession(vd.absolutePath, opts)
        } finally {
            // Session options are only needed while building; leaving them to the GC leaked
            // native memory on every provider retry.
            runCatching { opts.close() }
        }
        unetIO = detectUnetIO(unet ?: throw IllegalStateException("UNet session was not created"))
    }

    fun generate(p: Params, onStep: (Int, Int) -> Unit, onStatus: (String) -> Unit): Bitmap {
        val tok = tokenizer ?: throw IllegalStateException("Image model is not loaded")
        val te = textEncoder ?: throw IllegalStateException("Image model is not loaded")
        val un = unet ?: throw IllegalStateException("Image model is not loaded")
        val vd = vae ?: throw IllegalStateException("Image model is not loaded")
        val io = unetIO ?: throw IllegalStateException("Image model is not loaded")

        val size = p.size.coerceIn(128, 768)
        var latent = size / 8
        if (latent % 2 != 0) latent += 1
        val latentDim = 4L * latent * latent

        onStatus("Encoding prompt…")
        val cond = encodeText(tok, te, p.prompt)
        val dim = cond.size / 77
        val uncond = encodeText(tok, te, p.negative.ifBlank { "low quality, worst quality, jpeg artifacts, blurry" })

        val context = FloatArray(2 * 77 * dim)
        System.arraycopy(uncond, 0, context, 0, 77 * dim)
        System.arraycopy(cond, 0, context, 77 * dim, 77 * dim)

        val latentCount = latentDim.toInt()
        val rand = Random(p.seed)
        val noiseSource = Gaussian(rand)
        // A single latent drives both halves of the classifier-free-guidance batch. Keeping one
        // copy is what makes CFG correct: the previous code advanced only the first half, so the
        // unconditional branch kept seeing pure initial noise at every step and the guided
        // prediction turned into coloured noise.
        val latentBuf = FloatArray(latentCount) { noiseSource.nextFloat() }
        val cfgBatch = FloatArray(2 * latentCount)

        val alphasCumprod = scaledLinearSchedule(1000)
        val steps = p.steps.coerceIn(1, 50)
        val timesteps = if (lcm) lcmTimesteps(steps) else ddimTimesteps(steps)

        onStatus("Diffusing…")
        onStep(0, steps)
        val latentShape = longArrayOf(2, 4, latent.toLong(), latent.toLong())
        val contextShape = longArrayOf(2, 77, dim.toLong())
        val guidance = p.guidance.coerceAtLeast(1f)
        for (idx in timesteps.indices) {
            val t = timesteps[idx]
            val last = idx == timesteps.size - 1
            val alphaT = alphasCumprod[t.coerceIn(0, 999)]
            val alphaPrev = if (last) {
                1.0
            } else {
                alphasCumprod[timesteps[idx + 1].coerceIn(0, 999)]
            }

            System.arraycopy(latentBuf, 0, cfgBatch, 0, latentCount)
            System.arraycopy(latentBuf, 0, cfgBatch, latentCount, latentCount)

            val inputs = HashMap<String, OnnxTensor>()
            inputs[io.latentName] = floatTensor(un, io.latentName, cfgBatch, latentShape)
            inputs[io.contextName] = floatTensor(un, io.contextName, context, contextShape)
            inputs[io.timeName] = timeTensor(io.timeType, t)
            // Optional tensors are constant zeros for the whole run (LCM uses them as "no
            // classifier-free guidance embedding").
            io.extraInputs.forEach { (name, shape) ->
                val count = shape.fold(1L) { acc, axis -> acc * axis }.toInt()
                inputs[name] = floatTensor(un, name, FloatArray(count), shape)
            }

            val eps: FloatArray
            try {
                un.run(inputs).use { result ->
                    eps = readRank4(result, 2, 4, latent)
                }
            } finally {
                inputs.values.forEach { runCatching { it.close() } }
            }

            val sqrtAlpha = sqrt(alphaT)
            val sqrtBeta = sqrt(1.0 - alphaT)
            val sqrtPrev = sqrt(alphaPrev)
            val sqrtOneMinusPrev = sqrt(1.0 - alphaPrev)
            // Consistency-model boundary conditions (sigma_data = 0.5, timestep_scaling = 10).
            val scaledT = t * 10.0
            val sigmaSq = 0.25
            val cSkip = sigmaSq / (scaledT * scaledT + sigmaSq)
            val cOut = scaledT / sqrt(scaledT * scaledT + sigmaSq)
            for (j in 0 until latentCount) {
                val uncondEps = eps[j]
                val condEps = eps[j + latentCount]
                val guided = uncondEps + guidance * (condEps - uncondEps)
                val x = latentBuf[j].toDouble()
                if (lcm) {
                    // LCM: epsilon prediction -> x0 -> boundary-condition denoise -> renoise.
                    val predX0 = (x - sqrtBeta * guided) / sqrtAlpha
                    val denoised = cOut * predX0 + cSkip * x
                    latentBuf[j] = if (last) {
                        denoised.toFloat()
                    } else {
                        (sqrtPrev * denoised + sqrtOneMinusPrev * noiseSource.next()).toFloat()
                    }
                } else {
                    // DDIM, deterministic.
                    val predX0 = (x - sqrtBeta * guided) / sqrtAlpha
                    latentBuf[j] = (sqrtPrev * predX0 + sqrtOneMinusPrev * guided).toFloat()
                }
            }
            onStep(idx + 1, steps)
        }

        onStatus("Decoding image…")
        val scaled = FloatArray(latentCount) { index -> latentBuf[index] / 0.18215f }
        val vaeName = vd.inputNames.first()
        val vaeShape = longArrayOf(1, 4, latent.toLong(), latent.toLong())
        val vaeTensor = floatTensor(vd, vaeName, scaled, vaeShape)
        val outSize = latent * 8
        val pixels = FloatArray(3 * outSize * outSize)
        try {
            vd.run(mapOf(vaeName to vaeTensor)).use { result ->
                for (entry in result) {
                    val value = entry.value
                    if (value is OnnxTensor) {
                        val info = value.info as TensorInfo
                        if (info.shape.size == 4) {
                            val data = readFloats(value) ?: continue
                            data.copyInto(pixels, 0, 0, minOf(data.size, pixels.size))
                            break
                        }
                    }
                }
            }
        } finally {
            vaeTensor.close()
        }

        return toBitmap(pixels, outSize)
    }

    // ------------------------------------------------------------ tensor helpers

    /** Feeds float data using whatever element type the graph declares (fp32 or fp16 exports). */
    private fun floatTensor(session: OrtSession, name: String, values: FloatArray, shape: LongArray): OnnxTensor {
        val type = (session.inputInfo[name]?.info as? TensorInfo)?.type
        if (type == OnnxJavaType.FLOAT16) {
            val buffer = ByteBuffer.allocateDirect(values.size * 2).order(ByteOrder.nativeOrder())
            val shorts = buffer.asShortBuffer()
            for (v in values) shorts.put(halfBits(v))
            buffer.rewind()
            return OnnxTensor.createTensor(env, buffer, shape, OnnxJavaType.FLOAT16)
        }
        return OnnxTensor.createTensor(env, FloatBuffer.wrap(values), shape)
    }

    private fun timeTensor(type: OnnxJavaType, timestep: Int): OnnxTensor {
        val shape = longArrayOf(1)
        return when (type) {
            OnnxJavaType.INT64 -> OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(timestep.toLong())), shape)
            OnnxJavaType.INT32 -> OnnxTensor.createTensor(env, IntBuffer.wrap(intArrayOf(timestep)), shape)
            OnnxJavaType.FLOAT16 -> {
                val buffer = ByteBuffer.allocateDirect(2).order(ByteOrder.nativeOrder())
                buffer.asShortBuffer().put(halfBits(timestep.toFloat()))
                buffer.rewind()
                OnnxTensor.createTensor(env, buffer, shape, OnnxJavaType.FLOAT16)
            }
            else -> OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(timestep.toFloat())), shape)
        }
    }

    private fun tokenTensor(session: OrtSession, inputName: String, ids: LongArray): OnnxTensor {
        val type = (session.inputInfo[inputName]?.info as? TensorInfo)?.type
        val shape = longArrayOf(1, ids.size.toLong())
        return if (type == OnnxJavaType.INT32) {
            OnnxTensor.createTensor(env, IntBuffer.wrap(IntArray(ids.size) { ids[it].toInt() }), shape)
        } else {
            OnnxTensor.createTensor(env, LongBuffer.wrap(ids), shape)
        }
    }

    /** Reads a tensor as floats, converting fp16 outputs. */
    private fun readFloats(tensor: OnnxTensor): FloatArray? {
        val info = tensor.info as? TensorInfo ?: return null
        return if (info.type == OnnxJavaType.FLOAT16) {
            val shorts = tensor.shortBuffer
            val out = FloatArray(shorts.remaining())
            for (index in out.indices) out[index] = halfToFloat(shorts.get())
            out
        } else {
            val floats = tensor.floatBuffer
            val out = FloatArray(floats.remaining())
            floats.get(out)
            out
        }
    }

    private fun readRank4(result: OrtSession.Result, b: Int, c: Int, hw: Int): FloatArray {
        val expected = b * c * hw * hw
        for (entry in result) {
            val value = entry.value
            if (value is OnnxTensor) {
                val info = value.info as TensorInfo
                val shape = info.shape
                if (shape.size == 4 && shape[0].toInt() == b && shape[1].toInt() == c) {
                    val data = readFloats(value) ?: continue
                    // A short buffer used to be returned as-is and crashed on the first indexed
                    // read in the sampler; fail with a clear message instead.
                    if (data.size < expected) throw IllegalStateException("UNet output was truncated")
                    return data.copyOf(expected)
                }
            }
        }
        throw IllegalStateException("UNet returned an unexpected output shape")
    }

    private fun encodeText(tok: ClipTokenizer, session: OrtSession, text: String): FloatArray {
        val ids = tok.encode(text)
        val inputs = HashMap<String, OnnxTensor>()
        try {
            // CLIP exports differ: some take only input_ids, others also require attention_mask
            // (and a few declare token_type_ids). Feed every integer input the graph declares
            // instead of assuming the first one is the only one, which used to fail with
            // "Missing Input: attention_mask".
            for ((name, node) in session.inputInfo) {
                val info = node.info as? TensorInfo ?: continue
                if (info.type != OnnxJavaType.INT64 && info.type != OnnxJavaType.INT32) continue
                val lower = name.lowercase()
                val values = when {
                    lower.contains("mask") -> LongArray(ids.size) { 1L }
                    else -> ids
                }
                inputs[name] = tokenTensor(session, name, values)
            }
            if (inputs.isEmpty()) throw IllegalStateException("text_encoder has no integer input")
            session.run(inputs).use { result ->
                for (entry in result) {
                    val value = entry.value
                    if (value is OnnxTensor) {
                        val info = value.info as TensorInfo
                        if (info.shape.size == 3) {
                            return readFloats(value) ?: continue
                        }
                    }
                }
            }
        } finally {
            inputs.values.forEach { runCatching { it.close() } }
        }
        throw IllegalStateException("text_encoder returned no embedding tensor")
    }

    /**
     * Works out which graph input is the latent, the timestep and the text embedding.
     * Ranks are the reliable signal: the latent is a 4D NCHW tensor whose *second* axis is the
     * 4 latent channels (its last axis is the image size, so looking there misclassifies every
     * 384 px run), the embedding is 3D, and the timestep is scalar.
     */
    private fun detectUnetIO(session: OrtSession): UnetIO {
        var latent: String? = null
        var time: String? = null
        var ctx: String? = null
        var timeType = OnnxJavaType.FLOAT
        for ((name, node) in session.inputInfo) {
            val info = node.info as? TensorInfo ?: continue
            val shape = info.shape
            val lower = name.lowercase()
            // `timestep_cond` is scalar-ish in name but shaped [batch, 256]: only the real
            // timestep is 0-d or 1-d, so rank comes first.
            if (shape.size <= 1) {
                time = name
                timeType = info.type
                continue
            }
            if (shape.size == 4) {
                val channels = shape[1]
                if ((channels in 1..16L || channels < 0) && latent == null) {
                    latent = name
                } else {
                    ctx = name
                }
                continue
            }
            if (shape.size == 3) {
                ctx = name
            }
        }
        val latentName = latent ?: "sample"
        var contextName = ctx ?: "encoder_hidden_states"
        if (contextName == latentName) contextName = "encoder_hidden_states"

        // Everything not classified above still has to be fed, or ORT rejects the run.
        val extras = ArrayList<Pair<String, LongArray>>()
        for ((name, node) in session.inputInfo) {
            if (name == latentName || name == contextName || name == time) continue
            val info = node.info as? TensorInfo ?: continue
            if (info.type != OnnxJavaType.FLOAT && info.type != OnnxJavaType.FLOAT16) continue
            val declared = info.shape
            // The leading axis is the batch (dynamic in these exports, and always 2 for
            // classifier-free guidance). Any other dynamic axis cannot be guessed safely, so the
            // input is left out and the runtime reports it.
            if (declared.drop(1).any { it <= 0 }) continue
            val shape = LongArray(declared.size) { index -> if (index == 0) 2L else declared[index] }
            extras += name to shape
        }

        return UnetIO(
            latentName = latentName,
            timeName = time ?: "timestep",
            contextName = contextName,
            timeType = timeType,
            extraInputs = extras,
        )
    }

    private fun halfBits(f: Float): Short {
        val bits = java.lang.Float.floatToIntBits(f)
        val sign = (bits ushr 16) and 0x8000
        val exp = (bits ushr 23) and 0xFF
        val mant = bits and 0x7FFFFF
        if (exp == 255) return (sign or 0x7C00 or (if (mant != 0) 0x200 else 0)).toShort()
        val newExp = exp - 127 + 15
        if (newExp >= 31) return (sign or 0x7C00).toShort()
        if (newExp <= 0) {
            if (newExp < -10) return sign.toShort()
            val withHidden = mant or 0x800000
            val shift = 14 - newExp
            var half = withHidden ushr shift
            if ((withHidden ushr (shift - 1)) and 1 == 1) half++
            return (sign or half).toShort()
        }
        var half = sign or (newExp shl 10) or (mant ushr 13)
        if (mant and 0x1000 != 0) half++
        return half.toShort()
    }

    private fun halfToFloat(h: Short): Float {
        val bits = h.toInt() and 0xFFFF
        val sign = bits ushr 15
        val exp = (bits ushr 10) and 0x1F
        val mant = bits and 0x3FF
        val value = when {
            exp == 0 -> if (mant == 0) 0f else (mant / 1024f) * Math.pow(2.0, -14.0).toFloat()
            exp == 31 -> if (mant == 0) Float.POSITIVE_INFINITY else Float.NaN
            else -> (1f + mant / 1024f) * Math.pow(2.0, (exp - 15).toDouble()).toFloat()
        }
        return if (sign == 1) -value else value
    }

    /**
     * LCM inference timesteps: pick `steps` points off the 50-point distillation grid
     * (`k = 1000 / 50`, grid = `i * k - 1`), evenly spaced in indices, highest first.
     * For 8 steps on SD 1.5 this is 999, 879, 759, 639, 499, 379, 259, 139.
     */
    internal fun lcmTimesteps(steps: Int): IntArray {
        val origin = 50
        val k = 1000 / origin
        val grid = IntArray(origin) { (it + 1) * k - 1 } // 19, 39, … 999
        val descending = grid.reversedArray()
        val n = steps.coerceIn(1, origin)
        return IntArray(n) { index ->
            val source = kotlin.math.floor(index.toDouble() * origin / n).toInt().coerceIn(0, origin - 1)
            descending[source]
        }
    }

    /** DDIM timesteps: evenly spaced from 999 down to 0. */
    internal fun ddimTimesteps(steps: Int): IntArray {
        val n = steps.coerceIn(1, 50)
        if (n == 1) return intArrayOf(999)
        return IntArray(n) { s -> (999.0 - s * (999.0 / (n - 1))).roundToInt().coerceIn(0, 999) }
    }

    /** Box-Muller Gaussian stream; deterministic for a seed, and shared by every step. */
    internal class Gaussian(private val rand: Random) {
        private var spare = 0.0
        private var hasSpare = false

        fun next(): Double {
            if (hasSpare) {
                hasSpare = false
                return spare
            }
            var u1: Double
            do {
                u1 = rand.nextDouble()
            } while (u1 <= 1e-12)
            val u2 = rand.nextDouble()
            val mag = sqrt(-2.0 * ln(u1))
            spare = mag * sin(2 * Math.PI * u2)
            hasSpare = true
            return mag * cos(2 * Math.PI * u2)
        }

        fun nextFloat(): Float = next().toFloat()
    }

    private fun scaledLinearSchedule(n: Int): DoubleArray {
        val betas = DoubleArray(n)
        val start = 0.00085
        val end = 0.012
        val sqrtStart = sqrt(start)
        val sqrtEnd = sqrt(end)
        for (i in 0 until n) {
            val s = sqrtStart + (sqrtEnd - sqrtStart) * i / (n - 1.0)
            betas[i] = s * s
        }
        val alphasCumprod = DoubleArray(n)
        var acc = 1.0
        for (i in 0 until n) {
            acc *= (1.0 - betas[i])
            alphasCumprod[i] = acc
        }
        return alphasCumprod
    }

    private fun toBitmap(data: FloatArray, size: Int): Bitmap {
        require(data.size >= 3 * size * size) { "VAE produced an incomplete image" }
        val pixels = IntArray(size * size)
        val plane = size * size
        for (i in 0 until plane) {
            val r = ((data[i] * 0.5f + 0.5f) * 255f).roundToInt().coerceIn(0, 255)
            val g = ((data[plane + i] * 0.5f + 0.5f) * 255f).roundToInt().coerceIn(0, 255)
            val b = ((data[2 * plane + i] * 0.5f + 0.5f) * 255f).roundToInt().coerceIn(0, 255)
            pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }

    fun close() {
        runCatching { textEncoder?.close() }
        runCatching { unet?.close() }
        runCatching { vae?.close() }
        textEncoder = null
        unet = null
        vae = null
        tokenizer = null
        unetIO = null
        currentDir = null
    }
}
