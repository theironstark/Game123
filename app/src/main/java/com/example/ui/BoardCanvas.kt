package com.example.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import com.example.model.ArrowEntity
import com.example.model.ArrowState
import com.example.model.GraphNode
import com.example.ui.theme.BoardCanvasWhite
import com.example.ui.theme.BoardCardBorder
import com.example.ui.theme.CollisionRed
import com.example.ui.theme.DotGridColor
import com.example.ui.theme.HintGold
import com.example.ui.theme.NavyArrowPrimary
import com.example.ui.theme.SkyBlueArrow
import com.example.viewmodel.EscapeBurstEvent
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Clean hardware-accelerated Compose Canvas renderer for the dot-matrix puzzle board,
 * bent polyline arrows, escape burst particles, and subtle collision flash feedback.
 */
@Composable
fun BoardCanvas(
    rows: Int,
    cols: Int,
    nodes: List<GraphNode>,
    arrows: List<ArrowEntity>,
    highlightedRayNodes: List<Int>,
    isHighlightedRayBlocked: Boolean,
    collisionFlashActive: Boolean,
    escapeBurstEvent: EscapeBurstEvent?,
    lastTapCell: Pair<Int, Int>?,
    onCellTapped: (row: Int, col: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val particleProgress = remember { Animatable(1f) }

    LaunchedEffect(escapeBurstEvent?.id) {
        if (escapeBurstEvent != null) {
            particleProgress.snapTo(0f)
            particleProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 360, easing = LinearOutSlowInEasing)
            )
        }
    }

    BoxWithConstraints(
        modifier = modifier.testTag("puzzle_board_container")
    ) {
        val boardWidthPx = constraints.maxWidth.toFloat()
        val boardHeightPx = constraints.maxHeight.toFloat()
        val boardSizePx = min(boardWidthPx, boardHeightPx)
        val outerPaddingPx = boardSizePx * 0.055f
        val usableSizePx = boardSizePx - (outerPaddingPx * 2f)
        val cellWidthPx = usableSizePx / cols.coerceAtLeast(1)
        val cellHeightPx = usableSizePx / rows.coerceAtLeast(1)

        val cellWidthDp = with(density) { cellWidthPx.toDp() }
        val cellHeightDp = with(density) { cellHeightPx.toDp() }

        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("puzzle_board_canvas")
                    .pointerInput(rows, cols, cellWidthPx, cellHeightPx) {
                        detectTapGestures { tapOffset ->
                            val relX = tapOffset.x - outerPaddingPx
                            val relY = tapOffset.y - outerPaddingPx
                            if (relX >= 0f && relY >= 0f) {
                                val col = (relX / cellWidthPx).toInt()
                                val row = (relY / cellHeightPx).toInt()
                                if (row in 0 until rows && col in 0 until cols) {
                                    onCellTapped(row, col)
                                }
                            }
                        }
                    }
            ) {
                clipRect {
                    // 1. White Board Surface + Brief Red Flash on Blocked Collision
                    drawRoundRect(
                        color = BoardCanvasWhite,
                        topLeft = Offset.Zero,
                        size = Size(boardSizePx, boardSizePx),
                        cornerRadius = CornerRadius(32f, 32f)
                    )
                    if (collisionFlashActive) {
                        drawRoundRect(
                            color = CollisionRed.copy(alpha = 0.09f),
                            topLeft = Offset.Zero,
                            size = Size(boardSizePx, boardSizePx),
                            cornerRadius = CornerRadius(32f, 32f)
                        )
                    }
                    drawRoundRect(
                        color = if (collisionFlashActive) CollisionRed else BoardCardBorder,
                        topLeft = Offset(2f, 2f),
                        size = Size(boardSizePx - 4f, boardSizePx - 4f),
                        cornerRadius = CornerRadius(30f, 30f),
                        style = Stroke(width = if (collisionFlashActive) 5f else 3f)
                    )

                    // 2. Dot-Matrix Grid Points
                    val dotRadius = (min(cellWidthPx, cellHeightPx) * 0.065f).coerceIn(2.5f, 5.5f)
                    for (node in nodes) {
                        if (!node.isActiveSlot) continue
                        val cx = outerPaddingPx + (node.col + 0.5f) * cellWidthPx
                        val cy = outerPaddingPx + (node.row + 0.5f) * cellHeightPx

                        val isRayHighlighted = highlightedRayNodes.contains(node.nodeIndex)
                        val dotColor = when {
                            isRayHighlighted && isHighlightedRayBlocked -> CollisionRed.copy(alpha = 0.6f)
                            isRayHighlighted -> SkyBlueArrow.copy(alpha = 0.65f)
                            else -> DotGridColor
                        }
                        drawCircle(
                            color = dotColor,
                            radius = if (isRayHighlighted) dotRadius * 1.45f else dotRadius,
                            center = Offset(cx, cy)
                        )
                    }

                    // 3. Highlighted Raycast Trajectory Line (Hint or Collision Feedback)
                    if (highlightedRayNodes.isNotEmpty()) {
                        val firstNode = nodes.getOrNull(highlightedRayNodes.first())
                        val lastNode = nodes.getOrNull(highlightedRayNodes.last())
                        if (firstNode != null && lastNode != null) {
                            val startCenter = Offset(
                                outerPaddingPx + (firstNode.col + 0.5f) * cellWidthPx,
                                outerPaddingPx + (firstNode.row + 0.5f) * cellHeightPx
                            )
                            val endCenter = Offset(
                                outerPaddingPx + (lastNode.col + 0.5f) * cellWidthPx,
                                outerPaddingPx + (lastNode.row + 0.5f) * cellHeightPx
                            )
                            val rayColor = if (isHighlightedRayBlocked) CollisionRed else SkyBlueArrow
                            drawLine(
                                color = rayColor.copy(alpha = 0.36f),
                                start = startCenter,
                                end = endCenter,
                                strokeWidth = min(cellWidthPx, cellHeightPx) * 0.14f,
                                cap = StrokeCap.Round,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                            )
                        }
                    }

                    // 4. Multi-Segment Bent Polyline Arrows
                    val visibleArrows = arrows.filter { it.state != ArrowState.ESCAPED }
                    val stationary = visibleArrows.filter {
                        it.state == ArrowState.IDLE || it.state == ArrowState.HINTED
                    }
                    val animating = visibleArrows.filter {
                        it.state == ArrowState.ESCAPING || it.state == ArrowState.BLOCKED_RECOIL
                    }

                    for (arrow in stationary) {
                        drawBentPolylineArrow(
                            arrow = arrow,
                            cols = cols,
                            outerPaddingPx = outerPaddingPx,
                            cellWidthPx = cellWidthPx,
                            cellHeightPx = cellHeightPx
                        )
                    }

                    for (arrow in animating) {
                        drawBentPolylineArrow(
                            arrow = arrow,
                            cols = cols,
                            outerPaddingPx = outerPaddingPx,
                            cellWidthPx = cellWidthPx,
                            cellHeightPx = cellHeightPx
                        )
                    }

                    // 5. Clean Escape Burst Particles (Smooth celebration with ZERO camera shake)
                    val burst = escapeBurstEvent
                    val pProgress = particleProgress.value
                    if (burst != null && pProgress < 0.99f) {
                        val origin = Offset(
                            x = outerPaddingPx + (burst.col + 0.5f) * cellWidthPx,
                            y = outerPaddingPx + (burst.row + 0.5f) * cellHeightPx
                        )
                        val baseAngleRad = Math.toRadians(burst.direction.angleDegrees.toDouble())
                        val maxSpread = min(cellWidthPx, cellHeightPx) * 1.65f
                        val alpha = (1f - pProgress).coerceIn(0f, 1f)
                        val particleCount = 10
                        for (i in 0 until particleCount) {
                            val fanOffset = ((i - particleCount / 2f) / particleCount.toFloat()) * (PI * 0.85)
                            val angle = baseAngleRad + fanOffset
                            val speedFactor = 0.55f + (i % 4) * 0.22f
                            val dist = maxSpread * pProgress * speedFactor
                            val px = origin.x + (cos(angle) * dist).toFloat()
                            val py = origin.y + (sin(angle) * dist).toFloat()
                            val radius = (min(cellWidthPx, cellHeightPx) * 0.085f * (1f - pProgress * 0.65f))
                                .coerceAtLeast(2f)
                            val pColor = when (i % 3) {
                                0 -> SkyBlueArrow
                                1 -> if (burst.isBlueAccent) HintGold else NavyArrowPrimary
                                else -> SkyBlueArrow.copy(alpha = 0.75f)
                            }
                            drawCircle(
                                color = pColor.copy(alpha = alpha),
                                radius = radius,
                                center = Offset(px, py)
                            )
                        }
                    }

                    // 6. Crisp Concentric Touch Ripple Indicator
                    if (lastTapCell != null) {
                        val (tapRow, tapCol) = lastTapCell
                        val tapCenter = Offset(
                            outerPaddingPx + (tapCol + 0.5f) * cellWidthPx,
                            outerPaddingPx + (tapRow + 0.5f) * cellHeightPx
                        )
                        val rOuter = min(cellWidthPx, cellHeightPx) * 0.54f
                        val rInner = min(cellWidthPx, cellHeightPx) * 0.30f
                        val ringColor = if (isHighlightedRayBlocked) CollisionRed else SkyBlueArrow
                        drawCircle(
                            color = ringColor.copy(alpha = 0.12f),
                            radius = rOuter,
                            center = tapCenter
                        )
                        drawCircle(
                            color = ringColor.copy(alpha = 0.52f),
                            radius = rOuter,
                            center = tapCenter,
                            style = Stroke(width = 3f)
                        )
                        drawCircle(
                            color = ringColor.copy(alpha = 0.72f),
                            radius = rInner,
                            center = tapCenter,
                            style = Stroke(width = 2.5f)
                        )
                    }
                }
            }

            // Accessible semantic hit boxes for every active arrow head cell
            for (arrow in arrows) {
                if (arrow.state == ArrowState.ESCAPED) continue
                val xPx = (outerPaddingPx + arrow.col * cellWidthPx).roundToInt()
                val yPx = (outerPaddingPx + arrow.row * cellHeightPx).roundToInt()
                Box(
                    modifier = Modifier
                        .offset { IntOffset(xPx, yPx) }
                        .size(cellWidthDp, cellHeightDp)
                        .testTag("arrow_cell_${arrow.row}_${arrow.col}")
                        .semantics {
                            contentDescription =
                                "Arrow at row ${arrow.row} column ${arrow.col} pointing ${arrow.direction.label}"
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            onCellTapped(arrow.row, arrow.col)
                        }
                )
            }
        }
    }
}

