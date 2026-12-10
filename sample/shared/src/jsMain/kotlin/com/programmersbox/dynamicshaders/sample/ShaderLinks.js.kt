package com.programmersbox.dynamicshaders.sample

import kotlinx.browser.window

actual val canShareShaderLinks: Boolean = true

actual fun shareShaderLink(code: String): Boolean = runCatching {
    window.history.replaceState(null, "", "#" + encodeShaderFragment(code))
    window.navigator.clipboard.writeText(window.location.href)
    true
}.getOrDefault(false)

actual fun sharedShaderFromLink(): String? = decodeShaderFragment(window.location.hash)
