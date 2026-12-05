package dev.anilbeesetti.nextplayer.feature.player

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.createBitmap
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object VideoFrameCapturer {

    data class CaptureResult(
        val savedUri: Uri,
        val width: Int,
        val height: Int,
        val displayName: String,
    )

    fun findActiveSurfaceView(rootView: View?): SurfaceView? {
        if (rootView == null || !rootView.isShown) return null
        if (rootView is SurfaceView) {
            val surface = rootView.holder?.surface
            if (surface != null && surface.isValid && rootView.width > 0 && rootView.height > 0) {
                return rootView
            }
            return null
        }
        if (rootView is ViewGroup) {
            for (i in rootView.childCount - 1 downTo 0) {
                val found = findActiveSurfaceView(rootView.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    suspend fun captureExactFrame(
        context: Context,
        surfaceView: SurfaceView?,
        videoWidth: Int,
        videoHeight: Int,
        mediaUri: Uri?,
        positionMs: Long,
        titleHint: String? = null,
    ): Result<CaptureResult> = runCatching {
        val surfaceBitmap = if (surfaceView != null && surfaceView.holder?.surface?.isValid == true) {
            runCatching {
                copyFromSurfaceView(
                    surfaceView = surfaceView,
                    targetWidth = videoWidth.takeIf { it > 0 } ?: surfaceView.width,
                    targetHeight = videoHeight.takeIf { it > 0 } ?: surfaceView.height,
                )
            }.getOrNull()
        } else {
            null
        }

        val bitmap = surfaceBitmap ?: withContext(Dispatchers.IO) {
            val uri = mediaUri ?: error("No active video surface or media URI")
            extractWithRetrieverFallback(context, uri, positionMs)
        }

        withContext(Dispatchers.IO) {
            try {
                val safeTitle = (titleHint ?: mediaUri?.lastPathSegment ?: "Frame")
                    .substringBeforeLast('.')
                    .replace(Regex("""[\\/:*?"<>|]"""), "_")
                    .trim()
                    .ifEmpty { "Frame" }
                    .take(40)
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
                val fileName = "${safeTitle}_${stamp}.png"

                val savedUri = saveBitmapAsPng(context, bitmap, fileName)
                CaptureResult(
                    savedUri = savedUri,
                    width = bitmap.width,
                    height = bitmap.height,
                    displayName = fileName,
                )
            } finally {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        }
    }

    private suspend fun copyFromSurfaceView(
        surfaceView: SurfaceView,
        targetWidth: Int,
        targetHeight: Int,
    ): Bitmap = suspendCancellableCoroutine { cont ->
        val width = targetWidth.coerceAtLeast(1)
        val height = targetHeight.coerceAtLeast(1)
        val bitmap = createBitmap(width, height, Bitmap.Config.ARGB_8888)

        try {
            PixelCopy.request(
                surfaceView,
                bitmap,
                { copyResult ->
                    if (copyResult == PixelCopy.SUCCESS) {
                        if (cont.isActive) {
                            cont.resume(bitmap)
                        } else if (!bitmap.isRecycled) {
                            bitmap.recycle()
                        }
                    } else {
                        if (!bitmap.isRecycled) bitmap.recycle()
                        if (cont.isActive) {
                            cont.resumeWithException(
                                IllegalStateException("PixelCopy failed with code $copyResult"),
                            )
                        }
                    }
                },
                Handler(Looper.getMainLooper()),
            )
        } catch (t: Throwable) {
            if (!bitmap.isRecycled) bitmap.recycle()
            if (cont.isActive) cont.resumeWithException(t)
        }
    }

    private fun extractWithRetrieverFallback(
        context: Context,
        mediaUri: Uri,
        positionMs: Long,
    ): Bitmap {
        val retriever = MediaMetadataRetriever()
        return try {
            setDataSourceCompat(context, retriever, mediaUri)
            val timeUs = positionMs.coerceAtLeast(0L) * 1_000L
            retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: error("Unable to decode video frame at ${positionMs}ms")
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun setDataSourceCompat(
        context: Context,
        retriever: MediaMetadataRetriever,
        uri: Uri,
    ) {
        when (uri.scheme?.lowercase(Locale.US)) {
            null, "file" -> {
                val path = uri.path ?: uri.toString()
                val file = File(path)
                if (file.isFile && file.canRead()) {
                    retriever.setDataSource(file.absolutePath)
                    return
                }
            }
        }

        val pfd = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")
        }.getOrNull()
        if (pfd != null) {
            pfd.use { retriever.setDataSource(it.fileDescriptor) }
            return
        }

        retriever.setDataSource(context, uri)
    }

    private fun saveBitmapAsPng(
        context: Context,
        bitmap: Bitmap,
        fileName: String,
    ): Uri {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/Next Player",
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }

            val resolver = context.contentResolver
            val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val itemUri = resolver.insert(collection, values)
                ?: error("Failed to create MediaStore entry")

            try {
                resolver.openOutputStream(itemUri)?.use { out ->
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        "PNG compression failed"
                    }
                } ?: error("Failed to open output stream")

                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
                return itemUri
            } catch (t: Throwable) {
                resolver.delete(itemUri, null, null)
                throw t
            }
        } else {
            @Suppress("DEPRECATION")
            val picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            val outDir = File(picturesDir, "Next Player").apply { mkdirs() }
            val outFile = File(outDir, fileName)
            FileOutputStream(outFile).use { out ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    "PNG compression failed"
                }
            }
            return Uri.fromFile(outFile)
        }
    }
}
