package com.glowlinks.garden.game

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*
import org.json.JSONObject

enum class GardenPage { PLAY, GARDENS }

class GardenController(context: Context) {
    // The port-puzzle prototype's preferences remain intact in its original namespace.
    private val preferences = context.getSharedPreferences("glow_links_bridge_progress_v2", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val levels: List<BridgeLevel> = loadLevels(context)
    var state by mutableStateOf(restoreState())
        private set
    var page by mutableStateOf(GardenPage.PLAY)
        private set
    var completed by mutableStateOf(readCompleted())
        private set
    var notice by mutableStateOf("")
        private set
    var ready by mutableStateOf(false)
        private set
    var hintMove: BridgeMove? by mutableStateOf(null)
        private set
    var thinking by mutableStateOf(false)
        private set

    fun sceneReady() {
        ready = true
        Log.i(TAG, "scene ready level=" + state.level.id + " mode=light_bridges source=PICO_Spatial_SDK")
    }
    fun moveLight(index: Int) {
        if (!state.canReach(index)) { notice = "That stone is not connected to the light yet."; return }
        notice = if (state.held == null) "Light moved. Lift a glowing bridge handle."
            else "Carry the bridge to one of the green landing guides."
        update(state.moveLight(index), "move_light", index)
    }
    fun pickBridge(index: Int) {
        if (state.held != null) { notice = "Land the lifted bridge, or choose Put back."; return }
        if (!state.canPick(index)) { notice = "Bring light to this bridge before lifting it."; return }
        val field = state.level.fields[state.positions[index]]
        val tutorialAnchor = if (state.level.id == 1 && state.moves == 0 && state.player == state.level.startNode)
            listOf(field.a,field.b).maxBy { state.level.nodes[it].x } else state.player
        val next = state.pick(index,tutorialAnchor)
        if (hintMove?.bridge != index || hintMove?.anchor != next.player) { hintMove = null }
        notice = "Bridge lifted. Drag it onto a green guide, or tap a green guide to land."
        update(next, "pickup", index)
    }
    fun placeBridge(field: Int) {
        if (state.held == null) { notice = "Lift a glowing bridge handle first."; return }
        if (field !in state.landingFields) { notice = "This gap does not fit. Choose a green landing guide."; return }
        hintMove = null
        notice = "Bridge landed. The light can reach new stones."
        update(state.place(field), "place", field)
    }
    fun cancelPickup() {
        if (state.held == null) { return }
        hintMove = null; notice = "Bridge put back."
        update(state.cancelPickup(), "cancel_pickup")
    }
    fun undo() {
        if (!state.canUndo) { return }
        hintMove = null; notice = "Last bridge move undone."
        update(state.undo(), "undo")
    }
    fun reset() {
        hintMove = null; notice = "A fresh start. Move the light, then carry the bridges."
        update(state.reset(), "reset")
    }
    fun hint() {
        if (state.complete || thinking) { return }
        val source = state
        thinking = true; notice = "Looking for a helpful bridge move..."
        scope.launch {
            val plan = withContext(Dispatchers.Default) { BridgeSolver.solve(source) }
            thinking = false
            if (state.level.id != source.level.id || state.searchKey() != source.searchKey()) {
                notice = "The garden changed. Ask for a new hint."; return@launch
            }
            val step = plan?.firstOrNull()
            if (step == null) { notice = "Put the bridge back or undo, then try a new path."; return@launch }
            hintMove = step
            state = state.useHint()
            val originalField = state.held?.let { state.pickupOrigin?.positions?.get(it) }
            notice = if (state.held != null && step.field == originalField)
                "Choose Put back, then lift from the other glowing hinge."
                else if (state.held == null)
                "Move the light to the amber stone, then lift the amber bridge."
                else "Land the bridge on the amber guide."
            persist()
            Log.i(TAG, "hint bridge=" + step.bridge + " anchor=" + step.anchor + " field=" + step.field)
        }
    }
    fun showGardens() { page = GardenPage.GARDENS }
    fun returnToGarden() { page = GardenPage.PLAY }
    fun selectGarden(index: Int) {
        if (index !in levels.indices) { return }
        state = BridgeState(levels[index]); hintMove = null; notice = ""; page = GardenPage.PLAY; ready = false
        persist()
        Log.i(TAG, "garden selected level=" + state.level.id + " mode=light_bridges")
    }
    fun nextGarden() {
        val index = levels.indexOfFirst { it.id == state.level.id }
        if (index + 1 < levels.size) { selectGarden(index + 1) } else { showGardens() }
    }
    fun bestBuds(id: Int): Int = preferences.getInt("buds." + id, 0)
    fun close() { scope.cancel() }

    private fun update(next: BridgeState, action: String, item: Int? = null) {
        val wasComplete = state.complete
        state = next
        if (next.complete) {
            completed = completed + next.level.id
            preferences.edit().putInt("moves." + next.level.id,
                minOf(preferences.getInt("moves." + next.level.id, Int.MAX_VALUE), next.moves))
                .putInt("buds." + next.level.id, maxOf(bestBuds(next.level.id), next.buds())).apply()
            if (!wasComplete) { Log.i(TAG, "garden complete level=" + next.level.id + " moves=" + next.moves) }
        }
        persist()
        Log.i(TAG, "action=" + action + " item=" + item + " level=" + next.level.id +
            " moves=" + next.moves + " held=" + next.held + " lit=" + next.reachable.size + " complete=" + next.complete)
    }
    private fun persist() {
        // A process interruption while carrying restores the complete pre-pickup board.
        val stable = state.stableSnapshot()
        preferences.edit().putInt("current", state.level.id)
            .putString("positions", stable.positions.joinToString(","))
            .putInt("player", stable.player).putInt("current_moves", stable.moves)
            .putInt("current_hints", state.hintsUsed)
            .putString("completed", completed.sorted().joinToString(",")).apply()
    }
    private fun readCompleted(): Set<Int> = preferences.getString("completed", "").orEmpty()
        .split(",").mapNotNull { it.toIntOrNull() }.filter { id -> levels.any { it.id == id } }.toSet()
    private fun restoreState(): BridgeState {
        val level = levels.firstOrNull { it.id == preferences.getInt("current", 1) } ?: levels.first()
        val saved = preferences.getString("positions", "").orEmpty().split(",").mapNotNull { it.toIntOrNull() }
        return runCatching {
            BridgeState(level, saved, preferences.getInt("player", level.startNode),
                preferences.getInt("current_moves", 0), preferences.getInt("current_hints", 0))
        }.getOrElse { BridgeState(level) }
    }
    companion object {
        const val TAG = "GlowLinks"
        fun loadLevels(context: Context): List<BridgeLevel> {
            val root = context.assets.open("gardens.json").bufferedReader().use { JSONObject(it.readText()) }
            require(root.getInt("schemaVersion") == 2 && root.getString("rules") == "light-bridges")
            val array = root.getJSONArray("levels")
            val loaded = (0 until array.length()).map { i ->
                val source = array.getJSONObject(i)
                val nodeArray = source.getJSONArray("nodes")
                val fieldArray = source.getJSONArray("fields")
                val bridgeArray = source.getJSONArray("bridges")
                val goals = source.getJSONArray("goalNodes")
                val plan = source.getJSONArray("solution")
                BridgeLevel(source.getInt("id"), source.getString("name"), source.getString("instruction"),
                    (0 until nodeArray.length()).map { n -> val node = nodeArray.getJSONObject(n)
                        BridgeNode(node.getInt("id"), node.getInt("x"), node.getInt("y"), node.getBoolean("goal")) },
                    (0 until fieldArray.length()).map { f -> val field = fieldArray.getJSONObject(f)
                        val conflicts = field.getJSONArray("conflicts")
                        BridgeField(field.getInt("id"), field.getInt("a"), field.getInt("b"), field.getInt("length"),
                            (0 until conflicts.length()).map { conflicts.getInt(it) }.toSet()) },
                    (0 until bridgeArray.length()).map { b -> val bridge = bridgeArray.getJSONObject(b)
                        LightBridge(bridge.getInt("id"), bridge.getInt("length"), bridge.getInt("initialField")) },
                    source.getInt("startNode"), (0 until goals.length()).map { goals.getInt(it) }.toSet(),
                    source.getInt("referenceMoves"),
                    (0 until plan.length()).map { m -> val move = plan.getJSONObject(m)
                        BridgeMove(move.getInt("bridge"), move.getInt("anchor"), move.getInt("field")) })
            }
            require(loaded.size == 20)
            loaded.forEach { level ->
                var witness = BridgeState(level)
                require(!witness.complete)
                level.solution.forEach { move ->
                    require(witness.canReach(move.anchor))
                    witness = witness.moveLight(move.anchor).pick(move.bridge, move.anchor)
                    require(move.field in witness.landingFields)
                    witness = witness.place(move.field)
                }
                require(witness.complete && witness.moves == level.referenceMoves)
            }
            return loaded
        }
    }
}

