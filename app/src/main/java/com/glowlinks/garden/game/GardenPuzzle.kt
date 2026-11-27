package com.glowlinks.garden.game

import java.util.ArrayDeque

enum class TileKind { SOURCE, FLOWER, RELAY, EMPTY, BLOCKED }

data class GardenTile(
    val kind: TileKind,
    val ports: Int,
    val fixed: Boolean,
    val start: Int,
    val solution: Int,
) {
    init {
        require(ports in 0..15 && start in 0..3 && solution in 0..3)
        require(kind !in listOf(TileKind.EMPTY, TileKind.BLOCKED) || (ports == 0 && fixed))
    }

    fun portsAt(rotation: Int): Int {
        val turn = Math.floorMod(rotation, 4)
        return ((ports shl turn) or (ports ushr (4 - turn))) and 15
    }

    val rotatable: Boolean get() = !fixed && ports != 0 && ports != 15
}

data class GardenLevel(
    val id: Int,
    val name: String,
    val size: Int,
    val instruction: String,
    val referenceMoves: Int,
    val tiles: List<GardenTile>,
) {
    init {
        require(id > 0 && size in 2..8 && tiles.size == size * size)
        require(tiles.count { it.kind == TileKind.SOURCE } == 1)
        require(tiles.any { it.kind == TileKind.FLOWER })
        require(referenceMoves >= 0)
    }

    val sourceIndex: Int get() = tiles.indexOfFirst { it.kind == TileKind.SOURCE }
    val flowerIndices: List<Int> get() = tiles.indices.filter { tiles[it].kind == TileKind.FLOWER }
}

data class BoardSnapshot(val rotations: List<Int>, val moves: Int)

/** Immutable puzzle state; rendering and controls consume the same energy graph. */
data class GardenState(
    val level: GardenLevel,
    val rotations: List<Int> = level.tiles.map { it.start },
    val moves: Int = 0,
    val history: List<BoardSnapshot> = emptyList(),
    val hintIndex: Int? = null,
    val hintsUsed: Int = 0,
) {
    init {
        require(rotations.size == level.tiles.size && rotations.all { it in 0..3 })
        require(moves >= 0 && hintsUsed >= 0)
        require(level.tiles.indices.all { !level.tiles[it].fixed || rotations[it] == level.tiles[it].start })
    }

    val energized: Set<Int> = connectedCells(level, rotations)
    val flowersLit: Int = level.flowerIndices.count { it in energized }
    val complete: Boolean = flowersLit == level.flowerIndices.size
    val canUndo: Boolean get() = history.isNotEmpty()

    fun rotate(index: Int): GardenState {
        if (index !in level.tiles.indices || !level.tiles[index].rotatable) return this
        val next = rotations.toMutableList().apply { this[index] = (this[index] + 1) % 4 }
        val hint = hintIndex?.takeUnless {
            level.tiles[it].portsAt(next[it]) == level.tiles[it].portsAt(level.tiles[it].solution)
        }
        return copy(
            rotations = next.toList(), moves = moves + 1,
            history = (history + BoardSnapshot(rotations.toList(), moves)).takeLast(200),
            hintIndex = hint,
        )
    }

    fun undo(): GardenState {
        val snapshot = history.lastOrNull() ?: return this
        return copy(rotations = snapshot.rotations, moves = snapshot.moves,
            history = history.dropLast(1), hintIndex = null)
    }

    fun reset(): GardenState = GardenState(level, hintsUsed = hintsUsed)

    fun hint(): GardenState {
        if (complete) return this
        // Compare effective ports, not raw angles: a straight tile repeats after
        // a half-turn and a cross has no meaningful rotational difference.
        val candidates = level.tiles.indices.filter {
            val tile = level.tiles[it]
            tile.rotatable && tile.portsAt(rotations[it]) != tile.portsAt(tile.solution)
        }
        val index = candidates.firstOrNull { it in energized }
            ?: candidates.firstOrNull { neighborTouchesEnergy(it) }
            ?: candidates.firstOrNull()
        return if (index == null) this else copy(hintIndex = index, hintsUsed = hintsUsed + 1)
    }

    private fun neighborTouchesEnergy(index: Int): Boolean {
        val row = index / level.size
        val col = index % level.size
        return (0 until 4).any { direction ->
            val nr = row + ROW_DELTA[direction]
            val nc = col + COL_DELTA[direction]
            nr in 0 until level.size && nc in 0 until level.size && nr * level.size + nc in energized
        }
    }

    fun buds(): Int = when {
        !complete -> 0
        moves <= level.referenceMoves -> 3
        moves <= level.referenceMoves * 2 + 2 -> 2
        else -> 1
    }

    companion object {
        private val ROW_DELTA = intArrayOf(-1, 0, 1, 0)
        private val COL_DELTA = intArrayOf(0, 1, 0, -1)

        fun connectedCells(level: GardenLevel, rotations: List<Int>): Set<Int> {
            val reached = linkedSetOf(level.sourceIndex)
            val queue = ArrayDeque<Int>().apply { add(level.sourceIndex) }
            while (queue.isNotEmpty()) {
                val index = queue.removeFirst()
                val row = index / level.size
                val col = index % level.size
                val ports = level.tiles[index].portsAt(rotations[index])
                for (direction in 0 until 4) {
                    val nr = row + ROW_DELTA[direction]
                    val nc = col + COL_DELTA[direction]
                    if (nr !in 0 until level.size || nc !in 0 until level.size) continue
                    val neighbor = nr * level.size + nc
                    val opposite = (direction + 2) % 4
                    if (ports and (1 shl direction) != 0 &&
                        level.tiles[neighbor].portsAt(rotations[neighbor]) and (1 shl opposite) != 0 &&
                        reached.add(neighbor)) queue.add(neighbor)
                }
            }
            return reached.toSet()
        }
    }
}
