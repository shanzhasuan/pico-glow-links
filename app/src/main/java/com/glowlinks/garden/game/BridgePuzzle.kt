package com.glowlinks.garden.game

import java.util.ArrayDeque

/** Fixed stones and movable fixed-length bridges, adapted from Nodulus's plank rules. */
data class BridgeNode(val id: Int, val x: Int, val y: Int, val goal: Boolean = false)
data class BridgeField(val id: Int, val a: Int, val b: Int, val length: Int, val conflicts: Set<Int> = emptySet()) {
    val ends: Long = 1L.shl(a).or(1L.shl(b))
}
data class LightBridge(val id: Int, val length: Int, val initialField: Int)
data class BridgeMove(val bridge: Int, val anchor: Int, val field: Int)
data class BridgeLevel(val id: Int, val name: String, val instruction: String,
    val nodes: List<BridgeNode>, val fields: List<BridgeField>, val bridges: List<LightBridge>,
    val startNode: Int, val goalNodes: Set<Int>, val referenceMoves: Int, val solution: List<BridgeMove>) {
    init {
        require(nodes.size in 1..63 && nodes.map { it.id } == nodes.indices.toList())
        require(startNode in nodes.indices && goalNodes.isNotEmpty() && goalNodes.all { it in nodes.indices })
        require(fields.map { it.id } == fields.indices.toList())
        fields.forEach { field ->
            require(field.a in nodes.indices && field.b in nodes.indices && field.a != field.b)
            val a = nodes[field.a]; val b = nodes[field.b]
            require(a.x == b.x || a.y == b.y)
            require(field.length == kotlin.math.abs(a.x - b.x) + kotlin.math.abs(a.y - b.y))
            require(field.conflicts.all { it in fields.indices && it != field.id })
        }
        require(bridges.map { it.id } == bridges.indices.toList())
        bridges.forEach { require(it.initialField in fields.indices && fields[it.initialField].length == it.length) }
    }
    val flowerIndices: List<Int> = goalNodes.toList()
    fun reachableMask(positions: List<Int>, player: Int): Long {
        var result = 1L.shl(player)
        do {
            val previous = result
            positions.forEach { index ->
                if (index >= 0 && result.and(fields[index].ends) != 0L) {
                    result = result.or(fields[index].ends)
                }
            }
        } while (previous != result)
        return result
    }
    fun validFields(positions: List<Int>, player: Int, bridge: Int): List<Int> {
        val occupied = positions.filter { it >= 0 }.toSet()
        val reachable = reachableMask(positions, player)
        return fields.filter { field ->
            field.length == bridges[bridge].length && field.id !in occupied &&
                field.conflicts.none { it in occupied } && field.ends.and(reachable) != 0L
        }.map { it.id }
    }
}

data class BridgeSnapshot(val positions: List<Int>, val player: Int, val moves: Int)

class BridgeState(val level: BridgeLevel,
    val positions: List<Int> = level.bridges.map { it.initialField },
    val player: Int = level.startNode, val moves: Int = 0, val hintsUsed: Int = 0,
    val held: Int? = null, val pickupOrigin: BridgeSnapshot? = null,
    val history: List<BridgeSnapshot> = emptyList()) {
    init {
        require(positions.size == level.bridges.size && player in level.nodes.indices && moves >= 0 && hintsUsed >= 0)
        require(held == null || held in level.bridges.indices)
        positions.forEachIndexed { index, field ->
            if (index == held) {
                require(field == -1 && pickupOrigin != null)
            } else {
                require(field in level.fields.indices && level.fields[field].length == level.bridges[index].length)
            }
        }
        val occupied = positions.filter { it >= 0 }
        require(occupied.distinct().size == occupied.size)
        occupied.forEach { field -> require(level.fields[field].conflicts.none { it in occupied }) }
    }
    val reachableMask: Long by lazy { level.reachableMask(positions, player) }
    val reachable: Set<Int> by lazy { level.nodes.map { it.id }.filter { canReach(it) }.toSet() }
    val flowersLit: Int by lazy { level.goalNodes.count { canReach(it) } }
    val complete: Boolean get() = flowersLit == level.goalNodes.size
    val canUndo: Boolean get() = held != null || history.isNotEmpty()
    val landingFields: List<Int> by lazy { if (held == null) emptyList() else level.validFields(positions, player, held) }
    fun canReach(node: Int): Boolean = node in level.nodes.indices && reachableMask.and(1L.shl(node)) != 0L
    fun canPick(bridge: Int): Boolean = !complete && held == null && bridge in positions.indices &&
        positions[bridge] >= 0 && level.fields[positions[bridge]].ends.and(reachableMask) != 0L

    private fun copy(positions: List<Int> = this.positions, player: Int = this.player,
        moves: Int = this.moves, hintsUsed: Int = this.hintsUsed, held: Int? = this.held,
        pickupOrigin: BridgeSnapshot? = this.pickupOrigin, history: List<BridgeSnapshot> = this.history): BridgeState =
        BridgeState(level, positions, player, moves, hintsUsed, held, pickupOrigin, history)

    fun moveLight(node: Int): BridgeState {
        if (!canReach(node) || complete || node == player) { return this }
        return copy(player = node)
    }
    fun pathTo(node: Int): List<Int> {
        if (!canReach(node)) { return emptyList() }
        val previous = IntArray(level.nodes.size) { -1 }
        val queue = ArrayDeque<Int>(); queue.add(player); previous[player] = player
        while (queue.isNotEmpty() && previous[node] == -1) {
            val current = queue.removeFirst()
            positions.filter { it >= 0 }.forEach { index ->
                val field = level.fields[index]
                val next = if (field.a == current) field.b else if (field.b == current) field.a else -1
                if (next >= 0 && previous[next] == -1) { previous[next] = current; queue.add(next) }
            }
        }
        val path: MutableList<Int> = mutableListOf()
        var cursor = node
        while (cursor != player) { path.add(cursor); cursor = previous[cursor] }
        path.add(player)
        return path.reversed()
    }
    fun pick(bridge: Int, requestedAnchor: Int? = null): BridgeState {
        if (!canPick(bridge)) { return this }
        val field = level.fields[positions[bridge]]
        val ends = listOf(field.a, field.b)
        val anchor = if (requestedAnchor in ends && requestedAnchor != null) requestedAnchor
            else if (player in ends) player else ends.minBy { pathTo(it).size }
        val updated = positions.toMutableList(); updated[bridge] = -1
        return copy(positions = updated, player = anchor, held = bridge,
            pickupOrigin = BridgeSnapshot(positions, player, moves))
    }
    fun place(fieldId: Int): BridgeState {
        val bridge = held ?: return this
        if (fieldId !in landingFields) { return this }
        val field = level.fields[fieldId]
        val nextPlayer = if (!canReach(field.a)) field.a else if (!canReach(field.b)) field.b else field.a
        val updated = positions.toMutableList(); updated[bridge] = fieldId
        return copy(positions = updated, player = nextPlayer, moves = moves + 1, held = null,
            pickupOrigin = null, history = history + listOf(pickupOrigin!!))
    }
    fun cancelPickup(): BridgeState {
        val origin = pickupOrigin ?: return this
        return copy(positions = origin.positions, player = origin.player, moves = origin.moves,
            held = null, pickupOrigin = null)
    }
    fun undo(): BridgeState {
        if (held != null) { return cancelPickup() }
        if (history.isEmpty()) { return this }
        val previous = history.last()
        return copy(positions = previous.positions, player = previous.player, moves = previous.moves,
            history = history.dropLast(1))
    }
    fun reset(): BridgeState = BridgeState(level)
    fun useHint(): BridgeState = copy(hintsUsed = hintsUsed + 1)
    fun stableSnapshot(): BridgeSnapshot = pickupOrigin ?: BridgeSnapshot(positions, player, moves)
    fun buds(): Int {
        if (!complete) { return 0 }
        return if (moves <= level.referenceMoves && hintsUsed == 0) 3
            else if (moves <= level.referenceMoves * 2 && hintsUsed <= 2) 2 else 1
    }
    fun searchKey(): String = BridgeSolver.key(level, positions, player)
}