private fun DrawScope.drawBentPolylineArrow(
    arrow: ArrowEntity,
    cols: Int,
    outerPaddingPx: Float,
    cellWidthPx: Float,
    cellHeightPx: Float
) {
    val cellSize = min(cellWidthPx, cellHeightPx)
    val lineStrokeWidth = (cellSize * 0.25f).coerceIn(6f, 20f)

    val arrowColor: Color = when (arrow.state) {
        ArrowState.BLOCKED_RECOIL -> CollisionRed
        ArrowState.HINTED -> SkyBlueArrow
        ArrowState.ESCAPING -> SkyBlueArrow
        ArrowState.IDLE -> if (arrow.isBlueAccent) SkyBlueArrow else NavyArrowPrimary
        ArrowState.ESCAPED -> return
    }

    val waypoints = mutableListOf<Offset>()

    fun cellCenterPx(r: Float, c: Float): Offset = Offset(
        x = outerPaddingPx + (c + 0.5f) * cellWidthPx,
        y = outerPaddingPx + (r + 0.5f) * cellHeightPx
    )

    val bodyCoords: List<Pair<Float, Float>> = arrow.bodyNodes.map { idx ->
        (idx / cols).toFloat() to (idx % cols).toFloat()
    }

    if (bodyCoords.isEmpty()) return

    if (bodyCoords.size == 1) {
        val (hr, hc) = bodyCoords.first()
        val tailR = hr - arrow.direction.dRow * 0.34f
        val tailC = hc - arrow.direction.dCol * 0.34f
        val headR = hr + arrow.direction.dRow * 0.24f
        val headC = hc + arrow.direction.dCol * 0.24f
        waypoints.add(cellCenterPx(tailR, tailC))
        waypoints.add(cellCenterPx(headR, headC))
    } else {
        val (r0, c0) = bodyCoords[0]
        val (r1, c1) = bodyCoords[1]
        val tailDirR = (r0 - r1).coerceIn(-1f, 1f)
        val tailDirC = (c0 - c1).coerceIn(-1f, 1f)
        waypoints.add(cellCenterPx(r0 + tailDirR * 0.28f, c0 + tailDirC * 0.28f))

        for (i in bodyCoords.indices) {
            val (r, c) = bodyCoords[i]
            waypoints.add(cellCenterPx(r, c))
        }

        val (hr, hc) = bodyCoords.last()
        waypoints.add(
            cellCenterPx(
                hr + arrow.direction.dRow * 0.16f,
                hc + arrow.direction.dCol * 0.16f
            )
        )
    }

    val (headRow, headCol) = bodyCoords.last()
    val maxForwardSteps = 18
    for (step in 1..maxForwardSteps) {
        val nr = headRow + arrow.direction.dRow * (step + 0.16f)
        val nc = headCol + arrow.direction.dCol * (step + 0.16f)
        waypoints.add(cellCenterPx(nr, nc))
    }

    val cumulativeLengths = FloatArray(waypoints.size)
    var totalLen = 0f
    for (i in 1 until waypoints.size) {
        val segLen = (waypoints[i] - waypoints[i - 1]).getDistance()
        totalLen += segLen
        cumulativeLengths[i] = totalLen
    }

    val restHeadIndex = (waypoints.size - maxForwardSteps - 1).coerceAtLeast(1)
    val restArrowLengthPx = cumulativeLengths[restHeadIndex]
    val shiftPx = arrow.animOffsetCells * min(cellWidthPx, cellHeightPx)

    val startDistPx = shiftPx.coerceIn(0f, totalLen)
    val endDistPx = (restArrowLengthPx + shiftPx).coerceIn(0f, totalLen)
    if (endDistPx - startDistPx < 2f) return

    val visiblePoints = extractSubPolyline(waypoints, cumulativeLengths, startDistPx, endDistPx)
    if (visiblePoints.size < 2) return

    if (arrow.state == ArrowState.HINTED) {
        val glowPath = Path().apply {
            moveTo(visiblePoints.first().x, visiblePoints.first().y)
            for (i in 1 until visiblePoints.size) {
                lineTo(visiblePoints[i].x, visiblePoints[i].y)
            }
        }
        drawPath(
            path = glowPath,
            color = HintGold.copy(alpha = 0.45f),
            style = Stroke(
                width = lineStrokeWidth * 2.1f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }

    val shaftPath = Path().apply {
        moveTo(visiblePoints.first().x, visiblePoints.first().y)
        for (i in 1 until visiblePoints.size) {
            lineTo(visiblePoints[i].x, visiblePoints[i].y)
        }
    }
    drawPath(
        path = shaftPath,
        color = arrowColor,
        style = Stroke(
            width = lineStrokeWidth,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    )

    val tipPoint = visiblePoints.last()
    val prevPoint = visiblePoints[visiblePoints.size - 2]
    val dx = tipPoint.x - prevPoint.x
    val dy = tipPoint.y - prevPoint.y
    val angleDeg = if (dx * dx + dy * dy > 0.5f) {
        Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
    } else {
        arrow.direction.angleDegrees
    }

    val headLength = lineStrokeWidth * 1.95f
    val headHalfWidth = lineStrokeWidth * 1.25f

    rotate(degrees = angleDeg, pivot = tipPoint) {
        val headTriangle = Path().apply {
            moveTo(tipPoint.x + headLength * 0.48f, tipPoint.y)
            lineTo(tipPoint.x - headLength * 0.52f, tipPoint.y - headHalfWidth)
            lineTo(tipPoint.x - headLength * 0.52f, tipPoint.y + headHalfWidth)
            close()
        }
        drawPath(
            path = headTriangle,
            color = arrowColor
        )
    }
}

private fun extractSubPolyline(
    waypoints: List<Offset>,
    cumulativeLengths: FloatArray,
    startDist: Float,
    endDist: Float
): List<Offset> {
    val result = mutableListOf<Offset>()

    fun interpolateAt(distance: Float): Offset {
        if (distance <= 0f) return waypoints.first()
        if (distance >= cumulativeLengths.last()) return waypoints.last()
        for (i in 1 until waypoints.size) {
            val d0 = cumulativeLengths[i - 1]
            val d1 = cumulativeLengths[i]
            if (distance in d0..d1) {
                val span = (d1 - d0).coerceAtLeast(0.001f)
                val t = (distance - d0) / span
                val p0 = waypoints[i - 1]
                val p1 = waypoints[i]
                return Offset(
                    x = p0.x + (p1.x - p0.x) * t,
                    y = p0.y + (p1.y - p0.y) * t
                )
            }
        }
        return waypoints.last()
    }

    result.add(interpolateAt(startDist))
    for (i in 1 until waypoints.size - 1) {
        val d = cumulativeLengths[i]
        if (d > startDist + 0.5f && d < endDist - 0.5f) {
            result.add(waypoints[i])
        }
    }
    result.add(interpolateAt(endDist))
    return result
}
