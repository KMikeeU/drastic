package com.drastic.app.ui.editor

import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drastic.app.data.MeasureLine
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** View transform applied on top of the fit-to-screen base scale. */
class CanvasTransform {
    var scale by mutableStateOf(1f)
    var rotation by mutableStateOf(0f) // degrees
    var offsetX by mutableStateOf(0f)
    var offsetY by mutableStateOf(0f)

    fun reset() {
        scale = 1f
        rotation = 0f
        offsetX = 0f
        offsetY = 0f
    }
}

private const val SNAP_ROTATION_STEP = 15f
private const val SNAP_ROTATION_TOLERANCE = 4f
private const val SNAP_SCALE_TOLERANCE = 0.06f
private const val LOUPE_MAGNIFICATION = 3f

@Composable
fun MeasureCanvas(
    modifier: Modifier = Modifier,
    image: android.graphics.Bitmap?,
    lines: () -> List<MeasureLine>,
    transform: CanvasTransform,
    addingLine: Boolean,
    labelFor: (MeasureLine) -> String,
    onAddPoint: (Offset) -> Unit,
    onEndpointMoved: (lineId: Long, isStart: Boolean, imagePoint: Offset) -> Unit,
    onLabelTapped: (lineId: Long) -> Unit
) {
    val density = LocalDensity.current
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var dragFingerScreen by remember { mutableStateOf<Offset?>(null) }
    val imgW = image?.width?.toFloat() ?: 0f
    val imgH = image?.height?.toFloat() ?: 0f

    fun baseScale(): Float =
        if (imgW > 0f && canvasSize.width > 0) {
            min(canvasSize.width / imgW, canvasSize.height / imgH)
        } else 1f

    fun imageToScreen(p: Offset): Offset {
        if (imgW == 0f) return p
        val total = baseScale() * transform.scale
        val rad = Math.toRadians(transform.rotation.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val dx = (p.x - imgW / 2f) * total
        val dy = (p.y - imgH / 2f) * total
        return Offset(
            x = canvasSize.width / 2f + transform.offsetX + dx * c - dy * s,
            y = canvasSize.height / 2f + transform.offsetY + dx * s + dy * c
        )
    }

    fun screenToImage(p: Offset): Offset {
        if (imgW == 0f) return p
        val total = baseScale() * transform.scale
        val rad = Math.toRadians(transform.rotation.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val dx = p.x - canvasSize.width / 2f - transform.offsetX
        val dy = p.y - canvasSize.height / 2f - transform.offsetY
        val rx = dx * c + dy * s
        val ry = -dx * s + dy * c
        return Offset(rx / total + imgW / 2f, ry / total + imgH / 2f)
    }

    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val background = MaterialTheme.colorScheme.background
    val endpointTouchRadius = with(density) { 30.dp.toPx() }
    val labelTouchRadius = with(density) { 48.dp.toPx() }
    val tapSlop = with(density) { 12.dp.toPx() }

    fun hitEndpoint(pos: Offset): Pair<Long, Boolean>? {
        var best: Pair<Long, Boolean>? = null
        var bestDist = endpointTouchRadius
        for (l in lines()) {
            val candidates = listOf(true to Offset(l.x1, l.y1), false to Offset(l.x2, l.y2))
            for ((isStart, p) in candidates) {
                val d = (imageToScreen(p) - pos).getDistance()
                if (d < bestDist) {
                    bestDist = d
                    best = l.id to isStart
                }
            }
        }
        return best
    }

    fun hitLabel(pos: Offset): Long? {
        var best: Long? = null
        var bestDist = labelTouchRadius
        for (l in lines()) {
            val mid = imageToScreen(Offset((l.x1 + l.x2) / 2f, (l.y1 + l.y2) / 2f))
            val d = (mid - pos).getDistance()
            if (d < bestDist) {
                bestDist = d
                best = l.id
            }
        }
        return best
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(background)
            .onSizeChanged { canvasSize = it }
            .pointerInput(addingLine) {
                awaitPointerEventScope {
                    val pointers = mutableMapOf<PointerId, Offset>()
                    var dragEndpoint: Pair<Long, Boolean>? = null
                    var lastCentroid = Offset.Zero
                    var lastDist = 0f
                    var lastAngle = 0f
                    var downTimeMillis = 0L
                    var downPos = Offset.Zero
                    var dragStartMillis = 0L
                    var dragOriginal: Offset? = null

                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.all { it.isConsumed }) continue

                        event.changes.forEach { ch ->
                            if (ch.pressed) pointers[ch.id] = ch.position
                            else pointers.remove(ch.id)
                        }

                        when {
                            pointers.size == 1 -> {
                                val ch = event.changes.first { it.pressed }
                                if (ch.pressed && !ch.previousPressed) {
                                    downTimeMillis = ch.uptimeMillis
                                    downPos = ch.position
                                    if (!addingLine) {
                                        val hit = hitEndpoint(ch.position)
                                        if (hit != null) {
                                            dragEndpoint = hit
                                            dragStartMillis = ch.uptimeMillis
                                            val line = lines().first { it.id == hit.first }
                                            dragOriginal = if (hit.second) {
                                                Offset(line.x1, line.y1)
                                            } else {
                                                Offset(line.x2, line.y2)
                                            }
                                        }
                                    }
                                }
                                if (dragEndpoint != null) {
                                    onEndpointMoved(
                                        dragEndpoint!!.first,
                                        dragEndpoint!!.second,
                                        screenToImage(ch.position)
                                    )
                                    dragFingerScreen = ch.position
                                    ch.consume()
                                } else if (!addingLine) {
                                    val d = ch.position - ch.previousPosition
                                    transform.offsetX += d.x
                                    transform.offsetY += d.y
                                    ch.consume()
                                }
                            }

                            pointers.size >= 2 -> {
                                // A second finger within 200 ms of the drag start means
                                // this was a pinch, not a point drag: revert the move.
                                val hit = dragEndpoint
                                if (hit != null && dragOriginal != null) {
                                    val now = event.changes.first().uptimeMillis
                                    if (now - dragStartMillis <= 200) {
                                        onEndpointMoved(hit.first, hit.second, dragOriginal!!)
                                    }
                                }
                                dragEndpoint = null
                                dragOriginal = null
                                dragFingerScreen = null
                                val pts = pointers.values.toList()
                                val centroid = pts.reduce { a, b -> a + b } / pts.size.toFloat()
                                val dist = hypot(
                                    (pts[0].x - pts[1].x).toDouble(),
                                    (pts[0].y - pts[1].y).toDouble()
                                ).toFloat()
                                val angle = Math.toDegrees(
                                    atan2(
                                        (pts[1].y - pts[0].y).toDouble(),
                                        (pts[1].x - pts[0].x).toDouble()
                                    )
                                ).toFloat()
                                if (lastDist > 0f) {
                                    val dc = centroid - lastCentroid
                                    transform.offsetX += dc.x
                                    transform.offsetY += dc.y

                                    var newScale = transform.scale * (dist / lastDist)
                                    if (abs(newScale - 1f) < SNAP_SCALE_TOLERANCE) newScale = 1f
                                    transform.scale = newScale.coerceIn(0.2f, 8f)

                                    var newRot = transform.rotation + (angle - lastAngle)
                                    val snapped = (newRot / SNAP_ROTATION_STEP).toInt() * SNAP_ROTATION_STEP
                                    if (abs(newRot - snapped) < SNAP_ROTATION_TOLERANCE) newRot = snapped
                                    transform.rotation = newRot
                                }
                                lastCentroid = centroid
                                lastDist = dist
                                lastAngle = angle
                                event.changes.forEach { it.consume() }
                            }

                            else -> {
                                val up = event.changes.firstOrNull { !it.pressed } ?: continue
                                val moved = (up.position - downPos).getDistance()
                                val quick = up.uptimeMillis - downTimeMillis < 350
                                if (quick && moved < tapSlop) {
                                    if (addingLine) {
                                        onAddPoint(screenToImage(up.position))
                                    } else {
                                        hitLabel(up.position)?.let { onLabelTapped(it) }
                                    }
                                }
                                dragEndpoint = null
                                dragOriginal = null
                                dragFingerScreen = null
                                lastDist = 0f
                            }
                        }
                    }
                }
            }
    ) {
        val accentArgb = accent.toArgb()
        val onAccentArgb = onAccent.toArgb()
        val backgroundArgb = background.toArgb()

        val lineWidth = with(density) { 3.dp.toPx() }
        val pointRadius = with(density) { 8.dp.toPx() }
        val textSize = with(density) { 14.sp.toPx() }
        val labelGap = with(density) { 12.dp.toPx() }

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentArgb
            strokeWidth = lineWidth
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        val pointFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
        val pointRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentArgb
            strokeWidth = lineWidth
            style = Paint.Style.STROKE
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = onAccentArgb
            this.textSize = textSize
            isFakeBoldText = true
        }
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentArgb
            style = Paint.Style.FILL
        }

        fun drawScene(native: android.graphics.Canvas, includePoints: Boolean = true) {
            image?.let { bmp ->
                native.save()
                native.translate(
                    size.width / 2f + transform.offsetX,
                    size.height / 2f + transform.offsetY
                )
                native.rotate(transform.rotation)
                native.scale(baseScale() * transform.scale, baseScale() * transform.scale)
                native.drawBitmap(bmp, -imgW / 2f, -imgH / 2f, null)
                native.restore()
            }

            for (l in lines()) {
                val a = imageToScreen(Offset(l.x1, l.y1))
                val b = imageToScreen(Offset(l.x2, l.y2))
                native.drawLine(a.x, a.y, b.x, b.y, linePaint)
                if (includePoints) {
                    for (p in listOf(a, b)) {
                        native.drawCircle(p.x, p.y, pointRadius, pointFill)
                        native.drawCircle(p.x, p.y, pointRadius, pointRing)
                    }
                }

                // Midpoint label pill above the line.
                val mid = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
                val label = labelFor(l).ifEmpty { "set length" }
                val tw = textPaint.measureText(label)
                val padX = with(density) { 12.dp.toPx() }
                val padY = with(density) { 7.dp.toPx() }
                val pillH = textSize + 2 * padY
                val rect = RectF(
                    mid.x - tw / 2 - padX,
                    mid.y - labelGap - pillH,
                    mid.x + tw / 2 + padX,
                    mid.y - labelGap
                )
                val pillTop = mid.y - labelGap - pillH
                val baseline = pillTop + pillH / 2f - (textPaint.ascent() + textPaint.descent()) / 2f
                val r = with(density) { 16.dp.toPx() }
                native.drawRoundRect(rect, r, r, pillPaint)
                native.drawText(label, mid.x - tw / 2, baseline, textPaint)
            }
        }

        drawIntoCanvas { canvas -> drawScene(canvas.nativeCanvas) }

        // Magnifier loupe while dragging an endpoint: pinned to the corner
        // opposite the finger, crosshair centered on the dragged point.
        dragFingerScreen?.let { finger ->
            val loupeRadius = with(density) { 72.dp.toPx() }
            val margin = with(density) { 20.dp.toPx() }
            val cx = if (finger.x < size.width / 2f) {
                size.width - margin - loupeRadius
            } else {
                margin + loupeRadius
            }
            val cy = if (finger.y < size.height / 2f) {
                size.height - margin - loupeRadius
            } else {
                margin + loupeRadius
            }

            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentArgb
                strokeWidth = with(density) { 3.dp.toPx() }
                style = Paint.Style.STROKE
            }
            val crossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = onAccentArgb
                strokeWidth = with(density) { 1.5.dp.toPx() }
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
            }

            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                native.save()
                val clip = Path().apply {
                    addCircle(cx, cy, loupeRadius, Path.Direction.CW)
                }
                native.clipPath(clip)
                native.drawColor(backgroundArgb)
                // Zoomed scene: map the finger position to the loupe center.
                native.translate(cx, cy)
                native.scale(LOUPE_MAGNIFICATION, LOUPE_MAGNIFICATION)
                native.translate(-finger.x, -finger.y)
                drawScene(native, includePoints = false)
                native.restore()

                // Ring and a small two-line crosshair at the center.
                native.drawCircle(cx, cy, loupeRadius, borderPaint)
                val arm = with(density) { 10.dp.toPx() }
                native.drawLine(cx - arm, cy, cx + arm, cy, crossPaint)
                native.drawLine(cx, cy - arm, cx, cy + arm, crossPaint)
            }
        }
    }
}
