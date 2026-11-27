package com.glowlinks.garden

import com.glowlinks.garden.game.*
import org.junit.Assert.*
import org.junit.Test

class BridgePuzzleTest {
    private fun line(): BridgeLevel = BridgeLevel(1, "First steps", "",
        (0..5).map { BridgeNode(it, it, 0, it == 5) },
        (0..4).map { BridgeField(it, it, it + 1, 1) },
        listOf(LightBridge(0, 1, 0)), 0, setOf(5), 4, emptyList())

    @Test fun lightCanWalkAndTheBridgeCanUseItsOtherEnd() {
        val initial = BridgeState(line())
        val walked = initial.moveLight(1)
        assertEquals(0, walked.moves)
        val carried = walked.pick(0)
        assertEquals(setOf(1), carried.reachable)
        assertEquals(listOf(0, 1), carried.landingFields)
        val advanced = carried.place(1)
        assertEquals(1, advanced.moves)
        assertEquals(setOf(1, 2), advanced.reachable)
        assertFalse(advanced.canReach(0))
        assertEquals(2, advanced.player)
    }

    @Test fun remoteStonesAndBridgesCannotBeManipulated() {
        val level = BridgeLevel(2, "", "",
            (0..3).map { BridgeNode(it, it, 0, it == 3) },
            (0..2).map { BridgeField(it, it, it + 1, 1) },
            listOf(LightBridge(0, 1, 0), LightBridge(1, 1, 2)), 0, setOf(3), 1, emptyList())
        val state = BridgeState(level)
        assertSame(state, state.moveLight(3))
        assertSame(state, state.pick(1))
    }

    @Test fun bridgeLengthMustMatchTheGap() {
        val level = BridgeLevel(3, "", "",
            listOf(BridgeNode(0, 0, 0), BridgeNode(1, 1, 0), BridgeNode(2, 3, 0, true)),
            listOf(BridgeField(0, 0, 1, 1), BridgeField(1, 1, 2, 2)),
            listOf(LightBridge(0, 1, 0)), 0, setOf(2), 1, emptyList())
        val held = BridgeState(level).pick(0, 1)
        assertSame(held, held.place(1))
        assertEquals(0, held.moves)
    }

    @Test fun bridgesCannotCrossAnOccupiedBridge() {
        val level = BridgeLevel(4, "", "",
            listOf(BridgeNode(0, 0, 1), BridgeNode(1, 2, 1), BridgeNode(2, 1, 0),
                BridgeNode(3, 1, 2, true), BridgeNode(4, 0, 0), BridgeNode(5, 0, -2)),
            listOf(BridgeField(0, 0, 1, 2, setOf(1)), BridgeField(1, 2, 3, 2, setOf(0)),
                BridgeField(2, 4, 2, 1), BridgeField(3, 4, 5, 2)),
            listOf(LightBridge(0, 2, 0), LightBridge(1, 1, 2), LightBridge(2, 2, 3)),
            4, setOf(3), 1, emptyList())
        val held = BridgeState(level).pick(2, 4)
        assertFalse(1 in held.landingFields)
        assertSame(held, held.place(1))
    }

    @Test fun undoAndCancelRestoreAtomicPlacementAndPlayerPosition() {
        val selected = BridgeState(line()).moveLight(1)
        val held = selected.pick(0)
        assertEquals(selected.positions, held.stableSnapshot().positions)
        val cancelled = held.undo()
        assertEquals(selected.positions, cancelled.positions)
        assertEquals(selected.player, cancelled.player)
        assertEquals(0, cancelled.moves)
        val advanced = held.place(1)
        val restored = advanced.undo()
        assertEquals(selected.positions, restored.positions)
        assertEquals(1, restored.player)
        assertEquals(0, restored.moves)
    }

    @Test fun solverFindsOnlyLegalMovesAndDoesNotMutateTheBoard() {
        val initial = BridgeState(line())
        val solution = BridgeSolver.solve(initial)!!
        assertEquals(4, solution.size)
        var state = initial
        solution.forEach { move ->
            assertTrue(state.canReach(move.anchor))
            state = state.moveLight(move.anchor).pick(move.bridge, move.anchor)
            assertTrue(move.field in state.landingFields)
            state = state.place(move.field)
        }
        assertTrue(state.complete)
        assertEquals(3, state.buds())
        assertEquals(listOf(0), initial.positions)
        assertEquals(0, initial.moves)
        assertEquals(0, initial.player)
    }

    @Test fun hintSearchAlsoHandlesAnAlreadyLiftedBridge() {
        var state = BridgeState(line()).moveLight(1).pick(0)
        val plan = BridgeSolver.solve(state)!!
        plan.forEach { move ->
            if (state.held == null) { state = state.moveLight(move.anchor).pick(move.bridge, move.anchor) }
            state = state.place(move.field)
        }
        assertTrue(state.complete)
        assertEquals(4, state.moves)
    }

    @Test fun theThirtyThirdStoneDoesNotAliasTheFirstStone() {
        val level = BridgeLevel(5, "", "", (0..32).map { BridgeNode(it, it, 0, it == 0) },
            listOf(BridgeField(0, 31, 32, 1)), listOf(LightBridge(0, 1, 0)), 31, setOf(0), 1, emptyList())
        val state = BridgeState(level)
        assertTrue(state.canReach(32))
        assertFalse(state.canReach(0))
    }

    @Test fun completionStopsFurtherMovesAndHintsOnlyAffectOptionalStars() {
        var state = BridgeState(line())
        BridgeSolver.solve(state)!!.forEach { move ->
            state = state.moveLight(move.anchor).pick(move.bridge, move.anchor).place(move.field)
        }
        assertSame(state, state.pick(0))
        assertSame(state, state.moveLight(4))
        assertEquals(3, state.buds())
        val hinted = state.useHint()
        assertEquals(state.positions, hinted.positions)
        assertEquals(state.moves, hinted.moves)
        assertEquals(2, hinted.buds())
    }
}
