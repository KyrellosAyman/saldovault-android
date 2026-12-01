"""Evaluate the publisher's quantized Jais ASR locally on the same frozen recordings."""
import argparse
import json
import os
from pathlib import Path
import subprocess
import time

from benchmark_voice_models import checked_inputs, file_hash, snapshot, summarize

REPO = "IFM/Jais-ASR-GGUF"
RUNTIME = "35999d101cf2233fc54f09c3c8d599da7303ce02"
DECODER = "Jais-ASR-Q4_K_M.gguf"
ENCODER = "mmproj-Jais-ASR-Q6_K.gguf"
PATCH = "llama.cpp-jais-asr.patch"
ADDRESS = "http://127.0.0.1:8080"


def prepare(repo):
    model, provenance = snapshot(REPO, [DECODER, ENCODER, PATCH])
    sha = file_hash(model / PATCH)
    subprocess.run(["git", "-C", str(repo), "apply", "--check", str(model / PATCH)], check=True)
    subprocess.run(["git", "-C", str(repo), "apply", str(model / PATCH)], check=True)
    subprocess.run(["cmake", "-S", str(repo), "-B", str(repo / "build"), "-DGGML_CUDA=OFF",
                    "-DLLAMA_BUILD_TESTS=OFF", "-DLLAMA_BUILD_UI=OFF", "-DLLAMA_USE_PREBUILT_UI=OFF",
                    "-DCMAKE_BUILD_TYPE=Release"], check=True)
    subprocess.run(["cmake", "--build", str(repo / "build"), "--target", "llama-server", "-j", "3"], check=True)
    provenance.update(runtime=RUNTIME, runtimePatchSha256=sha)
    return model, provenance


def await_server(server):
    for _ in range(90):
        if server.poll() is not None:
            raise RuntimeError(f"Jais server exited at startup with {server.returncode}")
        check = subprocess.run(["curl", "--fail", "--silent", "--max-time", "2", ADDRESS + "/health"],
                               capture_output=True)
        if check.returncode == 0:
            return
        time.sleep(1)
    raise TimeoutError("The local Jais server never reported readiness")


def run(root, rows, model, runtime, output):
    threads = min(4, os.cpu_count() or 1)
    transcripts = {}
    with (output / "local-runtime.log").open("w", encoding="utf-8") as log:
        server = subprocess.Popen([str(runtime / "build/bin/llama-server"), "-m", str(model / DECODER),
                                   "--mmproj", str(model / ENCODER), "--host", "127.0.0.1", "--port", "8080",
                                   "--threads", str(threads), "--ctx-size", "4096", "--parallel", "1", "-n", "256"],
                                  stdout=log, stderr=subprocess.STDOUT)
        try:
            await_server(server)
            with (output / "progress.jsonl").open("w", encoding="utf-8") as progress:
                for row in rows:
                    name = row["file"]
                    started = time.monotonic()
                    reply = subprocess.run(["curl", "--silent", "--show-error", "--fail-with-body", "--max-time", "180",
                                            ADDRESS + "/v1/audio/transcriptions", "-F", "file=@" + str(root / name)],
                                           capture_output=True, text=True)
                    if reply.returncode != 0:
                        result = {"text": "", "error": reply.stderr.strip() or "Local inference failed"}
                    else:
                        content = json.loads(reply.stdout)
                        result = {"text": content["text"].strip()}
                    result["elapsedSeconds"] = time.monotonic() - started
                    transcripts[name] = result
                    progress.write(json.dumps({"file": name, **result}, ensure_ascii=False) + "\n")
                    progress.flush()
                    print(f"Completed {len(transcripts)}/{len(rows)} recordings", flush=True)
        finally:
            if server.poll() is None:
                server.terminate()
                try:
                    server.wait(timeout=15)
                except subprocess.TimeoutExpired:
                    server.kill()
                    server.wait()
    return transcripts


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inputs", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("runtime", type=Path)
    args = parser.parse_args()
    inputs, output, runtime = args.inputs.resolve(), args.output.resolve(), args.runtime.resolve()
    rows = checked_inputs(inputs)
    output.mkdir(parents=True, exist_ok=True)
    model, provenance = prepare(runtime)
    provenance["manifestSha256"] = file_hash(inputs / "manifest.json")
    (output / "provenance.json").write_text(json.dumps(provenance, indent=2) + "\n", encoding="utf-8")
    transcripts = run(inputs, rows, model, runtime, output)
    results = summarize(rows, transcripts)
    for name, value in (("outputs", transcripts), ("metrics", results)):
        (output / (name + ".json")).write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(results, indent=2), flush=True)


if __name__ == "__main__":
    main()
