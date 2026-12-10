package com.programmersbox.dynamicshaders.sample

/** True where the demo can put a shader in a link: the web demo. */
expect val canShareShaderLinks: Boolean

/** Puts [code] in the page's URL and copies the URL. Returns false if it could not. */
expect fun shareShaderLink(code: String): Boolean

/** The shader in the page's URL, when the page was opened from a shared link. */
expect fun sharedShaderFromLink(): String?
