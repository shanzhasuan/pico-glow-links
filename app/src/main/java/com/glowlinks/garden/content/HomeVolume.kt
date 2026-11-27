package com.glowlinks.garden.content

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.glowlinks.garden.game.GardenController
import com.glowlinks.garden.game.GardenPage
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.material.backgroundMaterial

@Composable
fun HomeVolume() {
    val context = LocalContext.current
    val controller = remember { GardenController(context.applicationContext) }
    DisposableEffect(controller) { onDispose { controller.close() } }
    var windowSize by remember { mutableStateOf(IntSize.Zero) }
    Column(Modifier.fillMaxSize().onSizeChanged { windowSize = it }.padding(24.dp)) {
        if (controller.page == GardenPage.PLAY) {
            GardenControls(controller)
            Spacer(Modifier.height(16.dp))
            GardenScene(controller, windowSize, Modifier.fillMaxWidth().weight(1f))
        } else {
            GardenCollection(controller)
        }
    }
}

@Composable
private fun GardenControls(controller: GardenController) {
    val state = controller.state
    // design region: garden-controls. Native controls inherit PicoTheme roles.
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).backgroundMaterial().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(state.level.name, style = PicoTheme.typography.titleLarge)
                Text("Garden ${state.level.id} of 20 · ${state.moves} bridge ${if (state.moves == 1) "move" else "moves"} · ${state.flowersLit} of ${state.level.flowerIndices.size} flowers",
                    style = PicoTheme.typography.bodyMedium, color = PicoTheme.colorScheme.labelSecondary)
                if (state.complete) {
                    Text("${state.buds()} of 3 stars", style = PicoTheme.typography.bodySmall,
                        color = PicoTheme.colorScheme.labelSecondary)
                }
            }
            GardenButton("Gardens", onClick = controller::showGardens)
        }
        Text(when {
            state.complete -> "The light has reached the flower. Your garden is in bloom."
            state.held != null && state.landingFields.all { it == state.pickupOrigin?.positions?.get(state.held!!) } ->
                "No new gap fits from this side. Move the light to another glowing stone, or put the bridge back and choose the other hinge."
            state.held != null -> "Drag the lifted bridge onto a green landing guide, or tap a green guide. Its length stays the same."
            state.moves == 0 && state.player == state.level.startNode -> state.level.instruction
            else -> "Tap a glowing stone to choose a hinge. Lift a bright bridge handle and span a matching gap."
        }, modifier = Modifier.height(72.dp), style = PicoTheme.typography.bodyLargeMultiline)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GardenButton("Undo", state.canUndo, controller::undo)
                GardenButton("Reset", onClick = controller::reset)
                GardenButton("Hint", !state.complete && !controller.thinking, controller::hint)
            }
            if (state.complete) {
                Button(onClick = controller::nextGarden, size = ButtonDefaults.Regular) {
                    Text(if (state.level.id == 20) "All gardens" else "Next garden")
                }
            } else if (state.held != null) {
                GardenButton("Put back", onClick = controller::cancelPickup)
            }
        }
        Text(if (controller.notice.isNotEmpty()) controller.notice else "Only connected stones and bridges glow. Take your time.",
            style = PicoTheme.typography.bodySmall, color = PicoTheme.colorScheme.labelSecondary)
    }
}

@Composable
private fun GardenButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, size = ButtonDefaults.Regular,
        colors = ButtonDefaults.buttonColors(
            containerColor = PicoTheme.colorScheme.fillTertiary,
            contentColor = PicoTheme.colorScheme.labelPrimary)) { Text(label) }
}

@Composable
private fun GardenCollection(controller: GardenController) {
    // design region: gardens-page. Choosing a garden is an explicit Play command.
    Column(Modifier.fillMaxWidth().height(960.dp).clip(RoundedCornerShape(28.dp)).backgroundMaterial().padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Your light gardens", style = PicoTheme.typography.titleLarge)
                Text("${controller.completed.size} of 20 gardens in bloom", style = PicoTheme.typography.bodyMedium,
                    color = PicoTheme.colorScheme.labelSecondary)
            }
            GardenButton("Back", onClick = controller::returnToGarden)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.SpaceEvenly) {
            controller.levels.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { level ->
                        Button(onClick = { controller.selectGarden(level.id - 1) },
                            modifier = Modifier.weight(1f).height(100.dp).semantics {
                                contentDescription = "Play garden ${level.id}, ${level.name}"
                            },
                            size = ButtonDefaults.Regular, shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PicoTheme.colorScheme.fillTertiary,
                                contentColor = PicoTheme.colorScheme.labelPrimary)) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("${level.id.toString().padStart(2, '0')} · ${level.name}")
                                Text(if (level.id in controller.completed) "In bloom" else "Play garden",
                                    style = PicoTheme.typography.bodySmall)
                                if (level.id in controller.completed) {
                                    Text("Best: ${controller.bestBuds(level.id)} of 3 stars", style = PicoTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
        Text("No timer. No rush. Replay a favorite or discover a new path.", style = PicoTheme.typography.bodyMedium)
        Text("Puzzle layouts adapted from Nodulus by Dan Kondratyuk · MIT", style = PicoTheme.typography.bodySmall,
            color = PicoTheme.colorScheme.labelSecondary)
    }
}
