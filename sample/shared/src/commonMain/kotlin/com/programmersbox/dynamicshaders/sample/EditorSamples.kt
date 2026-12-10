package com.programmersbox.dynamicshaders.sample

/** Shaders the editor can start from, beyond the gallery's. */
object EditorSamples {
    /** Uses every kind of control the editor makes: sliders, an int, colors and the tap position. */
    val bands: String = """
        // Tap the shader to move the center.
        uniform float uTime;
        uniform float2 uResolution;
        uniform float2 uTouch;
        uniform float uSpeed;
        uniform float uZoom;
        uniform int uBands;
        layout(color) uniform half4 uGlow;
        layout(color) uniform half4 uDeep;

        half4 main(float2 fragCoord) {
            float2 p = (fragCoord - uTouch * uResolution) / uResolution.y * uZoom * 8.0;
            float t = uTime * uSpeed;
            float v = sin(p.x + t) + sin(p.y * 1.3 - t * 0.7)
                    + sin(length(p) * 1.5 - t * 1.2);
            float bands = max(float(uBands), 1.0);
            float k = floor((v * 0.2 + 0.5) * bands) / bands;
            half3 col = mix(uDeep.rgb, uGlow.rgb, saturate(k));
            return half4(col, 1.0);
        }
    """.trimIndent() + "\n"

    /** Fails on line 8 on every renderer: `uGlow` is never declared. */
    val broken: String = """
        uniform float uTime;
        uniform float2 uResolution;
        layout(color) uniform half4 uColor;

        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / uResolution;
            float wave = 0.5 + 0.5 * sin(uv.x * 12.0 + uTime);
            float glow = uGlow;
            return half4(uColor.rgb * wave * glow, 1.0);
        }
    """.trimIndent() + "\n"
}
