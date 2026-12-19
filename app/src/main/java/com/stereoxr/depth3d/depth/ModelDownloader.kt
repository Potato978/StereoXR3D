package com.stereoxr.depth3d.depth

import android.content.Context
import com.stereoxr.depth3d.core.model.DepthModelId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

class ModelDownloader(private val context: Context) {

    suspend fun download(
        modelId: DepthModelId,
        onProgress: (progress: Float, statusText: String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val descriptor = ModelCatalog.descriptors.getValue(modelId)
        val destination = ModelCatalog.resolveModelFile(context, modelId)
        val tempFile = File(destination.parentFile, "${destination.name}.part")

        runCatching {
            onProgress(0f, "Connecting for ${descriptor.id.shortName}...")
            val connection = (URL(descriptor.downloadUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "StereoXR3D-Android/1.0")
            }

            try {
                val responseCode = connection.responseCode
                if (responseCode !in 200..299) {
                    error("HTTP $responseCode while downloading ${descriptor.fileName}")
                }

                val totalBytes = connection.contentLengthLong.coerceAtLeast(1L)
                var downloaded = 0L

                connection.inputStream.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (connection.contentLengthLong > 0L) {
                                val pct = (downloaded.toFloat() / totalBytes).coerceIn(0f, 1f)
                                onProgress(pct, "Downloading ${descriptor.id.shortName}: ${(pct * 100).toInt()}%")
                            } else {
                                onProgress(0.5f, "Downloading ${descriptor.id.shortName}: ${downloaded / 1024} KB")
                            }
                        }
                        output.flush()
                    }
                }

                if (tempFile.length() < 1024L) {
                    error("Downloaded file appears incomplete (${tempFile.length()} bytes)")
                }

                if (destination.exists()) {
                    destination.delete()
                }
                if (!tempFile.renameTo(destination)) {
                    tempFile.copyTo(destination, overwrite = true)
                    tempFile.delete()
                }

                onProgress(1f, "${descriptor.id.shortName} ready")
                destination
            } finally {
                connection.disconnect()
            }
        }.onFailure {
            if (tempFile.exists()) tempFile.delete()
            onProgress(0f, "Download failed (using fallback estimator)")
        }
    }
}
