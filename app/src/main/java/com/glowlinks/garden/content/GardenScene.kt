package com.glowlinks.garden.content

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import com.glowlinks.garden.game.*
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.setAccessibilityActions
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import org.json.JSONObject
import kotlin.math.*

private class NodeVisual(val owner: Entity, val cap: Entity, val halo: Entity, val flower: Entity?)
private class BridgeVisual(val owner: Entity, val bar: Entity, val strip: Entity, val bead: Entity, val stem: Entity)
private class SlotVisual(val owner: Entity, val guide: Entity, val bead: Entity)
private class GardenSceneState {
    var owner: Entity? = null
    var root: Entity? = null
    var board: Entity? = null
    var bundle: AssetBundle? = null
    var content: SpatialViewContent? = null
    var resources: GardenResources? = null
    var nodes: List<NodeVisual> = emptyList()
    var bridges: List<BridgeVisual> = emptyList()
    var slots: List<SlotVisual> = emptyList()
    var points: List<Vector3> = emptyList()
    var firefly: Entity? = null
    var levelId = -1
    var pitch = 0.1f
    var radius = 0.03f
    var fitKey: Triple<IntSize, IntSize, Int>? = null
    var authoredEnvironment = false
    var dragBridge: Int? = null
    var dragPosition: Vector3? by mutableStateOf(null)
    var dragPicked = false
    var lastDragEnded = 0L
    var renderedState: BridgeState? = null
    var renderedHint: BridgeMove? = null
    var renderedDrag: Vector3? = null
    var renderedBloom = Float.NaN
    var gripHeights: List<Float> = emptyList()
}
private class GardenResources {
    val cylinder = MeshResource.createCylinder(height = 1f, radius = 1f).apply { toGlobal() }
    val sphere = MeshResource.createSphere(radius = 1f).apply { toGlobal() }
    val box = MeshResource.createBox(size = Vector3(1f), cornerRadius = 0.06f).apply { toGlobal() }
    val bronze = material(Color4(0.43f,0.32f,0.16f,1f),0.45f,0.6f)
    val plank = material(Color4(0.56f,0.40f,0.20f,1f),0.3f,0.7f)
    val stone = material(Color4(0.36f,0.32f,0.25f,1f),0f,0.95f)
    val clay = material(Color4(0.56f,0.27f,0.15f,1f),0f,0.82f)
    val soil = material(Color4(0.19f,0.16f,0.12f,1f),0f,1f)
    val leaf = material(Color4(0.17f,0.39f,0.16f,1f),0f,0.8f)
    val petals = material(Color4(0.96f,0.91f,0.76f,1f),0f,0.65f)
    val center = material(Color4(0.91f,0.59f,0.16f,1f),0f,0.7f)
    val dark = unlit(Color4(0.22f,0.28f,0.23f,1f))
    val light = unlit(Color4(0.66f,1f,0.73f,1f))
    val seed = unlit(Color4(1f,0.93f,0.52f,1f))
    val hint = unlit(Color4(1f,0.76f,0.19f,1f))
    val landing = unlit(Color4(0.37f,0.93f,0.87f,1f))
    val physics = PhysicsMaterialResource().apply { toGlobal() }
    private val shapes: MutableMap<Float,ShapeResource> = mutableMapOf()
    fun shape(radius: Float): ShapeResource = shapes.getOrPut(radius) {
        ShapeResource.createSphere(radius = radius).apply { toGlobal() }
    }
    private fun unlit(color: Color4): UnlitMaterial = UnlitMaterial.create().apply { setBaseColor(color); toGlobal() }
    private fun material(color: Color4, metal: Float, roughness: Float): PhysicallyBasedMaterial =
        PhysicallyBasedMaterial.create().apply { setBaseColor(color); setMetallic(metal); setRoughness(roughness); toGlobal() }
    fun close() {
        listOf(cylinder,sphere,box,bronze,plank,stone,clay,soil,leaf,petals,center,dark,light,seed,hint,landing,physics)
            .forEach { it.close() }
        shapes.values.forEach { it.close() }; shapes.clear()
    }
}
@Composable
fun GardenScene(controller: GardenController, windowSize: IntSize, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scene = remember { GardenSceneState() }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    val bloom by animateFloatAsState(if (controller.state.complete) 1f else 0f, tween(650), label = "garden-bloom")
    SpatialView(
        modifier = modifier.onSizeChanged { viewSize = it }
            .pointerInput(controller) {
                detectSpatialTapGesture(context, TargetEntity.any {
                    it.getName().startsWith("GlowNode") || it.getName().startsWith("GlowBridge") || it.getName().startsWith("GlowSlot")
                }) { event ->
                    if (SystemClock.uptimeMillis() - scene.lastDragEnded >= 250 && scene.levelId == controller.state.level.id) {
                        val target = event.targetEntity
                        val name = target?.getName().orEmpty()
                        if (name.startsWith("GlowNode") && scene.nodes.any { it.owner.id == target?.id }) {
                            name.removePrefix("GlowNode").toIntOrNull()?.let(controller::moveLight)
                        } else if (name.startsWith("GlowBridge") && scene.bridges.any { it.owner.id == target?.id }) {
                            name.removePrefix("GlowBridge").toIntOrNull()?.let(controller::pickBridge)
                        } else if (name.startsWith("GlowSlot") && scene.slots.any { it.owner.id == target?.id }) {
                            name.removePrefix("GlowSlot").toIntOrNull()?.let(controller::placeBridge)
                        }
                    }
                }
            }
            .pointerInput(controller) {
                detectSpatialDragGesture(context, TargetEntity.any { it.getName().startsWith("GlowBridge") },
                    onDragEnd = {
                        val dragged = scene.dragBridge
                        val location = scene.dragPosition
                        if (dragged != null && location != null && controller.state.held == dragged) {
                            val field = nearestLanding(scene, controller.state, location)
                            val origin = controller.state.pickupOrigin?.positions?.get(dragged)
                            if (field != null && field != origin) { controller.placeBridge(field) }
                            Log.i(GardenController.TAG,"drag released bridge=" + dragged + " at=" + location +
                                " candidate=" + field + " held=" + controller.state.held)
                        }
                        if (dragged != null) { scene.lastDragEnded = SystemClock.uptimeMillis() }
                        scene.dragBridge = null; scene.dragPosition = null
                    },
                    onDragCancel = {
                        if (scene.dragBridge != null) {
                            Log.i(GardenController.TAG,"drag cancelled; bridge stays lifted id=" + scene.dragBridge)
                        }
                        if (scene.dragBridge != null) { scene.lastDragEnded = SystemClock.uptimeMillis() }
                        scene.dragBridge = null; scene.dragPosition = null
                    }
                ) { event ->
                    val index = event.targetEntity?.getName()?.removePrefix("GlowBridge")?.toIntOrNull()
                    if (index != null && index in scene.bridges.indices && scene.levelId == controller.state.level.id &&
                        scene.bridges[index].owner.id == event.targetEntity?.id) {
                        if (scene.dragBridge == null) {
                            scene.dragPicked = controller.state.held == null
                            if (scene.dragPicked) { controller.pickBridge(index) }
                            if (controller.state.held == index) {
                                scene.dragBridge = index
                                val start = scene.bridges[index].owner.components.get<TransformComponent>()!!.position
                                scene.dragPosition = start + Vector3(0f,if (scene.dragPicked) 0.04f else 0f,0f)
                                Log.i(GardenController.TAG,"drag started bridge=" + index + " at=" + scene.dragPosition)
                            }
                        }
                        val content = scene.content; val board = scene.board; val owner = scene.owner
                        if (scene.dragBridge == index && content != null && board != null && owner != null) {
                            val pixels = Vector3(event.dragAmount.x,event.dragAmount.y,event.dragAmount.z)
                            val zero = content.convertPosition(Vector3.ZERO,ViewCoordinateSpace.Local,content.localSpatialCoordinateSpace)
                            val shifted = content.convertPosition(pixels,ViewCoordinateSpace.Local,content.localSpatialCoordinateSpace)
                            val delta = board.convertPositionFrom(shifted,owner) - board.convertPositionFrom(zero,owner)
                            val next = (scene.dragPosition ?: Vector3.ZERO) + delta
                            scene.dragPosition = Vector3(next.x.coerceIn(-0.28f,0.28f),
                                next.y.coerceIn(0.19f,0.55f),next.z.coerceIn(-0.20f,0.20f))
                        }
                    }
                }
            },
        initial = { content, _ ->
            val owner = Entity(); owner.setName("placementOwner")
            val root = Entity(); root.setName("fittedSceneRoot")
            val board = Entity(); board.setName("puzzleBoard")
            content.addEntity(owner); owner.addChild(root); root.addChild(board)
            scene.owner = owner; scene.root = root; scene.board = board; scene.content = content
            val resources = GardenResources(); scene.resources = resources
            root.components.get<TransformComponent>()!!.eulerAngles = EulerAngles(0f,0f,0f)
            scene.authoredEnvironment = loadEnvironment(context,root,resources,scene)
            if (!scene.authoredEnvironment) {
                addLight(root,Color4(1f,0.94f,0.82f,1f),900f,EulerAngles(-55f,-30f,0f))
                addLight(root,Color4(0.85f,0.92f,1f,1f),160f,EulerAngles(-35f,130f,0f))
            }
            rebuildBoard(content,scene,controller)
            renderPuzzle(scene,controller,bloom)
        },
        update = { content, _ ->
            if (scene.levelId != controller.state.level.id) { rebuildBoard(content,scene,controller) }
            renderPuzzle(scene,controller,bloom)
            fitScene(content,scene,windowSize,viewSize,controller)
        }
    )
    DisposableEffect(Unit) {
        onDispose {
            scene.owner?.destroy(true); scene.resources?.close(); scene.bundle?.close()
            scene.owner = null; scene.root = null; scene.board = null; scene.bundle = null; scene.content = null
            scene.nodes = emptyList(); scene.bridges = emptyList(); scene.slots = emptyList(); scene.resources = null
        }
    }
}
private suspend fun loadEnvironment(context: Context, root: Entity, resources: GardenResources, scene: GardenSceneState): Boolean {
    if ("garden-runtime.json" in context.assets.list("").orEmpty()) {
        val spec = context.assets.open("garden-runtime.json").bufferedReader().use { JSONObject(it.readText()) }
        val bundle = AssetBundle.load("asset://" + spec.getString("bundleFile"))
        try {
            val environment = Entity.loadSuspend(modelName = spec.getString("runtimeSceneKey"),bundle = bundle)
            correctStoneInset(environment,spec,resources.stone)
            environment.setName("authoredGarden"); root.addChild(environment); scene.bundle = bundle
            Log.i(GardenController.TAG,"authored environment loaded key=" + spec.getString("runtimeSceneKey"))
        } catch (failure: Throwable) { bundle.close(); throw failure }
        return true
    }
    root.addChild(visual(resources.box,resources.stone,Vector3(0f,0.025f,0f),Vector3(0.72f,0.06f,0.58f)))
    return false
}
private fun correctStoneInset(loaded: Entity, spec: JSONObject, stone: Material) {
    if (!spec.optBoolean("correctStoneMaterial",false)) { return }
    val roots = spec.getJSONArray("topLevelNames")
    val expected = (0 until roots.length()).map { roots.getString(it) }
    val children = loaded.getChildren()
    if (children.size != 1) { Log.w(GardenController.TAG,"stone scope unresolved: outer child count=" + children.size); return }
    var target = children.single()
    if (target.getChildren().map { it.getName() }.sorted() != expected.sorted()) {
        Log.w(GardenController.TAG,"stone scope unresolved: top-level structure mismatch"); return
    }
    val scope = spec.getString("manifestScopePath")
    val path = spec.getString("stoneInsetPath")
    if (!path.startsWith(scope + "/")) { Log.w(GardenController.TAG,"stone path outside verified scope"); return }
    for (segment in path.removePrefix(scope + "/").split("/")) {
        val matches = target.getChildren().filter { it.getName() == segment }
        if (matches.size != 1) { Log.w(GardenController.TAG,"stone path unresolved segment=" + segment); return }
        target = matches.single()
    }
    val model = target.components.get<ModelComponent>()
    if (model == null || model.materials.size == 0) { Log.w(GardenController.TAG,"stone mesh material unavailable"); return }
    for (index in 0 until model.materials.size) { model.materials[index] = stone }
    Log.i(GardenController.TAG,"stone material corrected using verified mesh path; slots=" + model.materials.size)
}
private fun addLight(root: Entity,color: Color4,intensity: Float,angles: EulerAngles) {
    val owner = Entity(); owner.components.set(DirectionalLightComponent(color,intensity,false))
    owner.components.get<TransformComponent>()!!.eulerAngles = angles; root.addChild(owner)
}
private fun visual(mesh: MeshResource,material: Material,position: Vector3,scale: Vector3,
    angles: EulerAngles = EulerAngles(0f,0f,0f)): Entity {
    val owner = Entity(); owner.components.set(ModelComponent(mesh,material))
    owner.components.get<TransformComponent>()!!.apply { this.position = position; scaleVector = scale; eulerAngles = angles }
    return owner
}
private fun rebuildBoard(content: SpatialViewContent,scene: GardenSceneState,controller: GardenController) {
    val board = scene.board ?: return
    val resources = scene.resources ?: return
    board.getChildren().forEach { it.destroy(true) }
    val level = controller.state.level
    val minX = level.nodes.minOf { it.x }; val maxX = level.nodes.maxOf { it.x }
    val minY = level.nodes.minOf { it.y }; val maxY = level.nodes.maxOf { it.y }
    val width = maxX - minX; val height = maxY - minY
    scene.pitch = minOf(if (width > 0) 0.52f / width else 0.14f,
        if (height > 0) 0.40f / height else 0.14f,0.14f)
    scene.radius = min(0.030f,scene.pitch * 0.36f)
    scene.points = level.nodes.map { Vector3((it.x-(minX+maxX)/2f)*scene.pitch,0.0675f,
        -(it.y-(minY+maxY)/2f)*scene.pitch) }
    scene.nodes = level.nodes.map { createNode(content,board,resources,scene,it,controller) }
    scene.bridges = level.bridges.map { createBridge(content,board,resources,scene,it.id,controller) }
    scene.slots = level.fields.map { createSlot(content,board,resources,scene,it.id,controller) }
    val firefly = visual(resources.sphere,resources.seed,Vector3.ZERO,Vector3(0.012f))
    board.addChild(firefly); scene.firefly = firefly
    scene.levelId = level.id; scene.fitKey = null; scene.dragBridge = null; scene.dragPosition = null
    scene.renderedState = null; scene.renderedHint = null; scene.renderedDrag = null; scene.renderedBloom = Float.NaN
    Log.i(GardenController.TAG,"bridge board built level=" + level.id + " stones=" + level.nodes.size +
        " bridges=" + level.bridges.size + " fields=" + level.fields.size)
}
private fun createNode(content: SpatialViewContent,board: Entity,r: GardenResources,
    scene: GardenSceneState,node: BridgeNode,controller: GardenController): NodeVisual {
    val index = node.id; val owner = Entity(); owner.setName("GlowNode" + index)
    owner.components.get<TransformComponent>()!!.position = scene.points[index]
    owner.components.set(CollisionComponent(collisionShape = listOf(r.shape(scene.radius*1.2f)),physicsMaterial = r.physics))
    owner.components.set(InteractableComponent()); owner.components.set(HoverEffectComponent())
    board.addChild(owner)
    owner.components.set(AccessibilityComponent(label = "Garden stone",value = "Ready").apply { isAccessibilityElement = true })
    when (index) {
            0 -> content.setAccessibilityActions(owner, "glow.node.0") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            1 -> content.setAccessibilityActions(owner, "glow.node.1") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            2 -> content.setAccessibilityActions(owner, "glow.node.2") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            3 -> content.setAccessibilityActions(owner, "glow.node.3") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            4 -> content.setAccessibilityActions(owner, "glow.node.4") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            5 -> content.setAccessibilityActions(owner, "glow.node.5") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            6 -> content.setAccessibilityActions(owner, "glow.node.6") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            7 -> content.setAccessibilityActions(owner, "glow.node.7") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            8 -> content.setAccessibilityActions(owner, "glow.node.8") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            9 -> content.setAccessibilityActions(owner, "glow.node.9") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            10 -> content.setAccessibilityActions(owner, "glow.node.10") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            11 -> content.setAccessibilityActions(owner, "glow.node.11") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            12 -> content.setAccessibilityActions(owner, "glow.node.12") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            13 -> content.setAccessibilityActions(owner, "glow.node.13") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            14 -> content.setAccessibilityActions(owner, "glow.node.14") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            15 -> content.setAccessibilityActions(owner, "glow.node.15") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            16 -> content.setAccessibilityActions(owner, "glow.node.16") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            17 -> content.setAccessibilityActions(owner, "glow.node.17") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            18 -> content.setAccessibilityActions(owner, "glow.node.18") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            19 -> content.setAccessibilityActions(owner, "glow.node.19") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            20 -> content.setAccessibilityActions(owner, "glow.node.20") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            21 -> content.setAccessibilityActions(owner, "glow.node.21") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            22 -> content.setAccessibilityActions(owner, "glow.node.22") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            23 -> content.setAccessibilityActions(owner, "glow.node.23") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            24 -> content.setAccessibilityActions(owner, "glow.node.24") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            25 -> content.setAccessibilityActions(owner, "glow.node.25") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            26 -> content.setAccessibilityActions(owner, "glow.node.26") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            27 -> content.setAccessibilityActions(owner, "glow.node.27") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            28 -> content.setAccessibilityActions(owner, "glow.node.28") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            29 -> content.setAccessibilityActions(owner, "glow.node.29") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            30 -> content.setAccessibilityActions(owner, "glow.node.30") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            31 -> content.setAccessibilityActions(owner, "glow.node.31") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
            32 -> content.setAccessibilityActions(owner, "glow.node.32") {
                onClick(label = "Move light to this stone") { controller.moveLight(index); true }
            }
    }
    owner.addChild(visual(r.cylinder,r.bronze,Vector3.ZERO,Vector3(scene.radius,0.025f,scene.radius)))
    val cap = visual(r.cylinder,r.dark,Vector3(0f,0.016f,0f),Vector3(scene.radius*0.78f,0.010f,scene.radius*0.78f))
    owner.addChild(cap)
    val halo = visual(r.cylinder,r.hint,Vector3(0f,0.012f,0f),Vector3(scene.radius*1.2f,0.002f,scene.radius*1.2f))
    owner.addChild(halo); halo.enabled = false
    var flower: Entity? = null
    if (node.goal) {
        owner.addChild(visual(r.cylinder,r.clay,Vector3(0f,0.036f,0f),Vector3(0.024f,0.032f,0.024f)))
        owner.addChild(visual(r.cylinder,r.soil,Vector3(0f,0.053f,0f),Vector3(0.020f,0.003f,0.020f)))
        owner.addChild(visual(r.cylinder,r.leaf,Vector3(0f,0.089f,0f),Vector3(0.003f,0.073f,0.003f)))
        owner.addChild(visual(r.sphere,r.leaf,Vector3(0.012f,0.091f,0f),Vector3(0.018f,0.004f,0.008f),EulerAngles(0f,0f,25f)))
        flower = Entity(); flower.components.get<TransformComponent>()!!.position = Vector3(0f,0.1255f,0f)
        owner.addChild(flower)
        repeat(6) { petal ->
            val angle = petal * PI / 3
            flower.addChild(visual(r.sphere,r.petals,Vector3(cos(angle).toFloat()*0.021f,0f,sin(angle).toFloat()*0.021f),
                Vector3(0.013f,0.004f,0.024f),EulerAngles(0f,90f-petal*60f,0f)))
        }
        flower.addChild(visual(r.sphere,r.center,Vector3(0f,0.004f,0f),Vector3(0.010f,0.006f,0.010f)))
    }
    return NodeVisual(owner,cap,halo,flower)
}
private fun createBridge(content: SpatialViewContent,board: Entity,r: GardenResources,
    scene: GardenSceneState,index: Int,controller: GardenController): BridgeVisual {
    val owner = Entity(); owner.setName("GlowBridge" + index)
    board.addChild(owner)
    owner.components.set(CollisionComponent(collisionShape = listOf(r.shape(min(0.048f,scene.pitch*0.65f))),physicsMaterial = r.physics))
    owner.components.set(InteractableComponent()); owner.components.set(HoverEffectComponent())
    owner.components.set(AccessibilityComponent(label = "Light bridge handle",value = "Ready").apply { isAccessibilityElement = true })
    when (index) {
            0 -> content.setAccessibilityActions(owner, "glow.bridge.0") {
                onClick(label = "Lift this light bridge") { controller.pickBridge(index); true }
            }
            1 -> content.setAccessibilityActions(owner, "glow.bridge.1") {
                onClick(label = "Lift this light bridge") { controller.pickBridge(index); true }
            }
            2 -> content.setAccessibilityActions(owner, "glow.bridge.2") {
                onClick(label = "Lift this light bridge") { controller.pickBridge(index); true }
            }
            3 -> content.setAccessibilityActions(owner, "glow.bridge.3") {
                onClick(label = "Lift this light bridge") { controller.pickBridge(index); true }
            }
            4 -> content.setAccessibilityActions(owner, "glow.bridge.4") {
                onClick(label = "Lift this light bridge") { controller.pickBridge(index); true }
            }
    }
    val bar = visual(r.box,r.plank,Vector3(0f,-0.0865f,0f),Vector3(0.10f,0.018f,0.028f))
    val strip = visual(r.box,r.dark,Vector3(0f,-0.079f,0f),Vector3(0.10f,0.003f,0.011f))
    val bead = visual(r.sphere,r.light,Vector3.ZERO,Vector3(min(0.029f,scene.pitch*0.40f)))
    owner.addChild(bar); owner.addChild(strip); owner.addChild(bead)
    val stem = visual(r.cylinder,r.bronze,Vector3(0f,-0.043f,0f),Vector3(0.0045f,0.086f,0.0045f))
    owner.addChild(stem)
    return BridgeVisual(owner,bar,strip,bead,stem)
}
private fun createSlot(content: SpatialViewContent,board: Entity,r: GardenResources,
    scene: GardenSceneState,index: Int,controller: GardenController): SlotVisual {
    val owner = Entity(); owner.setName("GlowSlot" + index); board.addChild(owner)
    owner.components.set(CollisionComponent(collisionShape = listOf(r.shape(min(0.040f,scene.pitch*0.55f))),physicsMaterial = r.physics))
    owner.components.set(InteractableComponent()); owner.components.set(HoverEffectComponent())
    owner.components.set(AccessibilityComponent(label = "Bridge landing guide",value = "Ready").apply { isAccessibilityElement = true })
    when (index) {
            0 -> content.setAccessibilityActions(owner, "glow.slot.0") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            1 -> content.setAccessibilityActions(owner, "glow.slot.1") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            2 -> content.setAccessibilityActions(owner, "glow.slot.2") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            3 -> content.setAccessibilityActions(owner, "glow.slot.3") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            4 -> content.setAccessibilityActions(owner, "glow.slot.4") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            5 -> content.setAccessibilityActions(owner, "glow.slot.5") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            6 -> content.setAccessibilityActions(owner, "glow.slot.6") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            7 -> content.setAccessibilityActions(owner, "glow.slot.7") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            8 -> content.setAccessibilityActions(owner, "glow.slot.8") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            9 -> content.setAccessibilityActions(owner, "glow.slot.9") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            10 -> content.setAccessibilityActions(owner, "glow.slot.10") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            11 -> content.setAccessibilityActions(owner, "glow.slot.11") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            12 -> content.setAccessibilityActions(owner, "glow.slot.12") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            13 -> content.setAccessibilityActions(owner, "glow.slot.13") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            14 -> content.setAccessibilityActions(owner, "glow.slot.14") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            15 -> content.setAccessibilityActions(owner, "glow.slot.15") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            16 -> content.setAccessibilityActions(owner, "glow.slot.16") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            17 -> content.setAccessibilityActions(owner, "glow.slot.17") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            18 -> content.setAccessibilityActions(owner, "glow.slot.18") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            19 -> content.setAccessibilityActions(owner, "glow.slot.19") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            20 -> content.setAccessibilityActions(owner, "glow.slot.20") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            21 -> content.setAccessibilityActions(owner, "glow.slot.21") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            22 -> content.setAccessibilityActions(owner, "glow.slot.22") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            23 -> content.setAccessibilityActions(owner, "glow.slot.23") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            24 -> content.setAccessibilityActions(owner, "glow.slot.24") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            25 -> content.setAccessibilityActions(owner, "glow.slot.25") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            26 -> content.setAccessibilityActions(owner, "glow.slot.26") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            27 -> content.setAccessibilityActions(owner, "glow.slot.27") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            28 -> content.setAccessibilityActions(owner, "glow.slot.28") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            29 -> content.setAccessibilityActions(owner, "glow.slot.29") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            30 -> content.setAccessibilityActions(owner, "glow.slot.30") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            31 -> content.setAccessibilityActions(owner, "glow.slot.31") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            32 -> content.setAccessibilityActions(owner, "glow.slot.32") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            33 -> content.setAccessibilityActions(owner, "glow.slot.33") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            34 -> content.setAccessibilityActions(owner, "glow.slot.34") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            35 -> content.setAccessibilityActions(owner, "glow.slot.35") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            36 -> content.setAccessibilityActions(owner, "glow.slot.36") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            37 -> content.setAccessibilityActions(owner, "glow.slot.37") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            38 -> content.setAccessibilityActions(owner, "glow.slot.38") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            39 -> content.setAccessibilityActions(owner, "glow.slot.39") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            40 -> content.setAccessibilityActions(owner, "glow.slot.40") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            41 -> content.setAccessibilityActions(owner, "glow.slot.41") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            42 -> content.setAccessibilityActions(owner, "glow.slot.42") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            43 -> content.setAccessibilityActions(owner, "glow.slot.43") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            44 -> content.setAccessibilityActions(owner, "glow.slot.44") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            45 -> content.setAccessibilityActions(owner, "glow.slot.45") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            46 -> content.setAccessibilityActions(owner, "glow.slot.46") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
            47 -> content.setAccessibilityActions(owner, "glow.slot.47") {
                onClick(label = "Land the lifted bridge here") { controller.placeBridge(index); true }
            }
    }
    val guide = visual(r.box,r.landing,Vector3(0f,-0.0565f,0f),Vector3(0.10f,0.003f,0.007f))
    val bead = visual(r.sphere,r.landing,Vector3.ZERO,Vector3(min(0.017f,scene.pitch*0.28f)))
    owner.addChild(guide); owner.addChild(bead); owner.enabled = false
    return SlotVisual(owner,guide,bead)
}
private fun fieldCenter(scene: GardenSceneState,field: BridgeField,y: Float = 0.160f): Vector3 {
    val a = scene.points[field.a]; val b = scene.points[field.b]
    return Vector3((a.x+b.x)*0.5f,y,(a.z+b.z)*0.5f)
}
private fun fieldYaw(scene: GardenSceneState,field: BridgeField): Float {
    val a = scene.points[field.a]; val b = scene.points[field.b]
    return -atan2(b.z-a.z,b.x-a.x)*180f/PI.toFloat()
}
private fun nearestLanding(scene: GardenSceneState,state: BridgeState,point: Vector3): Int? {
    val origin = state.held?.let { state.pickupOrigin?.positions?.get(it) }
    val candidates = state.landingFields.filter { it != origin }
    val selected = candidates.minByOrNull { id ->
        val target = fieldCenter(scene,state.level.fields[id])
        (target.x-point.x).pow(2) + (target.z-point.z).pow(2)
    } ?: return null
    val target = fieldCenter(scene,state.level.fields[selected])
    val distance = sqrt((target.x-point.x).pow(2) + (target.z-point.z).pow(2))
    return if (distance <= min(0.075f,scene.pitch*0.80f)) selected else null
}
private fun renderBridgePose(scene: GardenSceneState,state: BridgeState,index: Int) {
    val bridge = scene.bridges[index]
    val lifted = state.held == index
    val fieldId = if (lifted) state.pickupOrigin!!.positions[index] else state.positions[index]
    val field = state.level.fields[fieldId]
    val gripY = scene.gripHeights[index]
    val transform = bridge.owner.components.get<TransformComponent>()!!
    transform.position = if (lifted) scene.dragPosition ?: fieldCenter(scene,field,gripY+0.09f)
        else fieldCenter(scene,field,gripY)
    val landing = if (lifted && scene.dragPosition != null) nearestLanding(scene,state,scene.dragPosition!!) else null
    transform.eulerAngles = EulerAngles(0f,fieldYaw(scene,if (landing == null) field else state.level.fields[landing]),0f)
}
private fun renderPuzzle(scene: GardenSceneState,controller: GardenController,bloom: Float) {
    val r = scene.resources ?: return
    val state = controller.state; val level = state.level
    val stateChanged = scene.renderedState !== state || scene.renderedHint != controller.hintMove
    val dragChanged = scene.renderedDrag != scene.dragPosition
    if (stateChanged) {
        scene.nodes.forEachIndexed { index,node ->
            node.cap.components.get<ModelComponent>()!!.materials[0] = if (state.canReach(index)) r.light else r.dark
            node.halo.enabled = controller.hintMove?.anchor == index || state.player == index
            node.halo.components.get<ModelComponent>()!!.materials[0] = if (controller.hintMove?.anchor == index) r.hint else r.seed
            node.owner.components.get<AccessibilityComponent>()!!.value = "stone " + (index+1) +
                (if (level.nodes[index].goal) ", flower" else "") +
                (if (state.canReach(index)) ", has light" else ", not connected") +
                (if (state.player == index) ", light seed is here" else "")
        }
        // Layout uses fixed resting field centers, so moving one handle never shifts other handles.
        val restCenters: MutableList<Vector3> = mutableListOf()
        val requiredGap = min(0.048f,scene.pitch*0.65f)*2f+0.012f
        scene.gripHeights = level.bridges.map { bridge ->
            val fieldId = if (state.held == bridge.id) state.pickupOrigin!!.positions[bridge.id] else state.positions[bridge.id]
            val point = fieldCenter(scene,level.fields[fieldId],0.170f)
            var height = 0.170f
            while (restCenters.any { other ->
                (other.x-point.x).pow(2)+(other.z-point.z).pow(2)+(other.y-height).pow(2) < requiredGap*requiredGap
            }) { height += 0.10f }
            restCenters.add(Vector3(point.x,height,point.z))
            height
        }
        scene.bridges.forEachIndexed { index,bridge ->
            val lifted = state.held == index
            val fieldId = if (lifted) state.pickupOrigin!!.positions[index] else state.positions[index]
            val field = level.fields[fieldId]
            val length = level.bridges[index].length*scene.pitch
            val height = scene.gripHeights[index]
            bridge.bar.components.get<TransformComponent>()!!.apply {
                position = Vector3(0f,0.0835f-height,0f)
                scaleVector = Vector3(max(0.01f,length-2*scene.radius*0.75f),0.018f,0.028f)
            }
            bridge.strip.components.get<TransformComponent>()!!.apply {
                position = Vector3(0f,0.091f-height,0f)
                scaleVector = Vector3(max(0.01f,length-2*scene.radius*0.75f),0.003f,0.011f)
            }
            bridge.stem.components.get<TransformComponent>()!!.apply {
                position = Vector3(0f,-(height-0.0835f)*0.5f,0f)
                scaleVector = Vector3(0.0045f,height-0.0835f,0.0045f)
            }
            val powered = lifted || field.ends.and(state.reachableMask) != 0L
            bridge.strip.components.get<ModelComponent>()!!.materials[0] = if (powered) r.light else r.dark
            bridge.bead.components.get<ModelComponent>()!!.materials[0] =
                if (controller.hintMove?.bridge == index) r.hint else if (powered) r.light else r.dark
            bridge.owner.components.get<AccessibilityComponent>()!!.value = "bridge " + (index+1) +
                ", length " + level.bridges[index].length +
                (if (lifted) ", lifted" else if (powered) ", has light" else ", not connected")
            renderBridgePose(scene,state,index)
        }
        val origin = state.held?.let { state.pickupOrigin?.positions?.get(it) }
        scene.slots.forEachIndexed { index,slot ->
            val field = level.fields[index]
            slot.owner.enabled = index in state.landingFields && index != origin
            slot.owner.components.get<TransformComponent>()!!.apply {
                position = fieldCenter(scene,field); eulerAngles = EulerAngles(0f,fieldYaw(scene,field),0f)
            }
            slot.guide.components.get<TransformComponent>()!!.scaleVector =
                Vector3(max(0.01f,field.length*scene.pitch-2*scene.radius*0.75f),0.003f,0.007f)
            val material = if (controller.hintMove?.field == index) r.hint else r.landing
            slot.guide.components.get<ModelComponent>()!!.materials[0] = material
            slot.bead.components.get<ModelComponent>()!!.materials[0] = material
            slot.owner.components.get<AccessibilityComponent>()!!.value = "matching gap, length " + field.length +
                ", stones " + (field.a+1) + " and " + (field.b+1)
        }
        val point = scene.points[state.player]
        scene.firefly?.components?.get<TransformComponent>()?.position =
            Vector3(point.x,point.y+(if (state.complete && level.nodes[state.player].goal) 0.13f else 0.045f),point.z)
        scene.renderedState = state; scene.renderedHint = controller.hintMove
        scene.renderedDrag = scene.dragPosition
    } else if (dragChanged) {
        state.held?.let { renderBridgePose(scene,state,it) }
        scene.renderedDrag = scene.dragPosition
    }
    if (scene.renderedBloom != bloom) {
        scene.nodes.forEach { node ->
            node.flower?.components?.get<TransformComponent>()?.scaleVector = Vector3(0.16f+bloom*0.84f)
        }
        scene.renderedBloom = bloom
    }
}

