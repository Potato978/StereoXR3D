package com.stereoxr.depth3d.depth

import android.content.Context
import com.stereoxr.depth3d.core.model.DepthModelId
import java.io.File

enum class ModelFormat {
    ONNX,
    LITERT_TFLITE
}

data class ModelDescriptor(
    val id: DepthModelId,
    val displayName: String,
    val format: ModelFormat,
    val fileName: String,
    val downloadUrl: String,
    val approxSizeMb: Int,
    val defaultResolution: Int,
    val patchSize: Int = 1,
    val mean: FloatArray = floatArrayOf(0.485f, 0.456f, 0.406f),
    val std: FloatArray = floatArrayOf(0.229f, 0.224f, 0.225f)
)

object ModelCatalog {
    val descriptors: Map<DepthModelId, ModelDescriptor> = mapOf(
        DepthModelId.DEPTH_ANYTHING_V2_SMALL_INT8 to ModelDescriptor(
            id = DepthModelId.DEPTH_ANYTHING_V2_SMALL_INT8,
            displayName = "Depth Anything V2 Small (INT8)",
            format = ModelFormat.ONNX,
            fileName = "depth_anything_v2_vits_int8.onnx",
            downloadUrl = "https://huggingface.co/onnx-community/depth-anything-v2-small/resolve/main/onnx/model_quantized.onnx",
            approxSizeMb = 25,
            defaultResolution = 252, // 18 * 14 (DINOv2 patch size 14)
            patchSize = 14
        ),
        DepthModelId.MIDAS_V21_SMALL to ModelDescriptor(
            id = DepthModelId.MIDAS_V21_SMALL,
            displayName = "MiDaS v2.1 Small",
            format = ModelFormat.ONNX,
            fileName = "midas_v21_small_256.onnx",
            downloadUrl = "https://huggingface.co/Qualcomm/Midas-V2/resolve/main/Midas-V2_float.onnx",
            approxSizeMb = 64,
            defaultResolution = 256,
            patchSize = 1
        )
    )

    fun modelsDir(context: Context): File = File(context.filesDir, "depth_models").apply {
        if (!exists()) mkdirs()
    }

    fun resolveModelFile(context: Context, modelId: DepthModelId): File {
        val descriptor = descriptors.getValue(modelId)
        return File(modelsDir(context), descriptor.fileName)
    }

    fun isModelAvailable(context: Context, modelId: DepthModelId): Boolean {
        val file = resolveModelFile(context, modelId)
        return file.exists() && file.length() > 1024L
    }
}
