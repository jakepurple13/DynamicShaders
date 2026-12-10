//! One OpenGL ES 2.0 shader surface: a full-screen quad drawn with the translated shader.
//!
//! Threading: Kotlin creates and destroys a [`Renderer`] on the main thread and calls the
//! `on_*`/`draw` methods on the GLSurfaceView render thread. Setters can come from any thread.
//! The bridge wraps every renderer in a `Mutex`, so the methods here take `&mut self`.

use crate::gl::*;
use crate::translate::{self, RESOLUTION_UNIFORM};
use std::collections::HashMap;
use std::ffi::{CStr, CString};
use std::os::raw::{c_char, c_void};
use std::ptr;

const VERTEX_SHADER_SRC: &str =
    "attribute vec2 a_pos;\nvoid main() { gl_Position = vec4(a_pos, 0.0, 1.0); }\n";

#[derive(Clone, Debug, PartialEq)]
pub enum UniformValue {
    Float(Vec<f32>),
    Int(Vec<i32>),
}

#[derive(Default)]
pub struct Renderer {
    program: GLuint,
    vbo: GLuint,
    pos_attr: GLint,
    resolution_loc: GLint,
    width: i32,
    height: i32,
    /// GLSL waiting to be compiled on the render thread.
    pending_glsl: Option<String>,
    /// GLSL of the program that last linked; rebuilt when the GL context is recreated.
    active_glsl: Option<String>,
    uniforms: HashMap<String, UniformValue>,
    location_cache: HashMap<String, GLint>,
    error: Option<String>,
    error_changed: bool,
}

impl Renderer {
    pub fn new() -> Self {
        Self {
            pos_attr: -1,
            resolution_loc: -1,
            width: 1,
            height: 1,
            ..Default::default()
        }
    }

    fn set_error(&mut self, error: Option<String>) {
        if self.error != error {
            self.error = error;
            self.error_changed = true;
        }
    }

    /// Translates the AGSL source now and queues the GLSL for the render thread.
    pub fn set_shader(&mut self, agsl: &str) {
        match translate::translate(agsl) {
            Ok(t) => self.pending_glsl = Some(t.glsl),
            Err(e) => {
                self.pending_glsl = None;
                self.set_error(Some(format!("AGSL translation failed: {e}")));
            }
        }
    }

    pub fn set_uniform(&mut self, name: String, value: UniformValue) {
        self.uniforms.insert(name, value);
    }

    pub fn remove_uniform(&mut self, name: &str) {
        self.uniforms.remove(name);
    }

    pub fn clear_uniforms(&mut self) {
        self.uniforms.clear();
    }

    /// Returns the current error, or `None` when the last shader compiled.
    pub fn error(&self) -> Option<String> {
        self.error.clone()
    }

    /// A new GL context exists. Objects from an old context are gone, so forget their names.
    ///
    /// # Safety
    /// Must run on the thread that owns the current GL context.
    pub unsafe fn on_surface_created(&mut self) {
        self.program = 0;
        self.vbo = 0;
        self.location_cache.clear();
        if self.pending_glsl.is_none() {
            self.pending_glsl = self.active_glsl.clone();
        }

        let quad: [GLfloat; 8] = [-1.0, -1.0, 1.0, -1.0, -1.0, 1.0, 1.0, 1.0];
        glGenBuffers(1, &mut self.vbo);
        glBindBuffer(ARRAY_BUFFER, self.vbo);
        glBufferData(
            ARRAY_BUFFER,
            std::mem::size_of_val(&quad) as isize,
            quad.as_ptr() as *const c_void,
            STATIC_DRAW,
        );
    }

    /// # Safety
    /// Must run on the thread that owns the current GL context.
    pub unsafe fn on_surface_changed(&mut self, width: i32, height: i32) {
        self.width = width.max(1);
        self.height = height.max(1);
        glViewport(0, 0, self.width, self.height);
    }

    /// Draws one frame. Returns `true` when the error state changed since the last call.
    ///
    /// # Safety
    /// Must run on the thread that owns the current GL context.
    pub unsafe fn draw(&mut self) -> bool {
        if let Some(glsl) = self.pending_glsl.take() {
            match build_program(&glsl) {
                Ok(program) => {
                    if self.program != 0 {
                        glDeleteProgram(self.program);
                    }
                    self.use_program(program);
                    self.active_glsl = Some(glsl);
                    self.set_error(None);
                }
                Err(e) => self.set_error(Some(e)),
            }
        }

        glClearColor(0.0, 0.0, 0.0, 0.0);
        glClear(COLOR_BUFFER_BIT);

        if self.program != 0 && self.vbo != 0 && self.pos_attr >= 0 {
            // AGSL returns premultiplied color.
            glEnable(BLEND);
            glBlendFunc(ONE, ONE_MINUS_SRC_ALPHA);
            glUseProgram(self.program);
            if self.resolution_loc >= 0 {
                glUniform2f(self.resolution_loc, self.width as f32, self.height as f32);
            }
            self.apply_uniforms();

            glBindBuffer(ARRAY_BUFFER, self.vbo);
            glEnableVertexAttribArray(self.pos_attr as GLuint);
            glVertexAttribPointer(self.pos_attr as GLuint, 2, FLOAT, 0, 0, ptr::null());
            glDrawArrays(TRIANGLE_STRIP, 0, 4);
        }

        std::mem::take(&mut self.error_changed)
    }