/** Search only legal original-rule placements; light movement inside an island is free. */
object BridgeSolver {
    private data class Search(val positions: List<Int>, val player: Int)
    private data class Previous(val parent: String?, val move: BridgeMove?)
    fun key(level: BridgeLevel, positions: List<Int>, player: Int): String {
        val ordered = level.bridges.groupBy { it.length }.toSortedMap().values.flatMap { group ->
            group.map { positions[it.id] }.sorted()
        }
        val reachable = level.reachableMask(positions, player)
        return ordered.joinToString(",") + "@" + java.lang.Long.numberOfTrailingZeros(reachable)
    }
    fun solve(state: BridgeState, maxStates: Int = 100000): List<BridgeMove>? {
        val level = state.level
        val first = key(level, state.positions, state.player)
        val queue = ArrayDeque<String>(); queue.add(first)
        val previous = mutableMapOf(first to Previous(null, null))
        val states = mutableMapOf(first to Search(state.positions, state.player))
        var count = 0
        while (queue.isNotEmpty() && count++ < maxStates) {
            val currentKey = queue.removeFirst(); val current = states.getValue(currentKey)
            val mask = level.reachableMask(current.positions, current.player)
            if (level.goalNodes.all { mask.and(1L.shl(it)) != 0L }) {
                val plan: MutableList<BridgeMove> = mutableListOf()
                var cursor = currentKey
                while (previous.getValue(cursor).parent != null) {
                    val step = previous.getValue(cursor); plan.add(step.move!!); cursor = step.parent!!
                }
                return plan.reversed()
            }
            fun offer(bridge: Int, anchor: Int, destination: Int, lifted: List<Int>) {
                val updated = lifted.toMutableList(); updated[bridge] = destination
                val root = level.fields[destination].a
                val nextKey = key(level, updated, root)
                if (nextKey !in previous) {
                    previous[nextKey] = Previous(currentKey, BridgeMove(bridge, anchor, destination))
                    states[nextKey] = Search(updated, root); queue.add(nextKey)
                }
            }
            val alreadyHeld = current.positions.indexOf(-1)
            if (alreadyHeld >= 0) {
                level.validFields(current.positions, current.player, alreadyHeld).forEach { destination ->
                    offer(alreadyHeld, current.player, destination, current.positions)
                }
            } else {
                current.positions.forEachIndexed { bridge, oldField ->
                    val field = level.fields[oldField]
                    if (field.ends.and(mask) != 0L) {
                        val lifted = current.positions.toMutableList(); lifted[bridge] = -1
                        listOf(field.a, field.b).distinctBy { level.reachableMask(lifted, it) }.forEach { anchor ->
                            level.validFields(lifted, anchor, bridge).filter { it != oldField }.forEach { destination ->
                                offer(bridge, anchor, destination, lifted)
                            }
                        }
                    }
                }
            }
        }
        return null
    }
}
