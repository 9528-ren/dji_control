#!/bin/zsh
set -eu
project_dir="$(cd -- "$(dirname -- "$0")/.." && pwd)"
printf '%s\n' 'DJI Control 网页：http://127.0.0.1:18840/' '点击顶部「仿真模拟」或「开启3机仿真」启用离线 3D 物理与视觉仿真；Ctrl+C 停止网页服务。'
cd "$project_dir"
exec python3 -m skill.launch --port 18840
