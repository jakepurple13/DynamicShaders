//! JNI entry points for `com.programmersbox.dynamicshaders.gl.NativeBridge`.
//!
//! The methods are bound with `RegisterNatives` in [`JNI_OnLoad`] instead of exported
//! `Java_<package>_<class>_<method>` symbols. That keeps the Rust code independent of Kotlin
//! method names, which R8 may rename. The consumer keep rule in `dynamicshaders-gl` keeps the
//! class name and its native methods so the lookup here succeeds in minified apps.
//!
//! Every entry point runs inside `catch_unwind`: a Rust panic must never unwind into the JVM.

use crate::renderer::{Renderer, UniformValue};
use crate::translate;
use jni::objects::{JClass, JFloatArray, JIntArray, JString};
use jni::sys::{jboolean, jint, jlong, jstring, JNI_ERR, JNI_FALSE, JNI_TRUE, JNI_VERSION_1_6};
use jni::{JNIEnv, JavaVM, NativeMethod};
use std::os::raw::c_void;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::Mutex;

const BRIDGE_CLASS: &str = "com/programmersbox/dynamicshaders/gl/NativeBridge";

type Handle = Mutex<Renderer>;

/// Runs `f`, turning a panic into `fallback`.
fn guard<R>(fallback: R, f: impl FnOnce() -> R) -> R {
    catch_unwind(AssertUnwindSafe(f)).unwrap_or(fallback)
}

/// Runs `f` with the renderer behind `handle`. Does nothing for a zero handle.
fn with_renderer<R>(handle: jlong, fallback: R, f: impl FnOnce(&mut Renderer) -> R) -> R {
    if handle == 0 {
        return fallback;
    }
    // SAFETY: Kotlin only passes handles from nativeCreate that have not been destroyed;
    // NativeBridge's owner serializes destroy against every other call.
    let mutex = unsafe { &*(handle as *const Handle) };
    match mutex.lock() {
        Ok(mut renderer) => f(&mut renderer),
        // A panic while locked poisons the mutex; keep using the state, it is still consistent
        // enough to draw or report errors.
        Err(poisoned) => f(&mut poisoned.into_inner()),
    }
}

fn read_string(env: &mut JNIEnv, s: &JString) -> Option<String> {
    env.get_string(s).ok().map(Into::into)
}

extern "system" fn create(_env: JNIEnv, _class: JClass) -> jlong {
    guard(0, || {
        Box::into_raw(Box::new(Mutex::new(Renderer::new()))) as jlong
    })
}

extern "system" fn destroy(_env: JNIEnv, _class: JClass, handle: jlong) {
    guard((), || {
        if handle != 0 {
            // SAFETY: the handle came from `create` and Kotlin never uses it again.
            drop(unsafe { Box::from_raw(handle as *mut Handle) });
        }
    })
}

extern "system" fn on_surface_created(_env: JNIEnv, _class: JClass, handle: jlong) {
    guard((), || {
        with_renderer(handle, (), |r| unsafe { r.on_surface_created() })
    })
}

extern "system" fn on_surface_changed(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    width: jint,
    height: jint,
) {
    guard((), || {
        with_renderer(handle, (), |r| unsafe {
            r.on_surface_changed(width, height)
        })
    })
}

extern "system" fn draw(_env: JNIEnv, _class: JClass, handle: jlong) -> jboolean {
    guard(JNI_FALSE, || {
        with_renderer(handle, JNI_FALSE, |r| {
            if unsafe { r.draw() } {
                JNI_TRUE
            } else {
                JNI_FALSE
            }
        })
    })
}

extern "system" fn release_gl(_env: JNIEnv, _class: JClass, handle: jlong) {
    guard((), || {
        with_renderer(handle, (), |r| unsafe { r.release_gl() })
    })
}

extern "system" fn set_shader(mut env: JNIEnv, _class: JClass, handle: jlong, source: JString) {
    guard((), || {
        if let Some(src) = read_string(&mut env, &source) {
            with_renderer(handle, (), |r| r.set_shader(&src));
        }
    })
}

extern "system" fn set_float_uniform(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    name: JString,
    values: JFloatArray,
) {
    guard((), || {
        let Some(name) = read_string(&mut env, &name) else {
            return;
        };
        let Ok(len) = env.get_array_length(&values) else {
            return;
        };
        let mut buf = vec![0f32; len.clamp(0, 4) as usize];
        if env.get_float_array_region(&values, 0, &mut buf).is_ok() {
            with_renderer(handle, (), |r| {
                r.set_uniform(name, UniformValue::Float(buf))
            });
        }
    })
}

