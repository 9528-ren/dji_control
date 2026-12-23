"""Manage this project's verified Qwen and web service without changing other services."""
import argparse
import json
import os
from pathlib import Path
import shutil
import signal
import subprocess
import sys
import time
from urllib.parse import urlsplit
from urllib.request import urlopen

from .planner import Planner, ROOT, config, file_digest


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--port', type=int, default=18840)
    args = parser.parse_args()
    settings = config()
    if not settings.get('model_path'):
        raise SystemExit('请在 cfg/skill_planner.local.json 中设置已有GGUF文件的 model_path。')
    model = Path(settings['model_path']).expanduser().resolve()
    stat = model.stat()
    label = settings.get('model_label') or settings['model_alias']
    print(f'正在核对 {label} Q8_0 权重…', flush=True)
    if file_digest(str(model), stat.st_size, stat.st_mtime_ns) != settings['model_sha256']:
        raise SystemExit('模型SHA-256与配置权重不一致，未启动。')
    endpoint = urlsplit(settings['model_url'])
    if endpoint.scheme != 'http' or endpoint.hostname not in ('127.0.0.1', 'localhost') or not endpoint.port:
        raise SystemExit('自动启动仅支持本机回环HTTP模型地址。')
    runtime = ROOT/'log/skills'
    runtime.mkdir(parents=True, exist_ok=True)
    children, logs = [], []
    stopping = False

    def stop(*_):
        nonlocal stopping
        stopping = True

    signal.signal(signal.SIGTERM, stop)
    signal.signal(signal.SIGINT, stop)

    def spawn(command, filename):
        log = (runtime/filename).open('a')
        logs.append(log)
        process = subprocess.Popen(command, cwd=ROOT, stdout=log, stderr=log)
        children.append(process)
        return process

    try:
        try:
            with urlopen(settings['model_url']+'/health', timeout=2) as response:
                existing = json.load(response)
        except OSError:
            existing = None
        if existing is not None:
            if not Planner(settings).health()['ready']:
                raise RuntimeError('模型端口已被其他服务占用；不会替换已有进程。')
            print('复用已核验的本项目模型服务。', flush=True)
        else:
            executable = settings.get('llama_server') or shutil.which('llama-server')
            if not executable:
                raise RuntimeError('未找到 llama-server，请在本机配置 llama_server 路径。')
            spawn([executable, '-m', str(model), '--host', '127.0.0.1', '--port', str(endpoint.port),
                   '--alias', settings['model_alias'], '-c', str(settings['context_size']), '-ngl', '99',
                   '--parallel', '1', '-t', '4', '--reasoning', 'off', '--reasoning-budget', '0',
                   '--chat-template-kwargs', '{"enable_thinking":false}', '--no-webui'], 'qwen.log')
            deadline = time.monotonic()+90
            while not stopping and time.monotonic() < deadline:
                if children[-1].poll() is not None:
                    raise RuntimeError('模型启动失败，请查看 log/skills/qwen.log。')
                if Planner(settings).health()['ready']:
                    break
                time.sleep(.25)
            else:
                if stopping:
                    return
                raise RuntimeError('模型启动超时。')
        if stopping:
            return
        web = spawn([sys.executable, '-m', 'skill.server', '--port', str(args.port)], 'web.log')
        print(f'模型：{label} Q8_0，思考关闭\n网页：http://127.0.0.1:{args.port}/', flush=True)
        while not stopping:
            if any(process.poll() is not None for process in children):
                raise RuntimeError('模型或网页进程退出，请查看 log/skills/。')
            time.sleep(.25)
    finally:
        for process in reversed(children):
            if process.poll() is None:
                process.terminate()
        deadline = time.monotonic()+5
        for process in reversed(children):
            try:
                process.wait(timeout=max(.1, deadline-time.monotonic()))
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait(timeout=2)
        for log in logs:
            log.close()


if __name__ == '__main__':
    main()