    /// Frees the GL objects. Call on the render thread while the context is still current.
    ///
    /// # Safety
    /// Must run on the thread that owns the current GL context.
    pub unsafe fn release_gl(&mut self) {
        if self.program != 0 {
            glDeleteProgram(self.program);
            self.program = 0;
        }
        if self.vbo != 0 {
            glDeleteBuffers(1, &self.vbo);
            self.vbo = 0;
        }
    }

    unsafe fn use_program(&mut self, program: GLuint) {
        self.program = program;
        self.location_cache.clear();
        self.pos_attr = glGetAttribLocation(program, c"a_pos".as_ptr());
        let res = CString::new(RESOLUTION_UNIFORM).expect("constant has no NUL");
        self.resolution_loc = glGetUniformLocation(program, res.as_ptr());
    }

    unsafe fn apply_uniforms(&mut self) {
        for (name, value) in &self.uniforms {
            let program = self.program;
            let loc = *self.location_cache.entry(name.clone()).or_insert_with(|| {
                CString::new(name.as_str())
                    .map(|c| glGetUniformLocation(program, c.as_ptr()))
                    .unwrap_or(-1)
            });
            if loc < 0 {
                continue;
            }
            match value {
                UniformValue::Float(v) => match v.as_slice() {
                    [x] => glUniform1f(loc, *x),
                    [x, y] => glUniform2f(loc, *x, *y),
                    [x, y, z] => glUniform3f(loc, *x, *y, *z),
                    [x, y, z, w] => glUniform4f(loc, *x, *y, *z, *w),
                    _ => {}
                },
                UniformValue::Int(v) => match v.as_slice() {
                    [x] => glUniform1i(loc, *x),
                    [x, y] => glUniform2i(loc, *x, *y),
                    [x, y, z] => glUniform3i(loc, *x, *y, *z),
                    [x, y, z, w] => glUniform4i(loc, *x, *y, *z, *w),
                    _ => {}
                },
            }
        }
    }
}

unsafe fn info_log(len: GLint, read: impl FnOnce(GLsizei, *mut c_char)) -> String {
    let mut buf = vec![0u8; len.max(1) as usize];
    read(buf.len() as GLsizei, buf.as_mut_ptr() as *mut c_char);
    CStr::from_bytes_until_nul(&buf)
        .map(|s| s.to_string_lossy().trim().to_string())
        .unwrap_or_default()
}

unsafe fn compile(kind: GLenum, src: &str) -> Result<GLuint, String> {
    let c_src = CString::new(src).map_err(|_| "shader source contains a NUL byte".to_string())?;
    let shader = glCreateShader(kind);
    if shader == 0 {
        return Err("glCreateShader failed (no current GL context?)".into());
    }
    let ptr = c_src.as_ptr();
    glShaderSource(shader, 1, &ptr, ptr::null());
    glCompileShader(shader);

    let mut ok: GLint = 0;
    glGetShaderiv(shader, COMPILE_STATUS, &mut ok);
    if ok == 0 {
        let mut len: GLint = 0;
        glGetShaderiv(shader, INFO_LOG_LENGTH, &mut len);
        let log = info_log(len, |n, buf| {
            glGetShaderInfoLog(shader, n, ptr::null_mut(), buf)
        });
        glDeleteShader(shader);
        return Err(format!("GLSL compile failed: {log}"));
    }
    Ok(shader)
}

unsafe fn build_program(fragment_glsl: &str) -> Result<GLuint, String> {
    let vs = compile(VERTEX_SHADER, VERTEX_SHADER_SRC)?;
    let fs = match compile(FRAGMENT_SHADER, fragment_glsl) {
        Ok(fs) => fs,
        Err(e) => {
            glDeleteShader(vs);
            return Err(e);
        }
    };
    let program = glCreateProgram();
    glAttachShader(program, vs);
    glAttachShader(program, fs);
    glLinkProgram(program);
    glDeleteShader(vs);
    glDeleteShader(fs);

    let mut linked: GLint = 0;
    glGetProgramiv(program, LINK_STATUS, &mut linked);
    if linked == 0 {
        let mut len: GLint = 0;
        glGetProgramiv(program, INFO_LOG_LENGTH, &mut len);
        let log = info_log(len, |n, buf| {
            glGetProgramInfoLog(program, n, ptr::null_mut(), buf)
        });
        glDeleteProgram(program);
        return Err(format!("GLSL link failed: {log}"));
    }
    Ok(program)
}
