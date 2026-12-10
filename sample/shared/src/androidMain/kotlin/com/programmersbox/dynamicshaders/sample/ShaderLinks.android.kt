package com.programmersbox.dynamicshaders.sample

actual val canShareShaderLinks: Boolean = false

actual fun shareShaderLink(code: String): Boolean = false

actual fun sharedShaderFromLink(): String? = null
