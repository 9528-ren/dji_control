#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/../../../.."
src=output/ground_v10
out=output/ground_v11
q=deployment/rc_plus2/tests/ground_yield
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cp "$src"/{C/MsdkRuntime.java,FieldVision.java,B/burst.c,field_vision.py} "$tmp/"
for patchfile in "$q"/[EF]-*.patch; do patch -s -d "$tmp" -p1 <"$patchfile"; done
for file in FieldVision.java MsdkRuntime.java burst.c field_vision.py; do cmp "$tmp/$file" "$out/$file"; done
patch -s -d "$tmp" -p1 <"$q/G-field_vision.py.patch"
cmp "$tmp/field_vision.py" "$out/G/field_vision.py"
for patchfile in "$q"/H-test-*.patch; do patch -s -d "$tmp" -p1 <"$patchfile"; done
for file in FieldVision.java MsdkRuntime.java; do cmp "$tmp/$file" "$out/H/$file"; done
echo 'Verified E, F, G and H sources'
