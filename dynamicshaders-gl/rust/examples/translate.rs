//! Prints the GLSL ES 1.00 the Android 7-12 renderer would compile for an AGSL file.
//!
//! cargo run --example translate -- ../../shaders/gradient.agsl
use dynamic_shaders::translate::translate;
use std::io::Read;

fn main() {
    let src = match std::env::args().nth(1) {
        Some(path) => std::fs::read_to_string(&path).unwrap_or_else(|e| panic!("{path}: {e}")),
        None => {
            let mut s = String::new();
            std::io::stdin().read_to_string(&mut s).expect("read stdin");
            s
        }
    };
    match translate(&src) {
        Ok(t) => print!("{}", t.glsl),
        Err(e) => {
            eprintln!("error: {e}");
            std::process::exit(1);
        }
    }
}
