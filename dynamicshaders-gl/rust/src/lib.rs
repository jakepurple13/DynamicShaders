//! Native half of DynamicShaders.
//!
//! On Android API 33+ (and on iOS, desktop and web) DynamicShaders renders through Skia's
//! runtime effects. Android 24-32 has no runtime shader API, so this crate provides the fallback:
//! it translates the AGSL/SkSL source to GLSL ES 1.00 ([`translate`]) and draws it with
//! OpenGL ES 2.0 ([`renderer`]), driven over JNI ([`bridge`]).
//!
//! The translator is platform independent, so it is unit tested and benchmarked on the host.

pub mod translate;

#[cfg(target_os = "android")]
mod bridge;
#[cfg(target_os = "android")]
mod gl;
#[cfg(target_os = "android")]
mod renderer;
