//! Every shader in the repository's `shaders/` folder must translate, and, when
//! `glslangValidator` is installed (CI installs it), the GLSL must compile as GLSL ES 1.00.

use dynamic_shaders::translate::translate;
use std::path::{Path, PathBuf};
use std::process::Command;

fn sample_shaders() -> Vec<PathBuf> {
    let dir = Path::new(env!("CARGO_MANIFEST_DIR")).join("../../shaders");
    let mut files: Vec<_> = std::fs::read_dir(&dir)
        .unwrap_or_else(|e| panic!("cannot read {}: {e}", dir.display()))
        .map(|e| e.unwrap().path())
        .filter(|p| p.extension().is_some_and(|x| x == "agsl"))
        .collect();
    files.sort();
    assert!(!files.is_empty(), "no .agsl files in {}", dir.display());
    files
}

fn glslang() -> Option<String> {
    let bin = std::env::var("GLSLANG_VALIDATOR").unwrap_or_else(|_| "glslangValidator".into());
    Command::new(&bin)
        .arg("--version")
        .output()
        .ok()
        .filter(|o| o.status.success())
        .map(|_| bin)
}

#[test]
fn all_sample_shaders_translate() {
    for path in sample_shaders() {
        let src = std::fs::read_to_string(&path).unwrap();
        if let Err(e) = translate(&src) {
            panic!("{}: {e}", path.display());
        }
    }
}

#[test]
fn translated_samples_are_valid_glsl_es_100() {
    let Some(bin) = glslang() else {
        eprintln!("glslangValidator not found; skipping GLSL validation");
        return;
    };
    let out_dir = Path::new(env!("CARGO_TARGET_TMPDIR")).join("glsl");
    std::fs::create_dir_all(&out_dir).unwrap();
    for path in sample_shaders() {
        let glsl = translate(&std::fs::read_to_string(&path).unwrap())
            .unwrap()
            .glsl;
        let file = out_dir
            .join(path.file_stem().unwrap())
            .with_extension("frag");
        std::fs::write(&file, format!("#version 100\n{glsl}")).unwrap();
        let result = Command::new(&bin).arg(&file).output().unwrap();
        assert!(
            result.status.success(),
            "{} did not compile as GLSL ES 1.00:\n{}\n--- GLSL ---\n{glsl}",
            path.display(),
            String::from_utf8_lossy(&result.stdout)
        );
    }
}
