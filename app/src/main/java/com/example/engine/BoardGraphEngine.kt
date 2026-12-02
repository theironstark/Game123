package com.example.engine

import com.example.model.ArrowDirection
import com.example.model.ArrowEntity
import com.example.model.ArrowState
import com.example.model.GeneratorStepRecord
import com.example.model.GraphNode
import com.example.model.LevelArchetype
import com.example.model.MoveEvaluation
import kotlin.random.Random

/**
 * Core Native Game Engine for "Arrow Puzzle: Tap Puzzle Games" (`BoardGraphEngine`).
 *
 * ### Key Architectural Mechanisms:
 * 1. **Multi-Segment Bent Polyline Arrows + O(1) Flat `IntArray` Occupancy**:
 *    Each arrow spans an ordered chain of orthogonal grid cells `bodyNodes = [tail, ..., bend, ..., head]`
 *    and points out of `head` in `direction` (`UP`, `DOWN`, `LEFT`, `RIGHT`).
 *    Every cell in `bodyNodes` stores `arrow.id` in the contiguous `occupancyGrid: IntArray(rows * cols)`.
 *    Tapping *any* segment (tail, corner bend, or arrowhead) immediately resolves `arrow.id` in $O(1)$ time!
 *
 * 2. **Slithering Escape & Strict Raycast Collision Detection**:
 *    When an arrow is tapped, its head traces `nodes[headNode].escapeRays[direction]` to the board exit.
 *    - If any cell in front of `headNode` contains another arrow (`occupancyGrid[idx] != EMPTY_CELL`),
 *      movement is strictly blocked at that exact cell (`MoveEvaluation.BlockedByArrow`).
 *    - If the forward ray to the boundary is clear, the arrow slithers forward along its own bent body
 *      path and out along the escape ray (`MoveEvaluation.ClearEscape`).
 *
 * 3. **Bent-Arrow Reverse Simulation Generator**:
 *    Starts from an empty board (the final Win state) and places bent arrows *backward* from exit rays:
 *    - Picks an unoccupied `headNode` and `direction` whose forward ray to the perimeter is 100% empty.
 *    - Grows a bent polyline tail (`2..6` segments with 90-degree turns) into adjacent unoccupied cells
 *      that do not intersect its own forward ray.
 *    - Because an escaping arrow's tail only travels through its own `bodyNodes` and out along
 *      `forwardRay(headNode, direction)`, every generated bent-arrow labyrinth is **100% mathematically
 *      guaranteed solvable without deadlocks**.
 */
