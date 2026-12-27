package fi.jakab.yearinseconds.data

import kotlin.math.min

/** What a drag on the crop frame changes. */
enum class CropHandle { MOVE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

/** Smallest crop side, as a fraction of the frame. */
const val MIN_CROP = 0.1f

/**
 * Converts a wanted crop shape in pixels (width / height) to the same shape in the 0..1
 * coordinates of a video whose picture is [videoAspect] (width / height).
 */
fun normalizedRatio(pixelRatio: Float, videoAspect: Float): Float = pixelRatio / videoAspect

/**
 * Applies a drag of ([dx], [dy]) (fractions of the frame) to [crop]. Corners resize around the
 * opposite corner, [CropHandle.MOVE] shifts the whole frame. With [ratio] (normalised width /
 * height, see [normalizedRatio]) the shape is kept. The result always stays inside the frame.
 */
fun dragCrop(crop: CropRect, handle: CropHandle, dx: Float, dy: Float, ratio: Float?): CropRect {
    if (handle == CropHandle.MOVE) {
        val left = (crop.left + dx).coerceIn(0f, 1f - crop.width)
        val top = (crop.top + dy).coerceIn(0f, 1f - crop.height)
        return CropRect(left, top, left + crop.width, top + crop.height)
    }
    val movesLeft = handle == CropHandle.TOP_LEFT || handle == CropHandle.BOTTOM_LEFT
    val movesTop = handle == CropHandle.TOP_LEFT || handle == CropHandle.TOP_RIGHT
    // The opposite corner stays put.
    val anchorX = if (movesLeft) crop.right else crop.left
    val anchorY = if (movesTop) crop.bottom else crop.top
    val cornerX = (if (movesLeft) crop.left else crop.right) + dx
    val cornerY = (if (movesTop) crop.top else crop.bottom) + dy
    val maxW = if (movesLeft) anchorX else 1f - anchorX
    val maxH = if (movesTop) anchorY else 1f - anchorY

    // min() guards against crops smaller than MIN_CROP (e.g. from an edited save file).
    var w = (if (movesLeft) anchorX - cornerX else cornerX - anchorX).coerceIn(min(MIN_CROP, maxW), maxW)
    var h = (if (movesTop) anchorY - cornerY else cornerY - anchorY).coerceIn(min(MIN_CROP, maxH), maxH)
    if (ratio != null) {
        h = w / ratio
        if (h > maxH) {
            h = maxH
            w = h * ratio
        }
        if (h < MIN_CROP) {
            h = MIN_CROP
            w = min(h * ratio, maxW)
        }
    }
    val left = if (movesLeft) anchorX - w else anchorX
    val top = if (movesTop) anchorY - h else anchorY
    return CropRect(left, top, left + w, top + h)
}

/** The largest centred crop with [ratio] (normalised width / height); the whole frame for null. */
fun fitCrop(ratio: Float?): CropRect {
    if (ratio == null) return CropRect.FULL
    var w = 1f
    var h = w / ratio
    if (h > 1f) {
        h = 1f
        w = ratio
    }
    val left = (1f - w) / 2f
    val top = (1f - h) / 2f
    return CropRect(left, top, left + w, top + h)
}
