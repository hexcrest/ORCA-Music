package com.orca.music.core.ui

import androidx.compose.ui.Modifier
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeEffectScope
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import com.orca.music.core.ui.backdropEffect

/**
 * Keeps Haze's visual style while allowing it to reduce its sampling resolution.
 * Haze 1.x otherwise processes every effect at full resolution, even when a
 * large blur makes those extra source pixels invisible.
 */
@OptIn(ExperimentalHazeApi::class)
fun Modifier.optimizedHazeEffect(
    state: HazeState,
    style: HazeStyle = HazeStyle.Unspecified,
    block: (HazeEffectScope.() -> Unit)? = null,
): Modifier {
    if (com.orca.music.core.utils.PerformanceMode.isReducedEffects()) return this
    return backdropEffect(state, style) {
        inputScale = HazeInputScale.Fixed(com.orca.music.core.utils.PerformanceMode.hazeInputScale())
        canDrawArea = { true }
        block?.invoke(this)
    }
}
