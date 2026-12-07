package com.qingji.todo.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 待办图片附件本地持久化存储工具（Android 10+ ImageDecoder 原生实现，零第三方依赖）：
 * - 将用户从相册选择的图片按长边 <= 1600px 等比缩放并以 JPEG 85% 压缩保存至 App 私有目录 files/todo_images/；
 * - 避免 content:// URI 权限过期或系统相册删图后附件丢失；
 * - 加载缩略图/大图时自动降采样并使用 SOFTWARE 分配器，确保 Jetpack Compose asImageBitmap() 全机型稳定渲染。
 */
object TodoImageStorage {

    const val MAX_IMAGES_PER_TODO = 6
    private const val DIR_NAME = "todo_images"
    private const val MAX_SAVED_EDGE_PX = 1600
    private const val JPEG_QUALITY = 85

    fun imageDir(context: Context): File {
        return File(context.filesDir, DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    suspend fun savePickedImages(context: Context, uris: List<Uri>, maxToSave: Int): List<String> =
        withContext(Dispatchers.IO) {
            if (uris.isEmpty() || maxToSave <= 0) return@withContext emptyList()
            val saved = mutableListOf<String>()
            for (uri in uris.take(maxToSave)) {
                savePickedImage(context, uri)?.let { saved.add(it) }
            }
            saved
        }

    suspend fun savePickedImage(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val maxEdge = max(w, h)
                if (maxEdge > MAX_SAVED_EDGE_PX && w > 0 && h > 0) {
                    val scale = MAX_SAVED_EDGE_PX.toFloat() / maxEdge.toFloat()
                    val targetW = (w * scale).roundToInt().coerceAtLeast(1)
                    val targetH = (h * scale).roundToInt().coerceAtLeast(1)
                    decoder.setTargetSize(targetW, targetH)
                }
            }
            val outFile = File(imageDir(context), "todo_${UUID.randomUUID()}.jpg")
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, fos)
                fos.flush()
            }
            bitmap.recycle()
            outFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    suspend fun loadBitmap(path: String, maxEdgePx: Int = 240): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val file = File(path)
            if (!file.exists() || !file.isFile) return@withContext null
            val source = ImageDecoder.createSource(file)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val maxEdge = max(w, h)
                if (maxEdge > maxEdgePx && w > 0 && h > 0) {
                    val scale = maxEdgePx.toFloat() / maxEdge.toFloat()
                    val targetW = (w * scale).roundToInt().coerceAtLeast(1)
                    val targetH = (h * scale).roundToInt().coerceAtLeast(1)
                    decoder.setTargetSize(targetW, targetH)
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun deleteImageFiles(paths: List<String>) {
        paths.forEach { path ->
            try {
                val file = File(path)
                if (file.exists() && file.parentFile?.name == DIR_NAME) {
                    file.delete()
                }
            } catch (_: Exception) {
            }
        }
    }
}
