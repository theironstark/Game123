package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.audio.SoundEffectPlayer
import com.example.data.PlayerProgress
import com.example.data.ProgressRepository
import com.example.engine.BoardGraphEngine
import com.example.model.ArrowDirection
import com.example.model.ArrowEntity
import com.example.model.ArrowState
import com.example.model.GraphNode
import com.example.model.MoveEvaluation
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Lightweight burst descriptor emitted when an arrow cleanly escapes the board,
 * driving smooth particle effects on the Canvas (with ZERO camera shake).
 */
data class EscapeBurstEvent(
    val id: Long,
    val row: Int,
    val col: Int,
    val direction: ArrowDirection,
    val isBlueAccent: Boolean
)

/**
 * Minimal, clean UI state for the instant-play endless puzzle board with saved progress.
 */
data class PuzzleUiState(
    val stageNumber: Int = 1,
    val rows: Int = 5,
    val cols: Int = 5,
    val nodes: List<GraphNode> = emptyList(),
    val arrows: List<ArrowEntity> = emptyList(),
    val remainingCount: Int = 0,
    val heartsRemaining: Int = 3,
    val maxHearts: Int = 3,
    val hintsRemaining: Int = 3,
    val completedLevels: Set<Int> = emptySet(),
    val isMuted: Boolean = false,
    val isOutOfHearts: Boolean = false,
    val isStageCleared: Boolean = false,
    val highlightedRayNodes: List<Int> = emptyList(),
    val isHighlightedRayBlocked: Boolean = false,
    val lastTapCell: Pair<Int, Int>? = null,
    val collisionShakeTick: Int = 0,
    val collisionFlashActive: Boolean = false,
    val escapeBurstEvent: EscapeBurstEvent? = null
)

