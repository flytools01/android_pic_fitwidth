package app.fitwidth

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.net.toUri
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt

/** Oriented pixel size of a gallery image. [width] is what the user sees, after EXIF. */
data class ImageDetails(
    val uri: Uri,
    val displayName: String,
    val byteSize: Long,
    val width: Int,
    val height: Int,
    val mimeType: String,
)

/** A new gallery item. [uri] is never the source image. */
data class SavedCopy(
    val uri: Uri,
    val displayName: String,
    val byteSize: Long,
    val width: Int,
    val height: Int,
    val relativePath: String,
)

sealed interface ResizeOutcome {
    data class Saved(val copy: SavedCopy, val bitmap: Bitmap) : ResizeOutcome
    data class AlreadyWithinWidth(val width: Int, val height: Int) : ResizeOutcome
}

class ImageProcessingException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Reads, downscales, and saves a gallery image.
 *
 * Downscale: read bounds and EXIF, then [BitmapFactory.Options.inSampleSize] at the
 * largest power of two that stays at or above 1024 px on the oriented width, then
 * [Bitmap.createScaledBitmap] with filtering to land on 1024 px. Images that are
 * already 1024 px wide or narrower are not enlarged. The source URI is only opened
 * for reading; the copy is a new MediaStore row under Pictures/FitWidth.
 *
 * Every public method blocks and must be called off the main thread.
 */
class ImageEditor(private val context: android.content.Context) {

    fun readDetails(uri: Uri): ImageDetails = guard(context.getString(R.string.open_failed)) {
        val (rawWidth, rawHeight) = decodeBounds(uri)
        val orientation = readOrientation(uri)
        val (width, height) = ImageScale.orientedDimensions(rawWidth, rawHeight, orientation)
        if (width <= 0 || height <= 0) {
            throw ImageProcessingException(context.getString(R.string.decode_failed))
        }
        val (name, byteSize) = queryNameAndSize(uri)
        val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
        ImageDetails(
            uri = uri,
            displayName = name,
            byteSize = byteSize,
            width = width,
            height = height,
            mimeType = mime,
        )
    }

    fun decodeForDisplay(uri: Uri, maxEdge: Int = PREVIEW_MAX_EDGE): Bitmap =
        guard(context.getString(R.string.decode_failed)) {
            val (rawWidth, rawHeight) = decodeBounds(uri)
            val orientation = readOrientation(uri)
            val (orientedWidth, orientedHeight) = ImageScale.orientedDimensions(
                rawWidth,
                rawHeight,
                orientation,
            )
            val longEdge = max(orientedWidth, orientedHeight)
            val sample = if (longEdge <= maxEdge || orientedWidth <= 0) {
                1
            } else {
                val targetWidth = (orientedWidth.toDouble() * maxEdge / longEdge)
                    .roundToInt()
                    .coerceAtLeast(1)
                ImageScale.planDownscale(rawWidth, rawHeight, orientation, targetWidth)
                    ?.inSampleSize
                    ?: 1
            }
            var working: Bitmap? = null
            try {
                val decoded = decodeSampled(uri, sample)
                working = decoded
                val oriented = applyOrientation(decoded, orientation)
                working = oriented
                val edge = max(oriented.width, oriented.height)
                if (edge <= maxEdge) {
                    working = null
                    oriented
                } else {
                    val scale = maxEdge.toDouble() / edge
                    val width = (oriented.width * scale).roundToInt().coerceAtLeast(1)
                    val height = (oriented.height * scale).roundToInt().coerceAtLeast(1)
                    val scaled = Bitmap.createScaledBitmap(oriented, width, height, true)
                    if (scaled != oriented) oriented.recycle()
                    working = null
                    scaled
                }
            } finally {
                working?.recycle()
            }
        }

    fun resizeAndSave(uri: Uri): ResizeOutcome = guard(context.getString(R.string.save_failed)) {
        if (!MediaPermissions.hasWritePermission(context)) {
            throw SecurityException("WRITE_EXTERNAL_STORAGE is required to save on this Android version")
        }
        val (rawWidth, rawHeight) = decodeBounds(uri)
        val orientation = readOrientation(uri)
        val plan = ImageScale.planDownscale(rawWidth, rawHeight, orientation)
        if (plan == null) {
            val (width, height) = ImageScale.orientedDimensions(rawWidth, rawHeight, orientation)
            return@guard ResizeOutcome.AlreadyWithinWidth(width, height)
        }

        var working: Bitmap? = null
        try {
            val decoded = decodeSampled(uri, plan.inSampleSize)
            working = decoded
            val oriented = applyOrientation(decoded, orientation)
            working = oriented
            val output = scaleToWidth(oriented, ImageScale.TARGET_WIDTH_PX)
            working = output
            Log.i(
                TAG,
                "Downscale ${plan.sourceWidth}x${plan.sourceHeight} " +
                    "inSampleSize=${plan.inSampleSize} -> ${output.width}x${output.height}",
            )
            val saved = writeCopy(output, uri)
            working = null
            ResizeOutcome.Saved(saved, output)
        } finally {
            working?.recycle()
        }
    }

