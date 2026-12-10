package com.programmersbox.dynamicshaders

/**
 * Whether Compose can render in this target's tests. False on Kotlin/JS, where the Skiko
 * runtime is not loaded in Karma; Wasm covers browser rendering.
 */
internal expect val canRenderInTests: Boolean