extern "system" fn set_int_uniform(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    name: JString,
    values: JIntArray,
) {
    guard((), || {
        let Some(name) = read_string(&mut env, &name) else {
            return;
        };
        let Ok(len) = env.get_array_length(&values) else {
            return;
        };
        let mut buf = vec![0i32; len.clamp(0, 4) as usize];
        if env.get_int_array_region(&values, 0, &mut buf).is_ok() {
            with_renderer(handle, (), |r| r.set_uniform(name, UniformValue::Int(buf)));
        }
    })
}

extern "system" fn remove_uniform(mut env: JNIEnv, _class: JClass, handle: jlong, name: JString) {
    guard((), || {
        if let Some(name) = read_string(&mut env, &name) {
            with_renderer(handle, (), |r| r.remove_uniform(&name));
        }
    })
}

extern "system" fn clear_uniforms(_env: JNIEnv, _class: JClass, handle: jlong) {
    guard((), || with_renderer(handle, (), |r| r.clear_uniforms()))
}

extern "system" fn get_error(env: JNIEnv, _class: JClass, handle: jlong) -> jstring {
    let error = guard(None, || with_renderer(handle, None, |r| r.error()));
    match error {
        Some(msg) => env
            .new_string(msg)
            .map(|s| s.into_raw())
            .unwrap_or(std::ptr::null_mut()),
        None => std::ptr::null_mut(),
    }
}

/// Translates AGSL to GLSL. Throws `IllegalArgumentException` when the source cannot be translated.
extern "system" fn translate_source(mut env: JNIEnv, _class: JClass, source: JString) -> jstring {
    let Some(src) = read_string(&mut env, &source) else {
        return std::ptr::null_mut();
    };
    match guard(
        Err(translate::TranslateError {
            line: 0,
            message: "translator panicked".into(),
        }),
        || translate::translate(&src),
    ) {
        Ok(t) => env
            .new_string(t.glsl)
            .map(|s| s.into_raw())
            .unwrap_or(std::ptr::null_mut()),
        Err(e) => {
            let _ = env.throw_new("java/lang/IllegalArgumentException", e.to_string());
            std::ptr::null_mut()
        }
    }
}

fn method(name: &str, sig: &str, fn_ptr: *mut c_void) -> NativeMethod {
    NativeMethod {
        name: name.into(),
        sig: sig.into(),
        fn_ptr,
    }
}

fn methods() -> Vec<NativeMethod> {
    vec![
        method("nativeCreate", "()J", create as *mut c_void),
        method("nativeDestroy", "(J)V", destroy as *mut c_void),
        method(
            "nativeOnSurfaceCreated",
            "(J)V",
            on_surface_created as *mut c_void,
        ),
        method(
            "nativeOnSurfaceChanged",
            "(JII)V",
            on_surface_changed as *mut c_void,
        ),
        method("nativeDraw", "(J)Z", draw as *mut c_void),
        method("nativeReleaseGl", "(J)V", release_gl as *mut c_void),
        method(
            "nativeSetShader",
            "(JLjava/lang/String;)V",
            set_shader as *mut c_void,
        ),
        method(
            "nativeSetFloatUniform",
            "(JLjava/lang/String;[F)V",
            set_float_uniform as *mut c_void,
        ),
        method(
            "nativeSetIntUniform",
            "(JLjava/lang/String;[I)V",
            set_int_uniform as *mut c_void,
        ),
        method(
            "nativeRemoveUniform",
            "(JLjava/lang/String;)V",
            remove_uniform as *mut c_void,
        ),
        method("nativeClearUniforms", "(J)V", clear_uniforms as *mut c_void),
        method(
            "nativeGetError",
            "(J)Ljava/lang/String;",
            get_error as *mut c_void,
        ),
        method(
            "nativeTranslate",
            "(Ljava/lang/String;)Ljava/lang/String;",
            translate_source as *mut c_void,
        ),
    ]
}

/// Called by `System.loadLibrary("dynamic_shaders")`. Binds the native methods of NativeBridge.
#[no_mangle]
pub extern "system" fn JNI_OnLoad(vm: JavaVM, _reserved: *mut c_void) -> jint {
    let registered = catch_unwind(AssertUnwindSafe(|| -> jni::errors::Result<()> {
        let mut env = vm.get_env()?;
        let class = env.find_class(BRIDGE_CLASS)?;
        env.register_native_methods(&class, &methods())
    }));
    match registered {
        Ok(Ok(())) => JNI_VERSION_1_6,
        _ => JNI_ERR,
    }
}
