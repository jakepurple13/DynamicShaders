#!/usr/bin/env bash
# Assembles the GitHub Pages site into $1 (default: site-build):
#   /            site/ (landing page, docs, llms.txt)
#   /demo/       the Compose for Web (Wasm) sample
#   /api/...     Dokka API docs for both artifacts
#   /benchmarks.json   latest results, if bench/benchmarks.json exists
#   /skill/SKILL.md    the agent skill
# Build the inputs first:
#   ./gradlew :sample:webApp:wasmJsBrowserDistribution \
#     :dynamicshaders:dokkaGeneratePublicationHtml :dynamicshaders-gl:dokkaGeneratePublicationHtml
set -euo pipefail
OUT="${1:-site-build}"
rm -rf "$OUT"
mkdir -p "$OUT/demo" "$OUT/api" "$OUT/skill"

cp -R site/. "$OUT/"
cp -R sample/webApp/build/dist/wasmJs/productionExecutable/. "$OUT/demo/"
cp -R dynamicshaders/build/dokka/html "$OUT/api/dynamicshaders"
cp -R dynamicshaders-gl/build/dokka/html "$OUT/api/dynamicshaders-gl"
cp skills/dynamic-shaders/SKILL.md "$OUT/skill/SKILL.md"
cp shaders/*.agsl "$OUT/skill/" 2>/dev/null || true

# llms-full.txt: the index followed by the whole skill, for agents that read one file.
{ cat site/llms.txt; echo; echo "---"; echo; cat skills/dynamic-shaders/SKILL.md; } > "$OUT/llms-full.txt"

if [[ -f bench/benchmarks.json ]]; then cp bench/benchmarks.json "$OUT/benchmarks.json"; fi
touch "$OUT/.nojekyll"
echo "Site assembled in $OUT"
