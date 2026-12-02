package com.heychats.data

/**
 * Curated, verified ONNX text-to-image models that fit a phone.
 *
 * Every entry was checked against the Hugging Face file tree: the repository must ship
 *   tokenizer/vocab.json, tokenizer/merges.txt, text_encoder/model.onnx,
 *   unet/model.onnx, vae_decoder/model.onnx
 * (plus any external weight files the graph references), which is exactly what [com.heychats.img.ImageEngine]
 * loads. All of them are SD 1.5 architecture, so the same engine, tokenizer and sampler work.
 *
 * [steps] and [guidance] are the sampling settings that suit each model: LCM-distilled models are
 * trained to work in a handful of steps at low guidance, classic SD 1.5 needs the usual ~20 steps / cfg 7.
 */
data class ImageModelSpec(
    val id: String,
    val name: String,
    val repoId: String,
    val blurb: String,
    val approxBytes: Long,
    val steps: Int,
    val guidance: Float,
    val defaultSize: Int,
    val negative: String,
    val badge: String,
    val fp16: Boolean,
    val files: List<String>,
    /**
     * LCM-distilled checkpoint: needs the consistency-model sampler (boundary conditions +
     * renoising), not plain DDIM. Selected in [com.heychats.img.ImageEngine] at load time.
     */
    val lcm: Boolean = false,
)

object ImageModels {

    private val BASE_FILES = listOf(
        "tokenizer/vocab.json",
        "tokenizer/merges.txt",
        "text_encoder/model.onnx",
        "unet/model.onnx",
        "vae_decoder/model.onnx",
    )

    // Order matters: this is what the app recommends. fp32 first, because ONNX Runtime's CPU
    // execution provider — the only one that works reliably on every phone — does not implement
    // the fp16 convolution nodes used by the smaller exports.
    val all: List<ImageModelSpec> = listOf(
        ImageModelSpec(
            id = "lcm-dreamshaper",
            name = "DreamShaper LCM",
            repoId = "aislamov/lcm-dreamshaper-v7-onnx",
            blurb = "Recommended. 4–8 steps, runs on any phone. Fantasy, portraits and photos.",
            approxBytes = 2_090_000_000L,
            steps = 8,
            guidance = 1.5f,
            defaultSize = 384,
            negative = "blurry, low quality, deformed, watermark, text, extra limbs",
            badge = "2 GB",
            fp16 = false,
            files = BASE_FILES + listOf("unet/model.onnx_data", "vae_decoder/model.onnx_data"),
            lcm = true,
        ),
        ImageModelSpec(
            id = "lcm-dreamshaper-fp16",
            name = "DreamShaper LCM · fp16 (experimental)",
            repoId = "jdp8/lcm-dreamshaper-v7-onnx",
            blurb = "Half the size, but fp16 maths often fails on phone CPUs. Try only if the others fail.",
            approxBytes = 2_070_000_000L,
            steps = 8,
            guidance = 1.5f,
            defaultSize = 384,
            negative = "blurry, low quality, deformed, watermark, text, extra limbs",
            badge = "2 GB",
            fp16 = true,
            files = BASE_FILES,
            lcm = true,
        ),
        ImageModelSpec(
            id = "lcm-dreamshaper-fp32",
            name = "DreamShaper LCM · full",
            repoId = "TheyCallMeHex/LCM-Dreamshaper-V7-ONNX",
            blurb = "Single-file fp32 export. Highest fidelity, needs ~5 GB free storage.",
            approxBytes = 4_140_000_000L,
            steps = 8,
            guidance = 1.5f,
            defaultSize = 448,
            negative = "blurry, low quality, deformed, watermark, text, extra limbs",
            badge = "4.1 GB",
            fp16 = false,
            files = BASE_FILES + listOf("unet/model.onnx_data"),
            lcm = true,
        ),
        ImageModelSpec(
            id = "sd15",
            name = "Stable Diffusion 1.5",
            repoId = "onnx-community/stable-diffusion-v1-5-ONNX",
            blurb = "The classic baseline. 20+ steps, general purpose, broad style range.",
            approxBytes = 4_130_000_000L,
            steps = 20,
            guidance = 7f,
            defaultSize = 384,
            negative = "blurry, low quality, watermark, text, deformed",
            badge = "4.1 GB",
            fp16 = false,
            files = BASE_FILES + listOf("unet/weights.pb"),
        ),
    )

    fun byId(id: String?): ImageModelSpec? = all.firstOrNull { it.id == id }

    fun byRepo(repoId: String): ImageModelSpec? = all.firstOrNull { it.repoId == repoId }

    fun forPack(pack: ImagePack): ImageModelSpec? =
        byId(pack.specId) ?: byRepo(pack.repoId)

    /** Files to fetch for a repository, falling back to [specId]'s layout when known. */
    fun filesFor(repoId: String, specId: String?): List<String> =
        (byId(specId) ?: byRepo(repoId))?.files ?: BASE_FILES
}