    private fun decodeBounds(uri: Uri): Pair<Int, Int> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        decode(uri, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) {
            throw ImageProcessingException(context.getString(R.string.decode_failed))
        }
        return options.outWidth to options.outHeight
    }

    private fun decodeSampled(uri: Uri, sampleSize: Int): Bitmap {
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize.coerceAtLeast(1)
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        return decode(uri, options)
            ?: throw ImageProcessingException(context.getString(R.string.decode_failed))
    }

    private fun decode(uri: Uri, options: BitmapFactory.Options): Bitmap? {
        val resolver = context.contentResolver
        try {
            resolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                return BitmapFactory.decodeFileDescriptor(descriptor.fileDescriptor, null, options)
            }
        } catch (security: SecurityException) {
            throw security
        } catch (_: Exception) {
            // Some providers only expose a stream.
        }
        val stream = resolver.openInputStream(uri)
            ?: throw ImageProcessingException(context.getString(R.string.open_failed))
        stream.use { raw ->
            return BitmapFactory.decodeStream(BufferedInputStream(raw, 64 * 1024), null, options)
        }
    }

    private fun readOrientation(uri: Uri): Int {
        val fromDescriptor = try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                ExifInterface(descriptor.fileDescriptor).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_UNDEFINED,
                )
            }
        } catch (security: SecurityException) {
            throw security
        } catch (_: Exception) {
            null
        }
        if (fromDescriptor != null && fromDescriptor != ExifInterface.ORIENTATION_UNDEFINED) {
            return fromDescriptor
        }
        return try {
            context.contentResolver.openInputStream(uri)?.use { raw ->
                ExifInterface(BufferedInputStream(raw, 64 * 1024)).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (security: SecurityException) {
            throw security
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun applyOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = orientationMatrix(orientation)
        if (matrix.isIdentity) return bitmap
        val transformed = Bitmap.createBitmap(
            bitmap,
            0,
            0,
            bitmap.width,
            bitmap.height,
            matrix,
            true,
        )
        if (transformed != bitmap) bitmap.recycle()
        return transformed
    }

    private fun scaleToWidth(bitmap: Bitmap, targetWidth: Int): Bitmap {
        if (bitmap.width <= 0) {
            throw ImageProcessingException(context.getString(R.string.decode_failed))
        }
        if (bitmap.width == targetWidth) return bitmap
        val targetHeight = (bitmap.height.toDouble() * targetWidth / bitmap.width)
            .roundToInt()
            .coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
        if (scaled != bitmap) bitmap.recycle()
        return scaled
    }

    private fun writeCopy(bitmap: Bitmap, sourceUri: Uri): SavedCopy {
        val encoding = encodingFor(context.contentResolver.getType(sourceUri))
        val displayName = outputName(queryNameAndSize(sourceUri).first, encoding.extension)
        val relativePath = "${Environment.DIRECTORY_PICTURES}/$ALBUM_NAME"
        val (uri, byteSize) = if (Build.VERSION.SDK_INT >= 29) {
            val uri = insertScoped(bitmap, encoding, displayName, relativePath)
            uri to statSize(uri)
        } else {
            insertLegacy(bitmap, encoding, displayName)
        }
        return SavedCopy(
            uri = uri,
            displayName = displayName,
            byteSize = byteSize,
            width = bitmap.width,
            height = bitmap.height,
            relativePath = relativePath,
        )
    }

    private fun insertScoped(
        bitmap: Bitmap,
        encoding: Encoding,
        displayName: String,
        relativePath: String,
    ): Uri {
        val resolver = context.contentResolver
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, encoding.mime)
            put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
            put(MediaStore.Images.Media.IS_PENDING, 1)
            put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis())
            put(MediaStore.Images.Media.WIDTH, bitmap.width)
            put(MediaStore.Images.Media.HEIGHT, bitmap.height)
            put(MediaStore.Images.Media.ORIENTATION, 0)
        }
        val uri = resolver.insert(collection, values) ?: resolver.insert(
            collection,
            ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, encoding.mime)
                put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            },
        ) ?: throw ImageProcessingException(context.getString(R.string.save_failed))

        var published = false
        try {
            resolver.openOutputStream(uri)?.use { output ->
                if (!bitmap.compress(encoding.format, encoding.quality, output)) {
                    throw ImageProcessingException(context.getString(R.string.save_failed))
                }
            } ?: throw ImageProcessingException(context.getString(R.string.save_failed))
            val publishedValues = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            resolver.update(uri, publishedValues, null, null)
            published = true
            return uri
        } finally {
            if (!published) {
                runCatching { resolver.delete(uri, null, null) }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun insertLegacy(
        bitmap: Bitmap,
        encoding: Encoding,
        displayName: String,
    ): Pair<Uri, Long> {
        if (Environment.getExternalStorageState() != Environment.MEDIA_MOUNTED) {
            throw ImageProcessingException(context.getString(R.string.save_failed))
        }
        val directory = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            ALBUM_NAME,
        )
        if (!directory.exists() && !directory.mkdirs()) {
            throw ImageProcessingException(context.getString(R.string.save_failed))
        }
        val file = File(directory, displayName)
        var written = false
        try {
            FileOutputStream(file).use { output ->
                if (!bitmap.compress(encoding.format, encoding.quality, output)) {
                    throw ImageProcessingException(context.getString(R.string.save_failed))
                }
            }
            written = true
        } finally {
            if (!written) runCatching { file.delete() }
        }
        val scanned = scanIntoGallery(file, encoding.mime)
        return (scanned ?: file.toUri()) to file.length()
    }

    private fun scanIntoGallery(file: File, mime: String): Uri? {
        val latch = CountDownLatch(1)
        val holder = arrayOfNulls<Uri>(1)
        android.media.MediaScannerConnection.scanFile(
            context,
            arrayOf(file.absolutePath),
            arrayOf(mime),
        ) { _, uri ->
            holder[0] = uri
            latch.countDown()
        }
        latch.await(8, TimeUnit.SECONDS)
        return holder[0]
    }

    private fun statSize(uri: Uri): Long {
        try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
                if (descriptor.length >= 0L) return descriptor.length
            }
        } catch (security: SecurityException) {
            throw security
        } catch (_: Exception) {
            // Fall through to the column query.
        }
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use -1L
                    val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (index >= 0 && !cursor.isNull(index)) cursor.getLong(index) else -1L
                } ?: -1L
        } catch (_: Exception) {
            -1L
        }
    }

    private fun queryNameAndSize(uri: Uri): Pair<String, Long> {
        val resolver = context.contentResolver
        var name: String? = null
        var size = -1L
        resolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex >= 0 && !cursor.isNull(nameIndex)) name = cursor.getString(nameIndex)
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
            }
        }
        if (size < 0L) {
            try {
                resolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
                    if (descriptor.length >= 0L) size = descriptor.length
                }
            } catch (security: SecurityException) {
                throw security
            } catch (_: Exception) {
                size = -1L
            }
        }
        val fallback = context.getString(R.string.unnamed_photo)
        return (name?.takeIf { it.isNotBlank() } ?: fallback) to size
    }

    private fun outputName(sourceName: String, extension: String): String {
        val base = sourceName
            .substringBeforeLast('.')
            .replace(Regex("""[^\p{L}\p{N}._-]+"""), "_")
            .trim('_', '.', ' ')
            .take(40)
            .ifBlank { "photo" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "${base}_fit1024_$stamp.$extension"
    }

    private fun encodingFor(sourceMime: String?): Encoding {
        val mime = sourceMime?.lowercase(Locale.US).orEmpty()
        return when {
            mime == "image/png" -> Encoding(Bitmap.CompressFormat.PNG, 100, "image/png", "png")
            mime == "image/webp" -> {
                val format = if (Build.VERSION.SDK_INT >= 30) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                Encoding(format, JPEG_QUALITY, "image/webp", "webp")
            }
            else -> Encoding(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, "image/jpeg", "jpg")
        }
    }

    private inline fun <T> guard(fallback: String, block: () -> T): T {
        assertOffMainThread()
        try {
            return block()
        } catch (cancelled: java.util.concurrent.CancellationException) {
            throw cancelled
        } catch (failed: ImageProcessingException) {
            throw failed
        } catch (security: SecurityException) {
            throw security
        } catch (oom: OutOfMemoryError) {
            throw ImageProcessingException(context.getString(R.string.too_large), oom)
        } catch (error: Exception) {
            throw ImageProcessingException(fallback, error)
        }
    }

    private fun assertOffMainThread() {
        check(Looper.myLooper() != Looper.getMainLooper()) {
            "Bitmap work must run off the main thread"
        }
    }

    private data class Encoding(
        val format: Bitmap.CompressFormat,
        val quality: Int,
        val mime: String,
        val extension: String,
    )

    companion object {
        const val ALBUM_NAME = "FitWidth"
        private const val PREVIEW_MAX_EDGE = 1280
        private const val JPEG_QUALITY = 92
        private const val TAG = "FitWidth"
    }
}

/** Maps EXIF orientation onto a matrix. Identity for normal and undefined. */
internal fun orientationMatrix(orientation: Int): Matrix {
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.setRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.setRotate(-90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
    }
    return matrix
}
