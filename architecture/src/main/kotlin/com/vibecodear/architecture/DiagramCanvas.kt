package com.vibecodear.architecture

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Node position and size in diagram units (dp at zoom 1). */
data class DiagramNode(val id: String, val x: Float, val y: Float, val width: Float = NODE_W, val height: Float = NODE_H)

data class DiagramEdge(val from: String, val to: String, val label: String = "", val dashed: Boolean = false, val color: Color? = null)

const val NODE_W = 200f
const val NODE_H = 92f

/**
 * Pan/zoom surface with boxes and arrows. Nodes can be dragged when [onMoved] is given; the position is
 * reported once, when the drag ends, so a drag doesn't write the database on every frame.
 */
@Composable
fun DiagramCanvas(
    nodes: List<DiagramNode>,
    edges: List<DiagramEdge>,
    modifier: Modifier = Modifier,
    description: String = "Diagrama",
    onMoved: ((id: String, x: Float, y: Float) -> Unit)? = null,
    nodeContent: @Composable BoxScope.(id: String) -> Unit,
) {
    var scale by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset(24f, 24f)) }
    val dragging = remember { mutableStateMapOf<String, Offset>() }
    val density = LocalDensity.current.density
    val measurer = rememberTextMeasurer()
    val edgeColor = MaterialTheme.colorScheme.outline
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val labelBg = MaterialTheme.colorScheme.surface
    val latestNodes by rememberUpdatedState(nodes)
    val moved by rememberUpdatedState(onMoved)

    fun pos(n: DiagramNode) = Offset(n.x, n.y) + (dragging[n.id] ?: Offset.Zero)

    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var fitted by remember { mutableStateOf(false) }
    // Shows the whole diagram: scale down until it fits (never above 1), then center it.
    fun fit() {
        if (nodes.isEmpty() || viewport == IntSize.Zero) return
        val margin = 16f * density
        val minX = nodes.minOf { it.x }; val minY = nodes.minOf { it.y }
        val w = (nodes.maxOf { it.x + it.width } - minX) * density
        val h = (nodes.maxOf { it.y + it.height } - minY) * density
        scale = minOf(1f, (viewport.width - 2 * margin) / w, (viewport.height - 2 * margin) / h).coerceIn(0.3f, 1f)
        pan = Offset(
            (viewport.width - w * scale) / 2 - minX * density * scale,
            margin - minY * density * scale,
        )
    }

    Box(
        modifier
            .clipToBounds()
            .onSizeChanged { viewport = it; if (!fitted) { fit(); fitted = nodes.isNotEmpty() } }
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, panChange, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(0.3f, 2.5f)
                    // Zoom around the fingers: keep the diagram point under the centroid fixed.
                    pan = centroid - (centroid - pan) * (newScale / scale) + panChange
                    scale = newScale
                }
            },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale; scaleY = scale
                    translationX = pan.x; translationY = pan.y
                    transformOrigin = TransformOrigin(0f, 0f)
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val byId = nodes.associateBy { it.id }
                edges.forEach { e ->
                    val a = byId[e.from] ?: return@forEach
                    val b = byId[e.to] ?: return@forEach
                    val ra = pos(a).let { Rect(it.x * density, it.y * density, (it.x + a.width) * density, (it.y + a.height) * density) }
                    val rb = pos(b).let { Rect(it.x * density, it.y * density, (it.x + b.width) * density, (it.y + b.height) * density) }
                    val start = border(ra, rb.center)
                    val end = border(rb, ra.center)
                    val color = e.color ?: edgeColor
                    drawLine(
                        color, start, end, strokeWidth = 2f * density,
                        pathEffect = if (e.dashed) PathEffect.dashPathEffect(floatArrayOf(10f * density, 6f * density)) else null,
                    )
                    val angle = atan2(end.y - start.y, end.x - start.x)
                    val head = 10f * density
                    drawPath(Path().apply {
                        moveTo(end.x, end.y)
                        lineTo(end.x - head * cos(angle - 0.45f), end.y - head * sin(angle - 0.45f))
                        lineTo(end.x - head * cos(angle + 0.45f), end.y - head * sin(angle + 0.45f))
                        close()
                    }, color)
                    val layout = if (e.label.isBlank()) null else measurer.measure(e.label.take(30), TextStyle(fontSize = 11.sp, color = labelColor))
                    // Only label edges long enough to hold the text; short ones would hide it under the boxes.
                    if (layout != null && layout.size.width + 8f < (end - start).getDistance()) {
                        val mid = Offset((start.x + end.x) / 2, (start.y + end.y) / 2)
                        val tl = mid - Offset(layout.size.width / 2f, layout.size.height / 2f)
                        drawRect(labelBg, tl - Offset(4f, 2f), Size(layout.size.width + 8f, layout.size.height + 4f))
                        drawText(layout, topLeft = tl)
                    }
                }
            }
            nodes.forEach { n ->
                val p = pos(n)
                Box(
                    Modifier
                        .offset { IntOffset((p.x * density).roundToInt(), (p.y * density).roundToInt()) }
                        .size(n.width.dp, n.height.dp)
                        .then(
                            if (onMoved == null) Modifier else Modifier.pointerInput(n.id) {
                                detectDragGestures(
                                    onDragEnd = {
                                        val d = dragging.remove(n.id) ?: return@detectDragGestures
                                        val node = latestNodes.firstOrNull { it.id == n.id } ?: return@detectDragGestures
                                        if (abs(d.x) + abs(d.y) > 2f) moved?.invoke(n.id, (node.x + d.x).roundToInt().toFloat(), (node.y + d.y).roundToInt().toFloat())
                                    },
                                    onDragCancel = { dragging.remove(n.id) },
                                ) { change, amount ->
                                    change.consume()
                                    // Pointer deltas arrive in the node's own (unscaled) pixels.
                                    dragging[n.id] = (dragging[n.id] ?: Offset.Zero) + amount / density
                                }
                            },
                        ),
                ) { nodeContent(n.id) }
            }
        }
        Column(Modifier.align(Alignment.BottomEnd).padding(12.dp)) {
            FilledTonalIconButton({ scale = (scale * 1.25f).coerceAtMost(2.5f) }) { Icon(Icons.Default.Add, "Acercar") }
            FilledTonalIconButton({ scale = (scale / 1.25f).coerceAtLeast(0.3f) }) { Icon(Icons.Default.Remove, "Alejar") }
            FilledTonalIconButton(::fit) { Icon(Icons.Default.CenterFocusStrong, "Ver todo") }
        }
    }
}

/** Point where the line from the rectangle's center towards [target] leaves the rectangle. */
internal fun border(r: Rect, target: Offset): Offset {
    val c = r.center
    val dx = target.x - c.x
    val dy = target.y - c.y
    if (dx == 0f && dy == 0f) return c
    val sx = if (dx != 0f) (r.width / 2) / abs(dx) else Float.MAX_VALUE
    val sy = if (dy != 0f) (r.height / 2) / abs(dy) else Float.MAX_VALUE
    val s = minOf(sx, sy)
    return Offset(c.x + dx * s, c.y + dy * s)
}
