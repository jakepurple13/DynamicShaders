package com.programmersbox.dynamicshaders.sample

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.programmersbox.dynamicshaders.ShaderBackend

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // `adb shell am start -n ... -e backend OpenGL` starts on a given renderer; CI uses it to
        // smoke-test the Rust renderer in the minified release build.
        val backend = intent.getStringExtra("backend")
            ?.let { name -> ShaderBackend.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } }
            ?: ShaderBackend.Auto
        setContent { App(initialBackend = backend) }
    }
}
