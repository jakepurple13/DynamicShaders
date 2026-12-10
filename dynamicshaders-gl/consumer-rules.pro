# libdynamic_shaders.so binds NativeBridge's methods by name in JNI_OnLoad (RegisterNatives).
# Keep the class name and every native method so the binding works in minified apps.
-keep class com.programmersbox.dynamicshaders.gl.NativeBridge {
    native <methods>;
}