private fun fitScene(content: SpatialViewContent,scene: GardenSceneState,windowSize: IntSize,
    viewSize: IntSize,controller: GardenController) {
    if (windowSize == IntSize.Zero || viewSize == IntSize.Zero) { return }
    val key = Triple(windowSize,viewSize,scene.levelId)
    if (scene.fitKey == key) { return }
    val owner = scene.owner ?: return; val root = scene.root ?: return
    val local = content.localSpatialCoordinateSpace
    val corner = content.convertPosition(Vector3.ZERO,ViewCoordinateSpace.Local,local)
    val half = Vector3(abs(corner.x),abs(corner.y),abs(corner.z))
    if (half.x <= 0f || half.y <= 0f || half.z <= 0f) { return }
    val start = content.convertPosition(Vector3.ZERO,ViewCoordinateSpace.Global,local)
    val end = content.convertPosition(Vector3(windowSize.width.toFloat(),windowSize.height.toFloat(),0f),ViewCoordinateSpace.Global,local)
    val low = Vector3(max(-half.x,min(start.x,end.x)),max(-half.y,min(start.y,end.y)),-half.z)
    val high = Vector3(min(half.x,max(start.x,end.x)),min(half.y,max(start.y,end.y)),half.z)
    val available = high-low
    if (available.x <= 0f || available.y <= 0f || available.z <= 0f) { return }
    val transform = root.components.get<TransformComponent>()!!
    transform.position = Vector3.ZERO; transform.scaleVector = Vector3(1f)
    val bounds = root.getVisualBounds(relativeTo = owner,recursive = true,enabledOnly = false)
    if (bounds.isEmpty()) { return }
    val size = bounds.max-bounds.min
    if (size.x <= 0f || size.y <= 0f || size.z <= 0f) { return }
    val scale = minOf(available.x/size.x,available.y/size.y,available.z/size.z)*0.90f
    if (!scale.isFinite() || scale <= 0f) { return }
    transform.scaleVector = Vector3(scale)
    val center = (low+high)*0.5f-bounds.center*scale
    val frontRoom = high.z-(bounds.max.z*scale+center.z)
    val towardUser = min(0.14f,max(0f,frontRoom*0.8f))
    val lowerViewLift = min(0.02f,max(0f,(available.y-size.y*scale)*0.2f))
    transform.position = Vector3(center.x,center.y+lowerViewLift,center.z+towardUser)
    val measured = root.getVisualBounds(relativeTo = owner,recursive = true,enabledOnly = false)
    val inside = measured.min.x >= low.x-0.001f && measured.min.y >= low.y-0.001f && measured.min.z >= low.z-0.001f &&
        measured.max.x <= high.x+0.001f && measured.max.y <= high.y+0.001f && measured.max.z <= high.z+0.001f
    Log.i(GardenController.TAG,"scene fit scale=" + scale + " inside=" + inside +
        " authored=" + scene.authoredEnvironment + " horizontal=true controlsAbove=true lowerView=true towardUser=" + towardUser)
    if (!inside) { return }
    scene.fitKey = key; controller.sceneReady()
}

