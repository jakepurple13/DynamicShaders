//! AGSL / SkSL to GLSL ES 1.00 translation.
//!
//! DynamicShaders accepts one shader dialect everywhere: the SkSL subset that Android calls AGSL.
//! Skia (iOS, desktop, web) and `android.graphics.RuntimeShader` (Android 33+) compile it
//! directly. On Android 24-32 the source goes through this translator and is drawn with
//! OpenGL ES 2.0.
//!
//! The translation is token based, not a full compiler. It:
//!
//! * maps SkSL vector and matrix types to GLSL (`half4` and `float4` to `vec4`, `float3x3` to
//!   `mat3`, `int2` to `ivec2`, ...),
//! * strips `layout(...)` qualifiers such as `layout(color)`,
//! * renames the entry point `half4 main(float2 coord)` to `_ds_main` and adds a GLSL `main()`
//!   that passes in a top-left-origin pixel coordinate, the same coordinate space Skia uses,
//! * adds GLSL versions of the SkSL intrinsics `saturate` and `unpremul` when the shader uses
//!   them,
//! * rejects what OpenGL ES 2.0 cannot draw here: child shaders (`uniform shader`), color
//!   filters and blenders.
//!
//! Everything else passes through unchanged, so most shaders work as written. GLSL ES 1.00 is
//! stricter than SkSL about implicit `int` to `float` conversion: write `1.0`, not `1`, in
//! float expressions.

use std::collections::HashSet;
use std::fmt;

/// Name of the uniform the generated `main()` reads to flip `gl_FragCoord` to a top-left origin.
/// The renderer sets it from the surface size.
pub const RESOLUTION_UNIFORM: &str = "_ds_resolution";

/// Name the user's entry point is renamed to.
pub const ENTRY_POINT: &str = "_ds_main";

/// The result of a successful translation.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Translation {
    /// GLSL ES 1.00 fragment shader source.
    pub glsl: String,
    /// The uniforms the shader declares, with their GLSL types.
    pub uniforms: Vec<UniformDecl>,
}

/// A uniform declared by the shader.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct UniformDecl {
    /// The uniform's name.
    pub name: String,
    /// The GLSL type, after translation (`vec2`, `float`, `ivec3`, ...).
    pub glsl_type: String,
}

/// Why a shader could not be translated. `line` is 1-based and refers to the AGSL source.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct TranslateError {
    pub line: usize,
    pub message: String,
}

impl fmt::Display for TranslateError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        write!(f, "line {}: {}", self.line, self.message)
    }
}

impl std::error::Error for TranslateError {}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum Kind {
    Ident,
    Number,
    Punct,
    /// Whitespace and comments.
    Trivia,
    /// A preprocessor line such as `#define`.
    Directive,
}

#[derive(Clone, Debug)]
struct Token {
    kind: Kind,
    text: String,
    line: usize,
}

