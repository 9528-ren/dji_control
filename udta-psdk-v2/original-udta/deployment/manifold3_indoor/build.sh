#!/usr/bin/env bash
# Bundle project sources and one Gazebo recording. Run from the project root.
set -euo pipefail

if [[ $# -ne 2 || "$2" == *[!a-zA-Z0-9_.-]* || "$2" == . || "$2" == .. || -z "$2" ]]; then
    echo "Usage: bash deployment/manifold3_indoor/build.sh TRIAL_DIRECTORY PACKAGE_NAME" >&2
    exit 2
fi

sample="$1"
name="$2"
destination="output/deployment"
mkdir -p "$destination"
if [[ -e "$destination/$name.tar.gz" || -e "$destination/$name.tar.gz.sha256" ]]; then
    echo "Use a new package name: $name" >&2
    exit 2
fi
stage="$(mktemp -d "$destination/.indoor-build.XXXXXXXX")"
trap 'rm -rf -- "$stage"' EXIT
mkdir -p "$stage/$name/gazebo_indoor" "$stage/$name/sample"
cp gazebo_indoor/{guidance,closed_world,vehicle,world}.py "$stage/$name/gazebo_indoor/"
cp deployment/manifold3_indoor/{replay.py,probe.sh} "$stage/$name/"
cp docs/manifold3_indoor_bench.md "$stage/$name/README.md"
cp "$sample"/{manifest.json,replay_inputs.npz,replay_reference.jsonl} "$stage/$name/sample/"
tar -czf "$stage/$name.tar.gz" -C "$stage" "$name"
(cd "$stage" && sha256sum "$name.tar.gz" > "$name.tar.gz.sha256")
mv -- "$stage/$name.tar.gz" "$stage/$name.tar.gz.sha256" "$destination/"
printf '%s\n' "$destination/$name.tar.gz" "$destination/$name.tar.gz.sha256"
