#!/usr/bin/env bash
set -eu
uname -smr
if [[ -r /etc/os-release ]]; then
    sed -n '/^PRETTY_NAME=/p' /etc/os-release
fi
if [[ -r /etc/nv_tegra_release ]]; then
    sed -n '1p' /etc/nv_tegra_release
fi
df -h .
"${PYTHON:-python3}" - <<'PY'
import platform
print("Python", platform.python_version(), flush=True)
import numpy
import scipy
from scipy import ndimage
from scipy.spatial.transform import Rotation

assert ndimage.label(numpy.ones((2, 2), dtype=bool))[1] == 1
assert numpy.allclose(Rotation.from_quat([0, 0, 0, 1]).as_matrix(), numpy.eye(3))
print("NumPy", numpy.__version__, "SciPy", scipy.__version__)
print("Indoor replay dependencies OK")
PY