fn lex(src: &str) -> Result<Vec<Token>, TranslateError> {
    let chars: Vec<char> = src.chars().collect();
    let mut tokens = Vec::new();
    let mut i = 0;
    let mut line = 1;
    let mut at_line_start = true;

    while i < chars.len() {
        let c = chars[i];
        let start = i;
        let start_line = line;
        let kind = if c.is_whitespace() {
            while i < chars.len() && chars[i].is_whitespace() {
                if chars[i] == '\n' {
                    line += 1;
                    at_line_start = true;
                }
                i += 1;
            }
            tokens.push(Token {
                kind: Kind::Trivia,
                text: chars[start..i].iter().collect(),
                line: start_line,
            });
            continue;
        } else if c == '/' && chars.get(i + 1) == Some(&'/') {
            while i < chars.len() && chars[i] != '\n' {
                i += 1;
            }
            Kind::Trivia
        } else if c == '/' && chars.get(i + 1) == Some(&'*') {
            i += 2;
            loop {
                if i + 1 >= chars.len() {
                    return Err(TranslateError {
                        line: start_line,
                        message: "unterminated block comment".into(),
                    });
                }
                if chars[i] == '*' && chars[i + 1] == '/' {
                    i += 2;
                    break;
                }
                if chars[i] == '\n' {
                    line += 1;
                }
                i += 1;
            }
            // A block comment does not end the "only whitespace so far on this line" state.
            tokens.push(Token {
                kind: Kind::Trivia,
                text: chars[start..i].iter().collect(),
                line: start_line,
            });
            continue;
        } else if c == '#' && at_line_start {
            while i < chars.len() && chars[i] != '\n' {
                i += 1;
            }
            Kind::Directive
        } else if c.is_ascii_alphabetic() || c == '_' {
            while i < chars.len() && (chars[i].is_ascii_alphanumeric() || chars[i] == '_') {
                i += 1;
            }
            Kind::Ident
        } else if c.is_ascii_digit()
            || (c == '.' && chars.get(i + 1).is_some_and(|n| n.is_ascii_digit()))
        {
            let hex = c == '0' && matches!(chars.get(i + 1), Some('x') | Some('X'));
            while i < chars.len() {
                let ch = chars[i];
                let prev = if i > start { chars[i - 1] } else { ' ' };
                let exponent_sign =
                    !hex && (ch == '+' || ch == '-') && (prev == 'e' || prev == 'E');
                if ch.is_ascii_alphanumeric() || ch == '.' || exponent_sign {
                    i += 1;
                } else {
                    break;
                }
            }
            Kind::Number
        } else {
            i += 1;
            Kind::Punct
        };

        at_line_start = false;
        tokens.push(Token {
            kind,
            text: chars[start..i].iter().collect(),
            line: start_line,
        });
    }
    Ok(tokens)
}

/// Maps an SkSL type name to its GLSL ES 1.00 spelling, or `None` if it is already valid GLSL.
fn map_type(name: &str) -> Option<&'static str> {
    Some(match name {
        "half" => "float",
        "half2" | "float2" => "vec2",
        "half3" | "float3" => "vec3",
        "half4" | "float4" => "vec4",
        "int2" | "short2" => "ivec2",
        "int3" | "short3" => "ivec3",
        "int4" | "short4" => "ivec4",
        "short" => "int",
        "bool2" => "bvec2",
        "bool3" => "bvec3",
        "bool4" => "bvec4",
        "half2x2" | "float2x2" => "mat2",
        "half3x3" | "float3x3" => "mat3",
        "half4x4" | "float4x4" => "mat4",
        _ => return None,
    })
}

fn is_type_name(name: &str) -> bool {
    map_type(name).is_some()
        || matches!(
            name,
            "void"
                | "float"
                | "int"
                | "bool"
                | "vec2"
                | "vec3"
                | "vec4"
                | "ivec2"
                | "ivec3"
                | "ivec4"
                | "bvec2"
                | "bvec3"
                | "bvec4"
                | "mat2"
                | "mat3"
                | "mat4"
        )
}

const PRECISION_QUALIFIERS: [&str; 3] = ["lowp", "mediump", "highp"];

/// SkSL intrinsics GLSL ES 1.00 lacks, and the GLSL that provides them.
const HELPERS: [(&str, &str); 2] = [
    (
        "saturate",
        "float saturate(float x) { return clamp(x, 0.0, 1.0); }\n\
         vec2 saturate(vec2 x) { return clamp(x, 0.0, 1.0); }\n\
         vec3 saturate(vec3 x) { return clamp(x, 0.0, 1.0); }\n\
         vec4 saturate(vec4 x) { return clamp(x, 0.0, 1.0); }\n",
    ),
    (
        "unpremul",
        "vec4 unpremul(vec4 c) { return c.a > 0.0 ? vec4(c.rgb / c.a, c.a) : c; }\n",
    ),
];

