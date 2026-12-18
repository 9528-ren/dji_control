#!/usr/bin/env python3
"""Build an offline merge patch/source archive using an explicit source allowlist."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import tarfile
import tempfile

ROOT = Path(__file__).resolve().parents[1]
BASE = 'b43b2689e518281b3ea7bbaf88a49b0e10b0ce86'


def source_files():
    skill = ROOT / 'skill'
    files = [p for p in skill.rglob('*') if p.is_file()
             and '__pycache__' not in p.parts and (p.suffix in ('.py', '.md', '.txt'))]
    files.append(Path(__file__).resolve())
    files.extend([ROOT/'script/start_web_demo.command', ROOT/'README.md'])
    files.append(ROOT/'script/verify_skill_planner.py')
    files.append(ROOT/'cfg/skill_planner.json')
    files.extend(p for p in (ROOT/'wwwroot/m3').rglob('*')
                 if p.is_file() and p.suffix in ('.html', '.js', '.cer'))
    files.extend(p for p in (ROOT/'prompts').rglob('*')
                 if p.is_file() and p.suffix in ('.txt', '.md', '.json'))
    return sorted(set(files))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, default=ROOT / 'dist/skills-upstream-20261217')
    args = parser.parse_args()
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=True)
    files = source_files()
    manifest = {'upstream': 'https://github.com/9528-ren/dji_control', 'branch': 'main', 'base_commit': BASE,
                'files': {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest() for p in files}}
    (output / 'manifest.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n')
    archive = output / 'skills-source.tar.gz'
    with tarfile.open(archive, 'w:gz') as tar:
        for source in files:
            tar.add(source, arcname=str(source.relative_to(ROOT)), recursive=False)
    with tempfile.TemporaryDirectory(prefix='skills-merge-') as temporary:
        staging = Path(temporary)
        for source in files:
            target = staging / source.relative_to(ROOT)
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(source, target)
        subprocess.run(['git', 'init', '-q', str(staging)], check=True)
        subprocess.run(['git', '-C', str(staging), 'add', '--intent-to-add', '.'], check=True)
        with (output / 'skills-main.patch').open('wb') as patch:
            subprocess.run(['git', '-C', str(staging), 'diff', '--binary', '--no-ext-diff'], stdout=patch, check=True)
    print(json.dumps({'files': len(files), 'patch': str(output / 'skills-main.patch'),
                      'archive': str(archive)}, ensure_ascii=False))


if __name__ == '__main__':
    main()