class BoardGraphEngine(
    val rows: Int,
    val cols: Int,
    activeSlotPredicate: (row: Int, col: Int) -> Boolean = { _, _ -> true }
) {
    val totalNodes: Int = rows * cols

    val nodes: Array<GraphNode> = Array(totalNodes) { idx ->
        val r = idx / cols
        val c = idx % cols
        val isActive = activeSlotPredicate(r, c)
        val rays = buildEscapeRays(r, c, rows, cols)
        GraphNode(
            nodeIndex = idx,
            row = r,
            col = c,
            isActiveSlot = isActive,
            escapeRays = rays
        )
    }

    /** Contiguous 1D occupancy array: `-1` = empty, `> 0` = occupying `arrow.id`. */
    private val occupancyGrid = IntArray(totalNodes) { EMPTY_CELL }

    /** Fast lookup map by `arrow.id`. */
    private val arrowById = mutableMapOf<Int, ArrowEntity>()

    /** LIFO stack of arrow IDs in reverse-simulation injection order. */
    private val guaranteedSolutionOrder = mutableListOf<Int>()

    /** Step-by-step Reverse Simulation Generator log. */
    private val generatorStepLogs = mutableListOf<GeneratorStepRecord>()

    fun toNodeIndex(row: Int, col: Int): Int = row * cols + col

    fun getOccupancySnapshot(): IntArray = occupancyGrid.copyOf()

    fun getAllArrows(): List<ArrowEntity> = arrowById.values.sortedBy { it.id }

    fun getRemainingArrows(): List<ArrowEntity> =
        arrowById.values.filter { it.state != ArrowState.ESCAPED }

    fun getGeneratorSteps(): List<GeneratorStepRecord> = generatorStepLogs.toList()

    /**
     * Looks up which active arrow occupies `(row, col)` (whether tail, bend, or head).
     */
    fun getArrowIdAtCell(row: Int, col: Int): Int? {
        if (row !in 0 until rows || col !in 0 until cols) return null
        val id = occupancyGrid[toNodeIndex(row, col)]
        return if (id != EMPTY_CELL) id else null
    }

    fun clearBoard() {
        occupancyGrid.fill(EMPTY_CELL)
        arrowById.clear()
        guaranteedSolutionOrder.clear()
        generatorStepLogs.clear()
    }

    /**
     * Strict Raycast Collision Evaluation from the arrow's head cell along its immutable `direction`.
     */
    fun evaluateTapMove(arrowId: Int): MoveEvaluation {
        val arrow = arrowById[arrowId] ?: return MoveEvaluation.Ignored
        if (arrow.state == ArrowState.ESCAPED || arrow.state == ArrowState.ESCAPING) {
            return MoveEvaluation.Ignored
        }

        val originNode = nodes[arrow.nodeIndex]
        val forwardRay = originNode.escapeRays[arrow.direction] ?: IntArray(0)

        for (stepIndex in forwardRay.indices) {
            val targetNodeIndex = forwardRay[stepIndex]
            val occupantArrowId = occupancyGrid[targetNodeIndex]
            if (occupantArrowId != EMPTY_CELL && occupantArrowId != arrowId) {
                val pathUpToBlocker = forwardRay.copyOfRange(0, stepIndex + 1)
                return MoveEvaluation.BlockedByArrow(
                    arrowId = arrowId,
                    blockerArrowId = occupantArrowId,
                    blockerNodeIndex = targetNodeIndex,
                    freeCellsBeforeImpact = stepIndex.toFloat(),
                    pathNodesToBlocker = pathUpToBlocker
                )
            }
        }

        // For a multi-segment bent arrow of length L, its tail needs to travel (L - 1) cells to reach
        // the head cell, plus (forwardRay.size + 1) cells to completely exit the board viewport!
        val totalClearDistance = (arrow.bodyNodes.size + forwardRay.size + 0.5f)
        return MoveEvaluation.ClearEscape(
            arrowId = arrowId,
            traversedNodes = forwardRay,
            distanceToExitCells = totalClearDistance
        )
    }

    /**
     * Frees all grid cells occupied by [arrowId] (tail, bends, and head) from `occupancyGrid`.
     */
    fun markArrowEscaped(arrowId: Int) {
        val current = arrowById[arrowId] ?: return
        for (cellIdx in current.bodyNodes) {
            if (occupancyGrid[cellIdx] == arrowId) {
                occupancyGrid[cellIdx] = EMPTY_CELL
            }
        }
        arrowById[arrowId] = current.copy(
            state = ArrowState.ESCAPED,
            animOffsetCells = 0f,
            blockedByArrowId = null
        )
        guaranteedSolutionOrder.remove(arrowId)
    }

    fun updateArrowState(
        arrowId: Int,
        newState: ArrowState,
        animOffsetCells: Float = 0f,
        maxTravelCells: Float = 0f,
        blockedByArrowId: Int? = null
    ) {
        val current = arrowById[arrowId] ?: return
        arrowById[arrowId] = current.copy(
            state = newState,
            animOffsetCells = animOffsetCells,
            maxTravelCells = maxTravelCells,
            blockedByArrowId = blockedByArrowId
        )
    }

    fun findSolvableArrowId(): Int? {
        for (i in guaranteedSolutionOrder.indices.reversed()) {
            val candidateId = guaranteedSolutionOrder[i]
            if (evaluateTapMove(candidateId) is MoveEvaluation.ClearEscape) {
                return candidateId
            }
        }
        for (arrow in arrowById.values) {
            if (arrow.state != ArrowState.ESCAPED && evaluateTapMove(arrow.id) is MoveEvaluation.ClearEscape) {
                return arrow.id
            }
        }
        return null
    }

    fun isBoardCleared(): Boolean =
        arrowById.isNotEmpty() && arrowById.values.all { it.state == ArrowState.ESCAPED }

    // =========================================================================
    // 1. 2D MATRIX INITIALIZATION (Supports unit tests & classic matrix grids)
    // =========================================================================

    fun loadFrom2DMatrix(matrix: Array<Array<String>>) {
        clearBoard()
        var nextId = 1
        val tempArrows = mutableListOf<ArrowEntity>()

        for (r in 0 until minOf(rows, matrix.size)) {
            val rowArray = matrix[r]
            for (c in 0 until minOf(cols, rowArray.size)) {
                val token = rowArray[c].trim()
                if (token.isNotEmpty() && token != ".") {
                    val dir = ArrowDirection.fromCode(token[0]) ?: continue
                    val nodeIdx = toNodeIndex(r, c)
                    if (!nodes[nodeIdx].isActiveSlot) continue

                    val arrow = ArrowEntity(
                        id = nextId,
                        bodyNodes = listOf(nodeIdx),
                        nodeIndex = nodeIdx,
                        row = r,
                        col = c,
                        direction = dir,
                        isBlueAccent = (nextId % 3 == 0),
                        state = ArrowState.IDLE,
                        reverseOrder = nextId
                    )
                    nextId++
                    occupancyGrid[nodeIdx] = arrow.id
                    arrowById[arrow.id] = arrow
                    tempArrows.add(arrow)
                }
            }
        }
        computeSolutionOrderForSeededBoard(tempArrows)
    }

    // =========================================================================
    // 2. BENT-ARROW REVERSE SIMULATION GENERATOR (Exact Screenshot Style)
    // =========================================================================

    /**
     * Generates a dense labyrinth of interlocking **multi-segment bent arrows** (with 90-degree
     * corners, U-bends, L-shapes, and straight shafts) using **Reverse Simulation**.
     *
     * Every arrow placed at Step `k` has a 100% clear forward ray from its `headNode` to the
     * boundary exit at the moment of injection, and its bent body `[tail, ..., headNode]` is
     * grown backward through adjacent empty cells outside that forward ray.
     */
    fun generateByReverseSimulation(
        targetFillRatio: Float = 0.90f,
        randomSeed: Long = System.currentTimeMillis()
    ) {
        clearBoard()
        val rng = Random(randomSeed)
        val activeNodes = nodes.filter { it.isActiveSlot }
        val targetOccupiedCells = (activeNodes.size * targetFillRatio).toInt().coerceAtLeast(1)

        var occupiedCellsCount = 0
        var nextArrowId = 1
        var step = 1

        while (occupiedCellsCount < targetOccupiedCells) {
            val emptyNodes = activeNodes.filter { occupancyGrid[it.nodeIndex] == EMPTY_CELL }
            if (emptyNodes.isEmpty()) break

            data class HeadCandidate(
                val headNode: GraphNode,
                val direction: ArrowDirection,
                val forwardRay: IntArray,
                val score: Int
            )

            val candidates = mutableListOf<HeadCandidate>()
            for (node in emptyNodes) {
                for (dir in ArrowDirection.entries) {
                    val ray = node.escapeRays[dir] ?: continue
                    // Check if the entire forward ray to the boundary exit is currently EMPTY
                    var rayClear = true
                    for (rayIdx in ray) {
                        if (occupancyGrid[rayIdx] != EMPTY_CELL) {
                            rayClear = false
                            break
                        }
                    }
                    if (!rayClear) continue

                    // Count how many existing arrows' escape rays pass through `node`
                    var locksExisting = 0
                    for (existing in arrowById.values) {
                        val existingRay = nodes[existing.nodeIndex].escapeRays[existing.direction]
                        if (existingRay != null && existingRay.contains(node.nodeIndex)) {
                            locksExisting++
                        }
                    }

                    // Count available empty neighbors (not in forward ray) so we can grow a bent tail
                    val raySet = ray.toSet()
                    val availableTailDirs = ArrowDirection.entries.count { tailDir ->
                        if (tailDir == dir) false
                        else {
                            val nr = node.row + tailDir.dRow
                            val nc = node.col + tailDir.dCol
                            if (nr in 0 until rows && nc in 0 until cols) {
                                val nIdx = toNodeIndex(nr, nc)
                                nodes[nIdx].isActiveSlot &&
                                    occupancyGrid[nIdx] == EMPTY_CELL &&
                                    !raySet.contains(nIdx)
                            } else false
                        }
                    }

                    // Strongly prefer candidates that can grow at least 2-5 segments AND lock existing arrows
                    val tailBonus = if (availableTailDirs > 0) 20 else 0
                    val score = tailBonus + (locksExisting * 8) + (ray.size * 3) + rng.nextInt(0, 6)
                    candidates.add(HeadCandidate(node, dir, ray, score))
                }
            }

            if (candidates.isEmpty()) break

            candidates.sortByDescending { it.score }
            val poolSize = minOf(6, candidates.size)
            val chosen = candidates[rng.nextInt(poolSize)]

            // Grow a bent polyline tail backward from `chosen.headNode`
            val desiredLength = rng.nextInt(3, 7) // 3 to 6 grid cells per bent arrow
            val bodyHeadToTail = growBentArrowBody(
                headNode = chosen.headNode,
                headDirection = chosen.direction,
                forwardRaySet = chosen.forwardRay.toSet(),
                maxSegments = desiredLength,
                rng = rng
            )

            // Reverse so `bodyNodes` is ordered `[tail, ..., bend, ..., headNode]`
            val bodyTailToHead = bodyHeadToTail.reversed()
            val arrowId = nextArrowId++

            for (cellIdx in bodyTailToHead) {
                occupancyGrid[cellIdx] = arrowId
            }
            occupiedCellsCount += bodyTailToHead.size

            val isBlue = (arrowId % 4 == 0) || (bodyTailToHead.size >= 5 && arrowId % 3 == 0)
            val arrow = ArrowEntity(
                id = arrowId,
                bodyNodes = bodyTailToHead,
                nodeIndex = chosen.headNode.nodeIndex,
                row = chosen.headNode.row,
                col = chosen.headNode.col,
                direction = chosen.direction,
                isBlueAccent = isBlue,
                state = ArrowState.IDLE,
                reverseOrder = step
            )

            arrowById[arrowId] = arrow
            guaranteedSolutionOrder.add(arrowId)

            generatorStepLogs.add(
                GeneratorStepRecord(
                    stepNumber = step,
                    arrowId = arrowId,
                    row = chosen.headNode.row,
                    col = chosen.headNode.col,
                    direction = chosen.direction,
                    segmentCount = bodyTailToHead.size,
                    clearRayLength = chosen.forwardRay.size,
                    explanation = "Injected ${bodyTailToHead.size}-cell bent arrow #$arrowId (${chosen.direction.symbol}) with head at (${chosen.headNode.row},${chosen.headNode.col})."
                )
            )
            step++
        }
    }

    /**
     * Grows a connected orthogonal chain starting from [headNode] and stepping backward into
     * unoccupied cells, encouraging 90-degree bends (L-shapes, U-turns, S-bends) while never
     * stepping into [forwardRaySet] or forming 2x2 self-touching clusters that look ambiguous.
     */
    private fun growBentArrowBody(
        headNode: GraphNode,
        headDirection: ArrowDirection,
        forwardRaySet: Set<Int>,
        maxSegments: Int,
        rng: Random
    ): List<Int> {
        val chainHeadToTail = mutableListOf(headNode.nodeIndex)
        var currentNode = headNode
        // First step behind the arrowhead must NOT go in `headDirection`
        var lastStepDir: ArrowDirection = headDirection.opposite()

        for (seg in 1 until maxSegments) {
            val validNext = mutableListOf<Pair<GraphNode, ArrowDirection>>()

            for (stepDir in ArrowDirection.entries) {
                // On the very first segment behind the head, prefer going opposite to `headDirection`
                // so the arrowhead has a clean straight neck before its first 90-degree bend!
                if (seg == 1 && stepDir == headDirection) continue

                val nr = currentNode.row + stepDir.dRow
                val nc = currentNode.col + stepDir.dCol
                if (nr !in 0 until rows || nc !in 0 until cols) continue

                val nIdx = toNodeIndex(nr, nc)
                val neighborNode = nodes[nIdx]
                if (!neighborNode.isActiveSlot) continue
                if (occupancyGrid[nIdx] != EMPTY_CELL) continue
                if (forwardRaySet.contains(nIdx)) continue
                if (chainHeadToTail.contains(nIdx)) continue

                // Prevent self-adjacent 2x2 loops so the bent line has crisp, unmistakable turns:
                // `nIdx` should only be orthogonally adjacent to `currentNode.nodeIndex` among `chainHeadToTail`.
                val touchesEarlierSegment = chainHeadToTail.dropLast(1).any { earlierIdx ->
                    val er = earlierIdx / cols
                    val ec = earlierIdx % cols
                    kotlin.math.abs(er - nr) + kotlin.math.abs(ec - nc) == 1
                }
                if (touchesEarlierSegment) continue

                validNext.add(neighborNode to stepDir)
            }

            if (validNext.isEmpty()) break

            // Weight directions:
            // - At seg == 1, strongly prefer `headDirection.opposite()` so the arrowhead has a clean neck.
            // - At seg >= 2, weight 90-degree turns (`stepDir != lastStepDir`) higher to create maze bends!
            val weighted = validNext.maxByOrNull { (_, dir) ->
                when {
                    seg == 1 && dir == headDirection.opposite() -> 10 + rng.nextInt(0, 3)
                    seg >= 2 && dir != lastStepDir -> 8 + rng.nextInt(0, 5)
                    else -> 5 + rng.nextInt(0, 4)
                }
            } ?: validNext.first()

            chainHeadToTail.add(weighted.first.nodeIndex)
            currentNode = weighted.first
            lastStepDir = weighted.second
        }

        return chainHeadToTail
    }

    private fun computeSolutionOrderForSeededBoard(arrows: List<ArrowEntity>) {
        val simulatedOccupancy = occupancyGrid.copyOf()
        val remaining = arrows.toMutableList()
        val forwardOrder = mutableListOf<ArrowEntity>()

        var progress = true
        while (remaining.isNotEmpty() && progress) {
            progress = false
            val iterator = remaining.iterator()
            while (iterator.hasNext()) {
                val candidate = iterator.next()
                val ray = nodes[candidate.nodeIndex].escapeRays[candidate.direction] ?: IntArray(0)
                val blocked = ray.any {
                    val occ = simulatedOccupancy[it]
                    occ != EMPTY_CELL && occ != candidate.id
                }
                if (!blocked) {
                    for (cell in candidate.bodyNodes) {
                        simulatedOccupancy[cell] = EMPTY_CELL
                    }
                    forwardOrder.add(candidate)
                    iterator.remove()
                    progress = true
                }
            }
        }

        val reversed = forwardOrder.reversed()
        reversed.forEachIndexed { idx, arrow ->
            guaranteedSolutionOrder.add(arrow.id)
            val rayLen = nodes[arrow.nodeIndex].escapeRays[arrow.direction]?.size ?: 0
            generatorStepLogs.add(
                GeneratorStepRecord(
                    stepNumber = idx + 1,
                    arrowId = arrow.id,
                    row = arrow.row,
                    col = arrow.col,
                    direction = arrow.direction,
                    segmentCount = arrow.bodyNodes.size,
                    clearRayLength = rayLen,
                    explanation = "Seed #${arrow.id} (${arrow.direction.symbol}) at (${arrow.row},${arrow.col}) — verified solvable."
                )
            )
        }
    }

    private fun buildEscapeRays(
        row: Int,
        col: Int,
        totalRows: Int,
        totalCols: Int
    ): Map<ArrowDirection, IntArray> {
        val map = mutableMapOf<ArrowDirection, IntArray>()
        for (dir in ArrowDirection.entries) {
            val list = mutableListOf<Int>()
            var r = row + dir.dRow
            var c = col + dir.dCol
            while (r in 0 until totalRows && c in 0 until totalCols) {
                list.add(r * totalCols + c)
                r += dir.dRow
                c += dir.dCol
            }
            map[dir] = list.toIntArray()
        }
        return map
    }

    companion object {
        const val EMPTY_CELL = -1

        val HARDCODED_8X8_MATRIX: Array<Array<String>> = arrayOf(
            arrayOf("U", "L", "L", "U", "R", "R", "R", "U"),
            arrayOf("L", "U", "L", "U", "U", "R", "U", "R"),
            arrayOf("L", "U", "U", "L", "R", "U", "U", "R"),
            arrayOf("U", "L", "U", "U", "U", "R", "R", "D"),
            arrayOf("U", "L", "L", "D", "D", "D", "R", "D"),
            arrayOf("L", "D", "D", "L", "R", "D", "D", "R"),
            arrayOf("L", "D", "L", "D", "D", "R", "D", "R"),
            arrayOf("D", "L", "L", "D", "R", "R", "R", "D")
        )

        fun createForArchetype(archetype: LevelArchetype, seed: Long): BoardGraphEngine {
            val predicate: (Int, Int) -> Boolean = when (archetype) {
                LevelArchetype.LEVEL_3_CROSS_LABYRINTH -> { r, c ->
                    val corner = (r < 2 && c < 2) || (r < 2 && c >= 7) ||
                        (r >= 7 && c < 2) || (r >= 7 && c >= 7)
                    !corner
                }
                LevelArchetype.LEVEL_4_RING_FORTRESS -> { r, c ->
                    !(r in 4..5 && c in 4..5)
                }
                else -> { _, _ -> true }
            }

            val engine = BoardGraphEngine(
                rows = archetype.rows,
                cols = archetype.cols,
                activeSlotPredicate = predicate
            )

            if (archetype.isHardcodedMatrix) {
                engine.loadFrom2DMatrix(HARDCODED_8X8_MATRIX)
            } else {
                engine.generateByReverseSimulation(
                    targetFillRatio = 0.92f,
                    randomSeed = seed + archetype.levelNumber * 7919L
                )
            }
            return engine
        }

        /**
         * Creates an endlessly advancing stage with gradually increasing board size,
         * arrow density, and occasional geometric board cutouts.
         */
        fun createForStage(stageNumber: Int, seedOffset: Long = 0L): BoardGraphEngine {
            val safeStage = stageNumber.coerceAtLeast(1)
            val (rows, cols, fillRatio, predicate) = when {
                safeStage == 1 -> Quad(5, 5, 0.74f) { _: Int, _: Int -> true }
                safeStage == 2 -> Quad(6, 6, 0.80f) { _: Int, _: Int -> true }
                safeStage == 3 -> Quad(7, 7, 0.84f) { _: Int, _: Int -> true }
                safeStage <= 5 -> Quad(8, 8, 0.86f + (safeStage - 4) * 0.03f) { _: Int, _: Int -> true }
                safeStage == 6 -> Quad(9, 9, 0.88f) { r: Int, c: Int ->
                    val corner = (r < 2 && c < 2) || (r < 2 && c >= 7) ||
                        (r >= 7 && c < 2) || (r >= 7 && c >= 7)
                    !corner
                }
                safeStage <= 8 -> Quad(9, 9, 0.90f) { _: Int, _: Int -> true }
                safeStage == 9 -> Quad(10, 10, 0.90f) { r: Int, c: Int ->
                    !(r in 4..5 && c in 4..5)
                }
                safeStage <= 12 -> Quad(10, 10, 0.92f) { _: Int, _: Int -> true }
                else -> {
                    val size = if (safeStage % 3 == 0) 12 else 11
                    val shapeVariant = safeStage % 4
                    val pred: (Int, Int) -> Boolean = when (shapeVariant) {
                        1 -> { r, c ->
                            val cut = 2
                            !((r < cut && c < cut) || (r < cut && c >= size - cut) ||
                                (r >= size - cut && c < cut) || (r >= size - cut && c >= size - cut))
                        }
                        2 -> { r, c ->
                            val mid = size / 2
                            !(r in (mid - 1)..mid && c in (mid - 1)..mid)
                        }
                        else -> { _, _ -> true }
                    }
                    Quad(size, size, 0.93f, pred)
                }
            }

            val engine = BoardGraphEngine(
                rows = rows,
                cols = cols,
                activeSlotPredicate = predicate
            )
            val stageSeed = (safeStage.toLong() * 104729L) xor (seedOffset * 7919L) xor 0x5A3C19L
            engine.generateByReverseSimulation(
                targetFillRatio = fillRatio,
                randomSeed = stageSeed
            )
            return engine
        }

        private data class Quad(
            val rows: Int,
            val cols: Int,
            val fillRatio: Float,
            val predicate: (Int, Int) -> Boolean
        )
    }
}
