package app.fitwidth

import kotlin.math.roundToInt

/**
 * Sizing math for the downscale path. Bitmap decode and EXIF live in [ImageEditor].
 *
 * Orientation numbers are the TIFF values used by `ExifInterface`:
 * 5 TRANSPOSE, 6 ROTATE_90, 7 TRANSVERSE, and 8 ROTATE_270 swap the axes.
 */
internal object ImageScale {
    const val TARGET_WIDTH_PX = 1024

    private val axesSwapped = setOf(5, 6, 7, 8)

    fun swapsAxes(exifOrientation: Int): Boolean = exifOrientation in axesSwapped

    fun orientedDimensions(rawWidth: Int, rawHeight: Int, exifOrientation: Int): Pair<Int, Int> {
        if (rawWidth <= 0 || rawHeight <= 0) return 0 to 0
        return if (swapsAxes(exifOrientation)) rawHeight to rawWidth else rawWidth to rawHeight
    }

    /**
     * Largest power-of-two sample size whose decoded width and height are still
     * at least the requested size. Returns 1 when the next step would drop
     * either edge below the request; the caller then does a filtered scale.
     */
    fun inSampleSize(srcWidth: Int, srcHeight: Int, reqWidth: Int, reqHeight: Int): Int {
        if (srcWidth <= 0 || srcHeight <= 0) return 1
        val reqW = reqWidth.coerceAtLeast(1)
        val reqH = reqHeight.coerceAtLeast(1)
        var sample = 1
        if (srcHeight > reqH || srcWidth > reqW) {
            val halfHeight = srcHeight / 2
            val halfWidth = srcWidth / 2
            while (halfHeight / sample >= reqH && halfWidth / sample >= reqW) {
                sample *= 2
            }
        }
        return sample
    }

    data class Downscale(
        val inSampleSize: Int,
        val targetWidth: Int,
        val targetHeight: Int,
        val sourceWidth: Int,
        val sourceHeight: Int,
    )

    /**
     * Plan a downscale of the oriented image to [targetWidth].
     * Returns null when the oriented width is already at or under [targetWidth],
     * so the caller does not upscale.
     */
    fun planDownscale(
        rawWidth: Int,
        rawHeight: Int,
        exifOrientation: Int,
        targetWidth: Int = TARGET_WIDTH_PX,
    ): Downscale? {
        if (rawWidth <= 0 || rawHeight <= 0 || targetWidth <= 0) return null
        val (sourceWidth, sourceHeight) = orientedDimensions(rawWidth, rawHeight, exifOrientation)
        if (sourceWidth <= 0 || sourceHeight <= 0 || sourceWidth <= targetWidth) return null

        val targetHeight = (sourceHeight.toDouble() * targetWidth / sourceWidth)
            .roundToInt()
            .coerceAtLeast(1)
        val swapped = swapsAxes(exifOrientation)
        val reqRawWidth = (if (swapped) targetHeight else targetWidth).coerceIn(1, rawWidth)
        val reqRawHeight = (if (swapped) targetWidth else targetHeight).coerceIn(1, rawHeight)
        return Downscale(
            inSampleSize = inSampleSize(rawWidth, rawHeight, reqRawWidth, reqRawHeight),
            targetWidth = targetWidth,
            targetHeight = targetHeight,
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
        )
    }

    /**
     * Binary (1024) size bucket. The UI turns this into a localized string.
     */
    fun scaleBytes(bytes: Long): ScaledBytes {
        if (bytes < 0L) return ScaledBytes.Unavailable
        if (bytes < 1024L) return ScaledBytes.Bytes(bytes.toInt())
        val kilobytes = bytes / 1024.0
        if (bytes < 1024L * 1024L) return ScaledBytes.Kilobytes(kilobytes)
        val megabytes = kilobytes / 1024.0
        if (bytes < 1024L * 1024L * 1024L) return ScaledBytes.Megabytes(megabytes)
        return ScaledBytes.Gigabytes(megabytes / 1024.0)
    }
}

internal sealed class ScaledBytes {
    data object Unavailable : ScaledBytes()
    data class Bytes(val value: Int) : ScaledBytes()
    data class Kilobytes(val value: Double) : ScaledBytes()
    data class Megabytes(val value: Double) : ScaledBytes()
    data class Gigabytes(val value: Double) : ScaledBytes()
}
