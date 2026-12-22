#!/usr/bin/env python3
"""Evaluate a local Qwen3-1.7B GGUF against held-out skill tests (raw JSON mode + strict Planner mode)."""
import argparse
import json
from pathlib import Path
import subprocess
import sys
import time
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from skill.planner import validate_intent, validate_steps
from skill.prompts import execution_prompt


def wait_ready(url: str, proc: subprocess.Popen, timeout: int = 90):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        if proc.poll() is not None:
            raise RuntimeError(f"llama-server exited early with code {proc.returncode}")
        try:
            with urlopen(url + "/health", timeout=2) as r:
                if r.status == 200:
                    return
        except OSError:
            time.sleep(0.25)
    raise RuntimeError("llama-server startup timeout")


def canonical(steps):
    return json.dumps(steps, ensure_ascii=False, sort_keys=True, separators=(",", ":"))


def run_raw_eval(url: str, alias: str, system_prompt: str, rows: list[dict]):
    exact = 0
    schema_ok = 0
    intent_ok = 0
    total_ms = 0.0
    failures = []
    for idx, row in enumerate(rows):
        payload = {
            "model": alias,
            "messages": [
                {"role": "system", "content": system_prompt},
                {"role": "user", "content": row["text"]},
            ],
            "response_format": {"type": "json_object"},
            "temperature": 0,
            "seed": 1147,
            "max_tokens": 384,
            "stream": False,
            "chat_template_kwargs": {"enable_thinking": False},
            "reasoning_budget": 0,
        }
        t0 = time.monotonic()
        req = Request(url + "/v1/chat/completions", data=json.dumps(payload, ensure_ascii=False).encode(),
                      headers={"Content-Type": "application/json"})
        raw = None
        err = None
        try:
            with urlopen(req, timeout=60) as resp:
                data = json.load(resp)
            ms = (time.monotonic() - t0) * 1000
            total_ms += ms
            raw = data["choices"][0]["message"]["content"]
            parsed = json.loads(raw)
            steps = validate_steps(parsed)
            schema_ok += 1
            validate_intent(row["text"], steps)
            intent_ok += 1
            if canonical(steps) == canonical(row["steps"]):
                exact += 1
            else:
                failures.append({"category": row["category"], "text": row["text"], "expected": row["steps"], "got": steps})
        except Exception as exc:
            ms = (time.monotonic() - t0) * 1000
            total_ms += ms
            err = str(exc)
            failures.append({"category": row["category"], "text": row["text"], "expected": row["steps"], "raw": raw, "error": err})
        if (idx + 1) % 25 == 0 or idx + 1 == len(rows):
            print(f"  [{idx+1}/{len(rows)}] exact={exact} schema={schema_ok} intent={intent_ok}", flush=True)
    n = len(rows)
    return {
        "n": n,
        "exact": exact,
        "exact_rate": round(exact / n, 4),
        "schema_ok": schema_ok,
        "schema_rate": round(schema_ok / n, 4),
        "intent_ok": intent_ok,
        "intent_rate": round(intent_ok / n, 4),
        "avg_ms": round(total_ms / n, 1),
        "sample_failures": failures[:25],
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--gguf", type=Path, required=True)
    parser.add_argument("--test-meta", type=Path, required=True)
    parser.add_argument("--system-prompt-file", type=Path, default=None)
    parser.add_argument("--port", type=int, default=18791)
    parser.add_argument("--ctx", type=int, default=4096)
    parser.add_argument("--alias", default="eval-qwen")
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()

    system_prompt = args.system_prompt_file.read_text(encoding="utf-8") if args.system_prompt_file else execution_prompt()
    rows = [json.loads(line) for line in args.test_meta.read_text(encoding="utf-8").splitlines() if line.strip()]
    url = f"http://127.0.0.1:{args.port}"
    log_path = args.out.with_suffix(".server.log")
    log_path.parent.mkdir(parents=True, exist_ok=True)
    cmd = [
        "/opt/homebrew/bin/llama-server",
        "-m", str(args.gguf),
        "--host", "127.0.0.1", "--port", str(args.port),
        "--alias", args.alias,
        "-c", str(args.ctx), "-ngl", "99", "--parallel", "1", "-t", "4",
        "--reasoning", "off", "--reasoning-budget", "0",
        "--chat-template-kwargs", '{"enable_thinking":false}',
        "--no-webui",
    ]
    with log_path.open("w", encoding="utf-8") as log:
        proc = subprocess.Popen(cmd, stdout=log, stderr=log)
        try:
            wait_ready(url, proc)
            print(f"Evaluating {args.gguf.name} on {len(rows)} held-out samples (RAW json_object mode)...", flush=True)
            report = {
                "gguf": str(args.gguf),
                "system_prompt_chars": len(system_prompt),
                "raw_json_mode": run_raw_eval(url, args.alias, system_prompt, rows),
            }
        finally:
            if proc.poll() is None:
                proc.terminate()
                try:
                    proc.wait(timeout=5)
                except subprocess.TimeoutExpired:
                    proc.kill()
                    proc.wait(timeout=2)
    args.out.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({k: v for k, v in report["raw_json_mode"].items() if k != "sample_failures"}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