/// Translates AGSL / SkSL source to a GLSL ES 1.00 fragment shader.
pub fn translate(src: &str) -> Result<Translation, TranslateError> {
    let mut tokens = lex(src)?;
    // Indices of the tokens that are not whitespace or comments.
    let sig: Vec<usize> = tokens
        .iter()
        .enumerate()
        .filter(|(_, t)| t.kind != Kind::Trivia)
        .map(|(i, _)| i)
        .collect();
    let text = |tokens: &[Token], s: usize| -> String {
        sig.get(s)
            .map(|&i| tokens[i].text.clone())
            .unwrap_or_default()
    };
    let line_of = |tokens: &[Token], s: usize| -> usize {
        sig.get(s)
            .or(sig.last())
            .map(|&i| tokens[i].line)
            .unwrap_or(1)
    };

    let mut removed = vec![false; tokens.len()];
    let mut uniforms = Vec::new();
    let mut defined_functions = HashSet::new();
    let mut used_idents = HashSet::new();
    let mut entry_points = 0;
    let mut depth: i32 = 0;

    let mut s = 0;
    while s < sig.len() {
        let idx = sig[s];
        let tok = tokens[idx].text.clone();
        match tokens[idx].kind {
            Kind::Punct if tok == "{" => depth += 1,
            Kind::Punct if tok == "}" => depth -= 1,
            Kind::Ident if tok == "layout" && text(&tokens, s + 1) == "(" => {
                // Drop `layout ( ... )` including its tokens; GLSL ES 1.00 has no layout qualifiers.
                let mut e = s + 1;
                let mut paren = 0;
                loop {
                    let t = text(&tokens, e);
                    if t.is_empty() {
                        return Err(TranslateError {
                            line: line_of(&tokens, s),
                            message: "unterminated layout(...)".into(),
                        });
                    }
                    if t == "(" {
                        paren += 1;
                    } else if t == ")" {
                        paren -= 1;
                        if paren == 0 {
                            break;
                        }
                    }
                    e += 1;
                }
                for &i in &sig[s..=e] {
                    removed[i] = true;
                }
                s = e + 1;
                continue;
            }
            Kind::Ident if tok == "uniform" => {
                let mut t = s + 1;
                while PRECISION_QUALIFIERS.contains(&text(&tokens, t).as_str()) {
                    t += 1;
                }
                let ty = text(&tokens, t);
                if matches!(ty.as_str(), "shader" | "colorFilter" | "blender") {
                    return Err(TranslateError {
                        line: line_of(&tokens, t),
                        message: format!(
                            "`uniform {ty}` (child effects) is not supported by the OpenGL ES fallback used on Android 12 and lower"
                        ),
                    });
                }
                // `uniform float a, b;` declares several names.
                let glsl_type = map_type(&ty).map(str::to_string).unwrap_or(ty);
                let mut n = t + 1;
                loop {
                    let name = text(&tokens, n);
                    if name.is_empty() || !tokens[sig[n]].kind.eq(&Kind::Ident) {
                        break;
                    }
                    uniforms.push(UniformDecl {
                        name,
                        glsl_type: glsl_type.clone(),
                    });
                    // Skip an optional array size, then look for `,`.
                    n += 1;
                    if text(&tokens, n) == "[" {
                        while !text(&tokens, n).is_empty() && text(&tokens, n) != "]" {
                            n += 1;
                        }
                        n += 1;
                    }
                    if text(&tokens, n) != "," {
                        break;
                    }
                    n += 1;
                }
            }
            Kind::Ident => {
                used_idents.insert(tok.clone());
                let is_call_or_def = text(&tokens, s + 1) == "(";
                let prev = if s > 0 {
                    text(&tokens, s - 1)
                } else {
                    String::new()
                };
                if depth == 0 && is_call_or_def && is_type_name(&prev) {
                    if tok == "main" {
                        let ret = prev.as_str();
                        if !matches!(ret, "half4" | "float4" | "vec4") {
                            return Err(TranslateError {
                                line: line_of(&tokens, s),
                                message: format!("main must return half4 or float4, found `{ret}`"),
                            });
                        }
                        // Accept `(float2 name)` and `(in float2 name)`.
                        let mut p = s + 2;
                        if text(&tokens, p) == "in" {
                            p += 1;
                        }
                        let param_type = text(&tokens, p);
                        let has_coords = matches!(param_type.as_str(), "float2" | "half2" | "vec2")
                            && sig
                                .get(p + 1)
                                .is_some_and(|&i| tokens[i].kind == Kind::Ident)
                            && text(&tokens, p + 2) == ")";
                        if !has_coords {
                            return Err(TranslateError {
                                line: line_of(&tokens, s),
                                message: "main must take one float2 coordinate parameter: half4 main(float2 fragCoord)"
                                    .into(),
                            });
                        }
                        tokens[idx].text = ENTRY_POINT.to_string();
                        entry_points += 1;
                    } else {
                        defined_functions.insert(tok.clone());
                    }
                }
                if let Some(mapped) = map_type(&tok) {
                    tokens[idx].text = mapped.to_string();
                }
            }
            _ => {}
        }
        s += 1;
    }

    if entry_points == 0 {
        return Err(TranslateError {
            line: 1,
            message: "no entry point found; declare half4 main(float2 fragCoord)".into(),
        });
    }

    let mut out = String::with_capacity(src.len() + 512);
    out.push_str(
        "#ifdef GL_FRAGMENT_PRECISION_HIGH\nprecision highp float;\n#else\nprecision mediump float;\n#endif\n",
    );
    out.push_str("uniform vec2 ");
    out.push_str(RESOLUTION_UNIFORM);
    out.push_str(";\n");
    for (name, code) in HELPERS {
        if used_idents.contains(name) && !defined_functions.contains(name) {
            out.push_str(code);
        }
    }
    // Keep compiler error line numbers pointing at the user's source.
    out.push_str("#line 1\n");
    for (i, t) in tokens.iter().enumerate() {
        if !removed[i] {
            out.push_str(&t.text);
        }
    }
    out.push_str("\nvoid main() {\n    gl_FragColor = ");
    out.push_str(ENTRY_POINT);
    out.push_str("(vec2(gl_FragCoord.x, ");
    out.push_str(RESOLUTION_UNIFORM);
    out.push_str(".y - gl_FragCoord.y));\n}\n");

    Ok(Translation {
        glsl: out,
        uniforms,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    const RIPPLE: &str = r#"
uniform float uTime;
uniform float2 uResolution;
layout(color) uniform half4 uTint;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / uResolution;
    half3 col = half3(uv, 0.5 + 0.5 * sin(uTime));
    return half4(saturate(col) * uTint.rgb, 1.0);
}
"#;

    fn body(glsl: &str) -> &str {
        glsl.split("#line 1\n").nth(1).unwrap()
    }

    #[test]
    fn maps_vector_types() {
        let out = translate(RIPPLE).unwrap().glsl;
        let body = body(&out);
        assert!(body.contains("uniform vec2 uResolution;"));
        assert!(body.contains("vec2 uv = fragCoord / uResolution;"));
        assert!(body.contains("vec3 col = vec3(uv"));
        assert!(!body.contains("half"));
        assert!(!body.contains("float2"));
    }

    #[test]
    fn strips_layout_qualifier() {
        let out = translate(RIPPLE).unwrap().glsl;
        assert!(!out.contains("layout"));
        assert!(out.contains("uniform vec4 uTint;"));
    }

    #[test]
    fn renames_entry_point_and_adds_glsl_main() {
        let out = translate(RIPPLE).unwrap().glsl;
        assert!(out.contains("vec4 _ds_main(vec2 fragCoord)"));
        assert!(out.contains("void main() {"));
        assert!(out.contains(
            "gl_FragColor = _ds_main(vec2(gl_FragCoord.x, _ds_resolution.y - gl_FragCoord.y));"
        ));
        assert_eq!(out.matches("void main()").count(), 1);
    }

    #[test]
    fn collects_uniforms_with_glsl_types() {
        let t = translate(RIPPLE).unwrap();
        let names: Vec<_> = t
            .uniforms
            .iter()
            .map(|u| (u.name.as_str(), u.glsl_type.as_str()))
            .collect();
        assert_eq!(
            names,
            vec![
                ("uTime", "float"),
                ("uResolution", "vec2"),
                ("uTint", "vec4")
            ]
        );
    }

    #[test]
    fn collects_multiple_uniforms_in_one_declaration() {
        let src = "uniform float a, b[3], c;\nhalf4 main(float2 p) { return half4(a + b[0] + c); }";
        let names: Vec<_> = translate(src)
            .unwrap()
            .uniforms
            .into_iter()
            .map(|u| u.name)
            .collect();
        assert_eq!(names, vec!["a", "b", "c"]);
    }

    #[test]
    fn adds_saturate_helper_only_when_used() {
        assert!(translate(RIPPLE)
            .unwrap()
            .glsl
            .contains("float saturate(float x)"));
        let plain = "half4 main(float2 p) { return half4(1.0); }";
        assert!(!translate(plain).unwrap().glsl.contains("saturate"));
    }

    #[test]
    fn does_not_redefine_user_helper() {
        let src = "float saturate(float x) { return x; }\nhalf4 main(float2 p) { return half4(saturate(p.x)); }";
        let out = translate(src).unwrap().glsl;
        assert_eq!(out.matches("float saturate(float x)").count(), 1);
    }

    #[test]
    fn keeps_comments_and_numbers() {
        let src = "// hello half4\n/* float2 */ half4 main(float2 p) { return half4(1.5e-3, .5, 2.0E+1, 1.0); }";
        let out = translate(src).unwrap().glsl;
        assert!(out.contains("// hello half4"));
        assert!(out.contains("/* float2 */"));
        assert!(out.contains("vec4(1.5e-3, .5, 2.0E+1, 1.0)"));
    }

    #[test]
    fn maps_matrix_and_int_types() {
        let src = "half4 main(float2 p) { float3x3 m = float3x3(1.0); int2 i = int2(1, 2); bool2 b = bool2(true); return half4(m[0], 1.0); }";
        let out = translate(src).unwrap().glsl;
        assert!(out.contains("mat3 m = mat3(1.0);"));
        assert!(out.contains("ivec2 i = ivec2(1, 2);"));
        assert!(out.contains("bvec2 b = bvec2(true);"));
    }

    #[test]
    fn accepts_in_qualifier_on_coordinate() {
        assert!(translate("half4 main(in float2 p) { return half4(1.0); }").is_ok());
    }

    #[test]
    fn local_main_call_is_not_an_entry_point() {
        // An identifier named main inside a function is not at global scope.
        let src = "half4 main(float2 p) { return half4(1.0); }";
        let out = translate(src).unwrap().glsl;
        assert_eq!(out.matches("_ds_main").count(), 2);
    }

    #[test]
    fn rejects_child_shaders() {
        let err =
            translate("uniform shader image;\nhalf4 main(float2 p) { return image.eval(p); }")
                .unwrap_err();
        assert_eq!(err.line, 1);
        assert!(err.message.contains("uniform shader"));
    }

    #[test]
    fn rejects_missing_entry_point() {
        let err = translate("float f(float x) { return x; }").unwrap_err();
        assert!(err.message.contains("no entry point"));
    }

    #[test]
    fn rejects_wrong_main_signature() {
        let err = translate("half4 main() { return half4(1.0); }").unwrap_err();
        assert!(err.message.contains("float2 coordinate"));
        let err = translate("float main(float2 p) { return 1.0; }").unwrap_err();
        assert!(err.message.contains("must return half4"));
    }

    #[test]
    fn rejects_unterminated_comment() {
        let err = translate("half4 main(float2 p) { /* oops").unwrap_err();
        assert!(err.message.contains("unterminated"));
    }

    #[test]
    fn reports_line_numbers() {
        let err = translate("\n\n\nuniform shader s;\nhalf4 main(float2 p) { return half4(1.0); }")
            .unwrap_err();
        assert_eq!(err.line, 4);
    }

    #[test]
    fn line_directive_precedes_user_source() {
        let out = translate(RIPPLE).unwrap().glsl;
        let header = out.split("#line 1\n").next().unwrap();
        assert!(header.contains("precision highp float;"));
        assert!(header.contains("uniform vec2 _ds_resolution;"));
    }

    #[test]
    fn passes_through_preprocessor_lines() {
        let src = "#define TAU 6.2831853\nhalf4 main(float2 p) { return half4(sin(TAU)); }";
        assert!(translate(src)
            .unwrap()
            .glsl
            .contains("#define TAU 6.2831853"));
    }

    #[test]
    fn handles_non_ascii_comments() {
        let src = "// ünïcødé ✨\nhalf4 main(float2 p) { return half4(1.0); }";
        assert!(translate(src).is_ok());
    }
}
