use criterion::{black_box, criterion_group, criterion_main, Criterion};
use dynamic_shaders::translate::translate;

const SMALL: &str = r#"
uniform float uTime;
uniform float2 uResolution;
half4 main(float2 fragCoord) {
    float2 uv = fragCoord / uResolution;
    return half4(uv, 0.5 + 0.5 * sin(uTime), 1.0);
}
"#;

const CAUSTICS: &str = include_str!("../../../shaders/caustics.agsl");

fn bench(c: &mut Criterion) {
    c.bench_function("translate/small", |b| {
        b.iter(|| translate(black_box(SMALL)).unwrap())
    });
    c.bench_function("translate/caustics", |b| {
        b.iter(|| translate(black_box(CAUSTICS)).unwrap())
    });
}

criterion_group!(benches, bench);
criterion_main!(benches);
