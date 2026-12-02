#!/usr/bin/env bash
set -euo pipefail

runtime=af4ea6d44ebf23ab6b70b6d698b8bb50d2ec3982
checkpoint=3ad86468bf0efa9e1c910a084c47e53cab3b3cc3
script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
output="$(realpath -m -- "${1:?expected the output GGUF path}")"
temp="$(mktemp -d)"
trap 'rm -rf -- "$temp"' EXIT

git -C "$temp" init --quiet
git -C "$temp" fetch --no-tags --depth 1 https://github.com/handy-computer/transcribe.cpp.git "$runtime"
git -C "$temp" checkout --quiet --detach FETCH_HEAD
test "$(git -C "$temp" rev-parse HEAD)" = "$runtime"
git -C "$temp" apply "$script_dir/native.patch"
mkdir "$temp/model"
base="https://huggingface.co/bnsaid/sawt-asr-ar-en-2b-v1/resolve/$checkpoint"
for name in config.json generation_config.json tokenizer.json model.safetensors; do
    for attempt in 1 2; do
        if curl -fsSL --connect-timeout 20 --max-time 750 --continue-at - --output "$temp/model/$name" "$base/$name"; then
            break
        fi
        test "$attempt" = 1
    done
done
(
    cd "$temp/model"
    printf '%s  %s\n' ada47dab05441fc5edd2f663cc5799cf7335be44589a906a763cde3afdd04cc3 model.safetensors |
        sha256sum -c
)
python3 "$temp/scripts/convert-cohere.py" "$temp/model" "$temp/sawt.gguf" --repo-id bnsaid/sawt-asr-ar-en-2b-v1
test "$(stat -c %s "$temp/sawt.gguf")" = 2552059904
(
    cd "$temp"
    printf '%s  %s\n' 2cbe8b4431e5c70640c14b97894a577c3cdb94a051f3ce97763143e2bd84aa67 sawt.gguf |
        sha256sum -c
)
mv -- "$temp/sawt.gguf" "$output"