class PuzzleViewModel(
    private val progressRepository: ProgressRepository? = null
) : ViewModel() {

    private var stageSeedOffset: Long = 0L
    private var burstIdCounter: Long = 1L
    private lateinit var engine: BoardGraphEngine
    private val activeAnimJobs = mutableMapOf<Int, Job>()

    private val _uiState = MutableStateFlow(PuzzleUiState())
    val uiState: StateFlow<PuzzleUiState> = _uiState.asStateFlow()

    init {
        val saved = progressRepository?.load() ?: PlayerProgress()
        SoundEffectPlayer.setMuted(saved.isMuted)
        val restoredHearts = if (saved.hearts <= 0) 3 else saved.hearts
        loadStage(
            stage = saved.currentLevel,
            heartsOverride = restoredHearts,
            hintsOverride = saved.hints,
            completedOverride = saved.completedLevels,
            mutedOverride = saved.isMuted,
            playStartSound = false
        )
    }

    fun loadStage(
        stage: Int,
        newSeed: Boolean = false,
        heartsOverride: Int? = null,
        hintsOverride: Int? = null,
        completedOverride: Set<Int>? = null,
        mutedOverride: Boolean? = null,
        playStartSound: Boolean = false
    ) {
        cancelAllAnimations()
        if (newSeed) {
            stageSeedOffset++
        }
        engine = BoardGraphEngine.createForStage(stage, stageSeedOffset)
        val allArrows = engine.getAllArrows()

        _uiState.update { prev ->
            val hearts = (heartsOverride ?: prev.maxHearts).coerceIn(1, prev.maxHearts)
            val hints = (hintsOverride ?: prev.hintsRemaining).coerceAtLeast(0)
            val completed = completedOverride ?: prev.completedLevels
            val muted = mutedOverride ?: prev.isMuted
            prev.copy(
                stageNumber = stage,
                rows = engine.rows,
                cols = engine.cols,
                nodes = engine.nodes.toList(),
                arrows = allArrows,
                remainingCount = allArrows.size,
                heartsRemaining = hearts,
                hintsRemaining = hints,
                completedLevels = completed,
                isMuted = muted,
                isOutOfHearts = false,
                isStageCleared = false,
                highlightedRayNodes = emptyList(),
                isHighlightedRayBlocked = false,
                lastTapCell = null,
                collisionFlashActive = false,
                escapeBurstEvent = null
            )
        }
        persistCurrentState()
        if (playStartSound) {
            SoundEffectPlayer.playNextLevel()
        }
    }

    fun advanceToNextStage() {
        val nextStage = _uiState.value.stageNumber + 1
        loadStage(stage = nextStage, newSeed = false, playStartSound = true)
    }

    fun restartCurrentStage() {
        SoundEffectPlayer.unlockOnTouch()
        SoundEffectPlayer.playTap()
        loadStage(
            stage = _uiState.value.stageNumber,
            newSeed = false,
            heartsOverride = _uiState.value.maxHearts,
            playStartSound = false
        )
    }

    /**
     * Resets all saved progress (current level, hearts, hints, completed levels) back to Stage 1.
     * Only invoked via the explicit "Reset progress" button.
     */
    fun resetProgress() {
        SoundEffectPlayer.unlockOnTouch()
        SoundEffectPlayer.playTap()
        val fresh = progressRepository?.reset(preserveMute = true)
            ?: PlayerProgress(isMuted = _uiState.value.isMuted)
        stageSeedOffset = 0L
        loadStage(
            stage = fresh.currentLevel,
            heartsOverride = fresh.hearts,
            hintsOverride = fresh.hints,
            completedOverride = fresh.completedLevels,
            mutedOverride = fresh.isMuted,
            playStartSound = false
        )
    }

    fun toggleMute() {
        SoundEffectPlayer.unlockOnTouch()
        val nextMuted = !_uiState.value.isMuted
        SoundEffectPlayer.setMuted(nextMuted)
        _uiState.update { it.copy(isMuted = nextMuted) }
        persistCurrentState()
        if (!nextMuted) {
            SoundEffectPlayer.playTap()
        }
    }

    /**
     * Called after watching a Rewarded Video Ad on stage fail (Revive / Continue).
     */
    fun reviveWithFullHearts() {
        _uiState.update {
            it.copy(
                heartsRemaining = it.maxHearts,
                isOutOfHearts = false,
                collisionFlashActive = false
            )
        }
        persistCurrentState()
    }

    /**
     * Called after watching a Rewarded Video Ad for an Extra Heart.
     */
    fun grantExtraHeart() {
        _uiState.update { state ->
            val nextHearts = (state.heartsRemaining + 1).coerceAtMost(state.maxHearts)
            state.copy(
                heartsRemaining = nextHearts,
                isOutOfHearts = false
            )
        }
        persistCurrentState()
    }

    /**
     * Uses 1 saved hint if available and highlights a guaranteed unblocked arrow.
     */
    fun useSavedHint(): Boolean {
        val state = _uiState.value
        if (state.isStageCleared || state.isOutOfHearts || state.hintsRemaining <= 0) return false
        SoundEffectPlayer.unlockOnTouch()
        SoundEffectPlayer.playTap()
        return highlightSolvableArrow(consumeHint = true)
    }

    /**
     * Called after watching a Rewarded Video Ad for Hints — grants bonus hints and immediately
     * reveals a guaranteed unblocked arrow.
     */
    fun grantRewardedHintsAndReveal(bonusHints: Int = 3) {
        _uiState.update { prev ->
            prev.copy(hintsRemaining = prev.hintsRemaining + bonusHints)
        }
        highlightSolvableArrow(consumeHint = true)
    }

    private fun highlightSolvableArrow(consumeHint: Boolean): Boolean {
        val state = _uiState.value
        if (state.isStageCleared || state.isOutOfHearts) return false

        val solvableId = engine.findSolvableArrowId() ?: return false
        val arrow = engine.getAllArrows().firstOrNull { it.id == solvableId } ?: return false
        val ray = engine.nodes[arrow.nodeIndex].escapeRays[arrow.direction]?.toList().orEmpty()

        for (existing in engine.getRemainingArrows()) {
            if (existing.state == ArrowState.HINTED) {
                engine.updateArrowState(existing.id, ArrowState.IDLE)
            }
        }
        engine.updateArrowState(solvableId, ArrowState.HINTED)

        _uiState.update { prev ->
            val updatedHints = if (consumeHint) (prev.hintsRemaining - 1).coerceAtLeast(0) else prev.hintsRemaining
            prev.copy(
                arrows = engine.getAllArrows(),
                hintsRemaining = updatedHints,
                highlightedRayNodes = ray,
                isHighlightedRayBlocked = false,
                lastTapCell = arrow.row to arrow.col
            )
        }
        persistCurrentState()
        return true
    }

    /**
     * Handles tapping any grid cell on the puzzle board.
     */
    fun onCellTapped(row: Int, col: Int) {
        SoundEffectPlayer.unlockOnTouch()
        val state = _uiState.value
        if (state.isStageCleared || state.isOutOfHearts) return

        val arrowId = engine.getArrowIdAtCell(row, col) ?: return
        if (activeAnimJobs.containsKey(arrowId)) return

        // Play tap.wav on every arrow tap
        SoundEffectPlayer.playTap()
        _uiState.update { it.copy(lastTapCell = row to col) }

        when (val evaluation = engine.evaluateTapMove(arrowId)) {
            is MoveEvaluation.ClearEscape -> animateClearEscape(evaluation)
            is MoveEvaluation.BlockedByArrow -> animateBlockedCollision(evaluation)
            MoveEvaluation.Ignored -> Unit
        }
    }

    /**
     * Clean Escape: smooth slithering exit with whoosh sound & burst particles, ZERO camera shake.
     */
    private fun animateClearEscape(eval: MoveEvaluation.ClearEscape) {
        val arrowId = eval.arrowId
        val arrow = engine.getAllArrows().firstOrNull { it.id == arrowId } ?: return

        SoundEffectPlayer.playEscapeWhoosh()

        val burst = EscapeBurstEvent(
            id = burstIdCounter++,
            row = arrow.row,
            col = arrow.col,
            direction = arrow.direction,
            isBlueAccent = arrow.isBlueAccent
        )

        val job = viewModelScope.launch {
            val totalDistance = eval.distanceToExitCells.coerceAtLeast(2f)
            engine.updateArrowState(
                arrowId = arrowId,
                newState = ArrowState.ESCAPING,
                animOffsetCells = 0f,
                maxTravelCells = totalDistance
            )

            _uiState.update { state ->
                state.copy(
                    highlightedRayNodes = emptyList(),
                    isHighlightedRayBlocked = false,
                    escapeBurstEvent = burst
                )
            }

            val frames = 12
            for (step in 1..frames) {
                val progress = step.toFloat() / frames.toFloat()
                val easedOffset = totalDistance * (progress * progress * 0.45f + progress * 0.55f)
                engine.updateArrowState(
                    arrowId = arrowId,
                    newState = ArrowState.ESCAPING,
                    animOffsetCells = easedOffset,
                    maxTravelCells = totalDistance
                )
                syncEngineToUiState()
                delay(16L)
            }

            engine.markArrowEscaped(arrowId)
            val cleared = engine.isBoardCleared()
            val remaining = engine.getRemainingArrows().size

            if (cleared) {
                SoundEffectPlayer.playNextLevel()
            }

            _uiState.update { state ->
                val updatedCompleted = if (cleared) {
                    state.completedLevels + state.stageNumber
                } else {
                    state.completedLevels
                }
                state.copy(
                    arrows = engine.getAllArrows(),
                    remainingCount = remaining,
                    completedLevels = updatedCompleted,
                    isStageCleared = cleared,
                    lastTapCell = null
                )
            }

            if (cleared) {
                // Save next unlocked level immediately so relaunching resumes on the newly unlocked stage
                val s = _uiState.value
                progressRepository?.save(
                    PlayerProgress(
                        currentLevel = s.stageNumber + 1,
                        hearts = s.maxHearts,
                        hints = s.hintsRemaining,
                        completedLevels = s.completedLevels,
                        isMuted = s.isMuted
                    )
                )
            }

            activeAnimJobs.remove(arrowId)
        }
        activeAnimJobs[arrowId] = job
    }

    /**
     * Blocked Collision / Wrong Move: slides forward to impact, triggers sharp camera shake,
     * brief red flash, bounce-back recoil, and game_fail.mp3 sound.
     */
    private fun animateBlockedCollision(eval: MoveEvaluation.BlockedByArrow) {
        val arrowId = eval.arrowId

        val job = viewModelScope.launch {
            val maxSlide = (eval.freeCellsBeforeImpact + 0.36f).coerceAtLeast(0.28f)
            val updatedHearts = (_uiState.value.heartsRemaining - 1).coerceAtLeast(0)

            val forwardFrames = 4
            for (f in 1..forwardFrames) {
                val frac = f.toFloat() / forwardFrames
                engine.updateArrowState(
                    arrowId = arrowId,
                    newState = ArrowState.BLOCKED_RECOIL,
                    animOffsetCells = maxSlide * frac,
                    maxTravelCells = maxSlide,
                    blockedByArrowId = eval.blockerArrowId
                )
                syncEngineToUiState()
                delay(14L)
            }

            // Impact moment: sharp camera shake, red flash, heart loss, and game_fail.mp3
            SoundEffectPlayer.playGameFail()
            _uiState.update { state ->
                state.copy(
                    heartsRemaining = updatedHearts,
                    highlightedRayNodes = eval.pathNodesToBlocker.toList(),
                    isHighlightedRayBlocked = true,
                    collisionShakeTick = state.collisionShakeTick + 1,
                    collisionFlashActive = true
                )
            }
            persistCurrentState()

            val recoilFrames = 6
            for (f in 1..recoilFrames) {
                val frac = 1f - (f.toFloat() / recoilFrames)
                engine.updateArrowState(
                    arrowId = arrowId,
                    newState = ArrowState.BLOCKED_RECOIL,
                    animOffsetCells = maxSlide * frac,
                    maxTravelCells = maxSlide,
                    blockedByArrowId = eval.blockerArrowId
                )
                syncEngineToUiState()
                delay(16L)
            }

            engine.updateArrowState(
                arrowId = arrowId,
                newState = ArrowState.IDLE,
                animOffsetCells = 0f,
                blockedByArrowId = null
            )

            val failed = updatedHearts == 0
            if (failed) {
                SoundEffectPlayer.playStageFail()
            }

            _uiState.update { state ->
                state.copy(
                    arrows = engine.getAllArrows(),
                    isOutOfHearts = failed,
                    highlightedRayNodes = emptyList(),
                    isHighlightedRayBlocked = false,
                    collisionFlashActive = false,
                    lastTapCell = null
                )
            }
            persistCurrentState()
            activeAnimJobs.remove(arrowId)
        }
        activeAnimJobs[arrowId] = job
    }

    private fun persistCurrentState() {
        val s = _uiState.value
        val persistedLevel = if (s.isStageCleared) s.stageNumber + 1 else s.stageNumber
        progressRepository?.save(
            PlayerProgress(
                currentLevel = persistedLevel,
                hearts = s.heartsRemaining,
                hints = s.hintsRemaining,
                completedLevels = s.completedLevels,
                isMuted = s.isMuted
            )
        )
    }

    private fun syncEngineToUiState() {
        _uiState.update { state ->
            state.copy(
                arrows = engine.getAllArrows(),
                remainingCount = engine.getRemainingArrows().size
            )
        }
    }

    private fun cancelAllAnimations() {
        activeAnimJobs.values.forEach { it.cancel() }
        activeAnimJobs.clear()
    }

    companion object {
        fun factory(progressRepository: ProgressRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return PuzzleViewModel(progressRepository) as T
                }
            }
    }
}
