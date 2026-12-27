package fi.jakab.yearinseconds.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import fi.jakab.yearinseconds.data.CropHandle
import fi.jakab.yearinseconds.data.CropRect
import fi.jakab.yearinseconds.data.dragCrop
import kotlin.math.abs

/**
 * Draws [crop] over a video shown with "fit" scaling (picture [videoAspect] = width / height,
 * centred in this box) and dims everything outside it. When [editable], dragging inside moves the
 * frame and dragging a corner resizes it; [ratio] (normalised width / height) keeps its shape.
 */
@Composable
fun CropOverlay(
    videoAspect: Float,
    crop: CropRect,
    editable: Boolean,
    ratio: Float?,
    onChange: (CropRect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentCrop by rememberUpdatedState(crop)
    val currentOnChange by rememberUpdatedState(onChange)
    val touchSlack = with(LocalDensity.current) { 32.dp.toPx() }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val boxW = constraints.maxWidth.toFloat()
        val boxH = constraints.maxHeight.toFloat()
        // Where the picture actually is inside the box.
        val videoW = if (boxW / boxH > videoAspect) boxH * videoAspect else boxW
        val videoH = if (boxW / boxH > videoAspect) boxH else boxW / videoAspect
        val originX = (boxW - videoW) / 2f
        val originY = (boxH - videoH) / 2f

        val gestures = if (!editable) Modifier else Modifier.pointerInput(videoW, videoH, ratio) {
            var handle: CropHandle? = null
            detectDragGestures(
                onDragStart = { p ->
                    val c = currentCrop
                    val l = originX + c.left * videoW
                    val r = originX + c.right * videoW
                    val t = originY + c.top * videoH
                    val b = originY + c.bottom * videoH
                    fun near(x: Float, y: Float) = abs(p.x - x) < touchSlack && abs(p.y - y) < touchSlack
                    handle = when {
                        near(l, t) -> CropHandle.TOP_LEFT
                        near(r, t) -> CropHandle.TOP_RIGHT
                        near(l, b) -> CropHandle.BOTTOM_LEFT
                        near(r, b) -> CropHandle.BOTTOM_RIGHT
                        p.x in l..r && p.y in t..b -> CropHandle.MOVE
                        else -> null
                    }
                },
                onDragEnd = { handle = null },
                onDragCancel = { handle = null },
                onDrag = { change, amount ->
                    val h = handle
                    if (h != null) {
                        change.consume()
                        currentOnChange(dragCrop(currentCrop, h, amount.x / videoW, amount.y / videoH, ratio))
                    }
                },
            )
        }

        Canvas(Modifier.fillMaxSize().then(gestures)) {
            val l = originX + crop.left * videoW
            val r = originX + crop.right * videoW
            val t = originY + crop.top * videoH
            val b = originY + crop.bottom * videoH
            val dim = Color(0xA0000000)
            drawRect(dim, Offset(originX, originY), Size(videoW, t - originY))
            drawRect(dim, Offset(originX, b), Size(videoW, originY + videoH - b))
            drawRect(dim, Offset(originX, t), Size(l - originX, b - t))
            drawRect(dim, Offset(r, t), Size(originX + videoW - r, b - t))
            drawRect(Color.White, Offset(l, t), Size(r - l, b - t), style = Stroke(2.dp.toPx()))
            if (editable) {
                // Rule-of-thirds guides and corner handles.
                val guide = Color(0x66FFFFFF)
                for (i in 1..2) {
                    val x = l + (r - l) * i / 3f
                    val y = t + (b - t) * i / 3f
                    drawLine(guide, Offset(x, t), Offset(x, b), 1.dp.toPx())
                    drawLine(guide, Offset(l, y), Offset(r, y), 1.dp.toPx())
                }
                listOf(Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b)).forEach {
                    drawCircle(Color.White, radius = 7.dp.toPx(), center = it)
                }
            }
        }
    }
}
