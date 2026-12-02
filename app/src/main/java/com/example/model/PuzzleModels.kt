package com.example.model

/**
 * Immutable cardinal movement directions for every Arrow on the board.
 */
enum class ArrowDirection(
    val dRow: Int,
    val dCol: Int,
    val angleDegrees: Float,
    val symbol: String,
    val label: String
) {
    UP(dRow = -1, dCol = 0, angleDegrees = -90f, symbol = "↑", label = "UP"),
    DOWN(dRow = 1, dCol = 0, angleDegrees = 90f, symbol = "↓", label = "DOWN"),
    LEFT(dRow = 0, dCol = -1, angleDegrees = 180f, symbol = "←", label = "LEFT"),
    RIGHT(dRow = 0, dCol = 1, angleDegrees = 0f, symbol = "→", label = "RIGHT");

    fun opposite(): ArrowDirection = when (this) {
        UP -> DOWN
        DOWN -> UP
        LEFT -> RIGHT
        RIGHT -> LEFT
    }

    companion object {
        fun fromCode(code: Char): ArrowDirection? = when (code.uppercaseChar()) {
            'U', '^', '↑' -> UP
            'D', 'V', '↓' -> DOWN
            'L', '<', '←' -> LEFT
            'R', '>', '→' -> RIGHT
            else -> null
        }
    }
}

/**
 * Finite State Machine (FSM) states for each Arrow on the board.
 */
enum class ArrowState {
    /** Stationary in its assigned grid/graph path. */
    IDLE,

    /** Highlighted by the Hint solver as a guaranteed unblocked move. */
    HINTED,

    /** Actively slithering along its body bends and forward ray out of the viewport. */
    ESCAPING,

    /** Forward ray is obstructed by another arrow; slides to impact point and recoils back. */
    BLOCKED_RECOIL,

    /** Completely cleared the board boundaries (removed from occupancy grid). */
    ESCAPED
}

/**
 * Represents a Multi-Segment Bent Polyline Arrow (or single-cell arrow) on the game board,
 * matching the "Arrow Puzzle: Tap Puzzle Games" labyrinth mechanic.
 *
 * @property id Unique integer ID (> 0) stored in the flat `IntArray` occupancy grid across all `bodyNodes`.
 * @property bodyNodes Ordered list of flat 1D node indices `[tailNode, ..., bendNode, ..., headNode]`.
 *                     The last element (`bodyNodes.last()`) is ALWAYS the arrowhead cell!
 * @property nodeIndex Flat 1D node index of the arrowhead (`bodyNodes.last()`).
 * @property row Grid row coordinate of the arrowhead.
 * @property col Grid column coordinate of the arrowhead.
 * @property direction Immutable direction (`UP`, `DOWN`, `LEFT`, `RIGHT`) the arrowhead points.
 * @property isBlueAccent Whether this arrow is styled in bright Sky Blue (`#2185F0`) vs Deep Navy (`#0F1B3D`).
 * @property state Current visual/interaction state.
 * @property animOffsetCells Current slither displacement in grid-cell units along its path track.
 * @property maxTravelCells Distance in cells to either the boundary exit or the collision point.
 * @property blockedByArrowId ID of the stationary arrow that obstructed the last tap attempt, if any.
 * @property reverseOrder The step index during Reverse Simulation generation (LIFO solution order).
 */
data class ArrowEntity(
    val id: Int,
    val bodyNodes: List<Int>,
    val nodeIndex: Int,
    val row: Int,
    val col: Int,
    val direction: ArrowDirection,
    val isBlueAccent: Boolean = false,
    val state: ArrowState = ArrowState.IDLE,
    val animOffsetCells: Float = 0f,
    val maxTravelCells: Float = 0f,
    val blockedByArrowId: Int? = null,
    val reverseOrder: Int = 0
)

/**
 * Precomputed Graph Node representing a playable cell in the dot-matrix grid.
 */
class GraphNode(
    val nodeIndex: Int,
    val row: Int,
    val col: Int,
    val isActiveSlot: Boolean,
    val escapeRays: Map<ArrowDirection, IntArray>
)

/**
 * Result of a strict raycast collision check when an arrow is tapped.
 */
sealed class MoveEvaluation {
    data class ClearEscape(
        val arrowId: Int,
        val traversedNodes: IntArray,
        val distanceToExitCells: Float
    ) : MoveEvaluation()

    data class BlockedByArrow(
        val arrowId: Int,
        val blockerArrowId: Int,
        val blockerNodeIndex: Int,
        val freeCellsBeforeImpact: Float,
        val pathNodesToBlocker: IntArray
    ) : MoveEvaluation()

    data object Ignored : MoveEvaluation()
}

/**
 * Curated and procedural level archetypes matching the Arrow Puzzle progression.
 */
enum class LevelArchetype(
    val levelNumber: Int,
    val title: String,
    val subtitle: String,
    val rows: Int,
    val cols: Int,
    val isHardcodedMatrix: Boolean
) {
    LEVEL_1_CLASSIC_8X8(
        levelNumber = 1,
        title = "Level 1 • 8x8 Maze",
        subtitle = "Bent Polyline Labyrinth",
        rows = 8,
        cols = 8,
        isHardcodedMatrix = false
    ),
    LEVEL_2_ROTARY_6X6(
        levelNumber = 2,
        title = "Level 2 • 6x6 Core",
        subtitle = "Compact Interlocking Bends",
        rows = 6,
        cols = 6,
        isHardcodedMatrix = false
    ),
    LEVEL_3_CROSS_LABYRINTH(
        levelNumber = 3,
        title = "Level 3 • 9x9 Cross",
        subtitle = "Citadel Bent Arrow Network",
        rows = 9,
        cols = 9,
        isHardcodedMatrix = false
    ),
    LEVEL_4_RING_FORTRESS(
        levelNumber = 4,
        title = "Level 4 • 10x10 Ring",
        subtitle = "Dense Multi-Turn Corridors",
        rows = 10,
        cols = 10,
        isHardcodedMatrix = false
    ),
    LEVEL_5_DENSE_10X10(
        levelNumber = 5,
        title = "Level 5 • 12x12 Master",
        subtitle = "Grand Labyrinth Tap-Away",
        rows = 12,
        cols = 12,
        isHardcodedMatrix = false
    )
}

/**
 * Records a single backward placement step from the Reverse Simulation Generator.
 */
data class GeneratorStepRecord(
    val stepNumber: Int,
    val arrowId: Int,
    val row: Int,
    val col: Int,
    val direction: ArrowDirection,
    val segmentCount: Int,
    val clearRayLength: Int,
    val explanation: String
)
