#!/usr/bin/env python3
"""Collects benchmark results into one JSON file and a Markdown summary.

Reads whatever exists of:
  * Rust criterion:       dynamicshaders-gl/rust/target/criterion/**/new/{benchmark,estimates}.json
  * kotlinx-benchmark:    benchmarks/jvm/build/reports/benchmarks/**/*.json (JMH format)
  * androidx benchmark:   **/*benchmarkData.json

Usage: collect-benchmarks.py <root> <out.json> <out.md>
"""
import datetime
import glob
import json
import os
import sys


def rust(root):
    rows = []
    for est in glob.glob(f"{root}/dynamicshaders-gl/rust/target/criterion/**/new/estimates.json", recursive=True):
        meta_file = os.path.join(os.path.dirname(est), "benchmark.json")
        name = json.load(open(meta_file))["full_id"] if os.path.exists(meta_file) else est
        ns = json.load(open(est))["mean"]["point_estimate"]
        rows.append({"suite": "Rust (host)", "name": name, "value": ns / 1000, "unit": "us"})
    return rows


def jvm(root):
    rows = []
    for f in glob.glob(f"{root}/benchmarks/jvm/build/reports/benchmarks/**/*.json", recursive=True):
        for b in json.load(open(f)):
            params = ", ".join(f"{k}={v}" for k, v in (b.get("params") or {}).items())
            name = b["benchmark"].rsplit(".", 2)
            name = ".".join(name[-2:]) + (f" ({params})" if params else "")
            m = b["primaryMetric"]
            rows.append({"suite": "JVM / Skia", "name": name, "value": m["score"], "unit": m["scoreUnit"].replace("/op", "")})
    return rows


def android(root):
    rows = []
    for f in glob.glob(f"{root}/**/*benchmarkData.json", recursive=True):
        data = json.load(open(f))
        device = data.get("context", {}).get("build", {}).get("model", "device")
        for b in data["benchmarks"]:
            rows.append({
                "suite": f"Android ({device})",
                "name": b["name"],
                "value": b["metrics"]["timeNs"]["median"] / 1000,
                "unit": "us",
            })
    return rows


def main():
    root, out_json, out_md = sys.argv[1:4]
    rows = rust(root) + jvm(root) + android(root)
    result = {
        "generated": datetime.datetime.now(datetime.timezone.utc).isoformat(timespec="seconds"),
        "commit": os.environ.get("GITHUB_SHA", ""),
        "results": sorted(rows, key=lambda r: (r["suite"], r["name"])),
    }
    json.dump(result, open(out_json, "w"), indent=2)
    with open(out_md, "w") as md:
        md.write("| Suite | Benchmark | Time |\n|---|---|---:|\n")
        for r in result["results"]:
            md.write(f"| {r['suite']} | `{r['name']}` | {r['value']:.1f} {r['unit']} |\n")
    print(f"{len(rows)} results")


if __name__ == "__main__":
    main()
