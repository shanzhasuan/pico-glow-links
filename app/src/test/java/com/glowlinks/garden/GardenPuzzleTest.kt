package com.glowlinks.garden

import com.glowlinks.garden.game.*
import org.junit.Assert.*
import org.junit.Test

class GardenPuzzleTest {
    private fun straightGarden(): GardenLevel {
        val empty = GardenTile(TileKind.EMPTY, 0, true, 0, 0)
        return GardenLevel(1, "First light", 3, "Turn the middle node", 1,
            listOf(empty, empty, empty,
                GardenTile(TileKind.SOURCE, 1, true, 1, 1),
                GardenTile(TileKind.RELAY, 5, false, 0, 1),
                GardenTile(TileKind.FLOWER, 1, true, 3, 3),
                empty, empty, empty))
    }

    @Test fun unmatchedPortsDoNotConductAndOneTurnLightsTheFlower() {
        val initial = GardenState(straightGarden())
        assertEquals(setOf(3), initial.energized)
        assertFalse(initial.complete)
        val solved = initial.rotate(4)
        assertEquals(setOf(3, 4, 5), solved.energized)
        assertTrue(solved.complete)
        assertEquals(1, solved.moves)
        assertEquals(3, solved.buds())
    }

    @Test fun fixedCellsAndInvalidTargetsDoNotConsumeMoves() {
        val state = GardenState(straightGarden())
        assertSame(state, state.rotate(3))
        assertSame(state, state.rotate(5))
        assertSame(state, state.rotate(0))
        assertSame(state, state.rotate(-1))
        assertSame(state, state.rotate(9))
    }

    @Test fun undoRestoresConnectivityAndMoveCount() {
        val initial = GardenState(straightGarden())
        val undone = initial.rotate(4).undo()
        assertEquals(initial.rotations, undone.rotations)
        assertEquals(0, undone.moves)
        assertEquals(initial.energized, undone.energized)
        assertFalse(undone.complete)
        assertFalse(undone.canUndo)
        assertSame(undone, undone.undo())
    }

    @Test fun rotationWrapsAndResetClearsHistory() {
        val initial = GardenState(straightGarden())
        var state = initial
        repeat(4) { state = state.rotate(4) }
        assertEquals(initial.rotations, state.rotations)
        assertEquals(4, state.moves)
        val reset = state.reset()
        assertEquals(initial.rotations, reset.rotations)
        assertEquals(0, reset.moves)
        assertFalse(reset.canUndo)
    }

    @Test fun hintHighlightsWithoutMutatingOrCountingAMove() {
        val initial = GardenState(straightGarden())
        val hint = initial.hint()
        assertEquals(4, hint.hintIndex)
        assertEquals(initial.rotations, hint.rotations)
        assertEquals(0, hint.moves)
        assertEquals(1, hint.hintsUsed)
        val solved = hint.rotate(4)
        assertNull(solved.hintIndex)
        assertSame(solved, solved.hint())
    }

    @Test fun equivalentHalfTurnsAreNotOfferedAsHints() {
        val level = straightGarden()
        val solved = GardenState(level, level.tiles.mapIndexed { index, tile -> if (index == 4) 3 else tile.start })
        assertTrue(solved.complete)
        assertSame(solved, solved.hint())
    }

    @Test fun energyNeverWrapsFromOneRowIntoAnother() {
        val empty = GardenTile(TileKind.EMPTY, 0, true, 0, 0)
        val level = GardenLevel(2, "Edges", 3, "", 0,
            listOf(empty, empty, GardenTile(TileKind.SOURCE, 1, true, 1, 1),
                GardenTile(TileKind.FLOWER, 1, true, 3, 3), empty, empty, empty, empty, empty))
        val state = GardenState(level)
        assertEquals(setOf(2), state.energized)
        assertFalse(state.complete)
    }
}
