package ru.mesh.expressive.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ru.mesh.expressive.shared.ui.AuroraSky
import ru.mesh.expressive.ui.components.LocalFluidEffectsAllowed
import ru.mesh.expressive.ui.components.reMeshMotionEnabled

/** Host applies lifecycle/power/Focus restrictions before the shared renderer starts motion. */
@Composable
internal fun AuroraBuiltInWallpaper(preset: String, animated: Boolean, modifier: Modifier = Modifier) {
    val motion = animated && reMeshMotionEnabled() && LocalFluidEffectsAllowed.current
    AuroraSky(preset, motion, modifier)
}
