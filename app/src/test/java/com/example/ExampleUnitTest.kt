package com.example

import com.example.engine.BoardGraphEngine
import com.example.model.LevelArchetype
import com.example.model.MoveEvaluation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun strictCollisionCheck_blocksWhenStationaryArrowInPath_andClearsWhenPathOpen() {
        val engine = BoardGraphEngine(rows = 4, cols = 4)
        val matrix = arrayOf(
            arrayOf(".", ".", ".", "."),
            arrayOf(".", "R", "U", "."),
            arrayOf(".", ".", ".", "."),
            arrayOf(".", ".", ".", ".")
        )
        engine.loadFrom2DMatrix(matrix)

        val arrows = engine.getRemainingArrows()
        assertEquals(2, arrows.size)
        val rightArrow = arrows.first { it.row == 1 && it.col == 1 }
        val upArrow = arrows.first { it.row == 1 && it.col == 2 }

        val blockedEval = engine.evaluateTapMove(rightArrow.id)
        assertTrue(blockedEval is MoveEvaluation.BlockedByArrow)
        assertEquals(upArrow.id, (blockedEval as MoveEvaluation.BlockedByArrow).blockerArrowId)

        val clearEval = engine.evaluateTapMove(upArrow.id)
        assertTrue(clearEval is MoveEvaluation.ClearEscape)
        engine.markArrowEscaped(upArrow.id)
        assertFalse(engine.isBoardCleared())

        val nowClearEval = engine.evaluateTapMove(rightArrow.id)
        assertTrue(nowClearEval is MoveEvaluation.ClearEscape)
        engine.markArrowEscaped(rightArrow.id)

        assertTrue(engine.isBoardCleared())
    }

    @Test
    fun reverseSimulationGenerator_produces100PercentSolvableLevels() {
        for (archetype in LevelArchetype.entries) {
            val engine = BoardGraphEngine.createForArchetype(archetype, seed = 42L)
            var safetyCounter = 0
            val initialCount = engine.getRemainingArrows().size
            assertTrue("Expected non-empty board for $archetype", initialCount > 0)

            while (!engine.isBoardCleared() && safetyCounter < 500) {
                val nextSolvableId = engine.findSolvableArrowId()
                assertNotNull("Board deadlocked on $archetype!", nextSolvableId)
                val moveEval = engine.evaluateTapMove(nextSolvableId!!)
                assertTrue(moveEval is MoveEvaluation.ClearEscape)
                engine.markArrowEscaped(nextSolvableId)
                safetyCounter++
            }

            assertTrue("Level $archetype should reach win condition", engine.isBoardCleared())
        }
    }

    @Test
    fun endlessStageGenerator_producesSolvableBoardsAcrossStages() {
        for (stage in 1..15) {
            val engine = BoardGraphEngine.createForStage(stage)
            var safetyCounter = 0
            assertTrue("Expected non-empty board for stage $stage", engine.getRemainingArrows().isNotEmpty())

            while (!engine.isBoardCleared() && safetyCounter < 500) {
                val nextSolvableId = engine.findSolvableArrowId()
                assertNotNull("Board deadlocked on stage $stage!", nextSolvableId)
                engine.markArrowEscaped(nextSolvableId!!)
                safetyCounter++
            }

            assertTrue("Stage $stage should be solvable", engine.isBoardCleared())
        }
    }
}
