#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")"
"${CC:-gcc}" -std=gnu99 -D_GNU_SOURCE -DSYSTEM_ARCH_LINUX -DPLATFORM_ARCH_aarch64=1 \
    -pthread -Iinclude -Imodule_sample -Icommon -Imanifold3/application \
    manifold3/application/{main,liveview_probe}.c manifold3/hal/hal_usb_bulk.c \
    common/osal/{osal,osal_fs,osal_socket}.c \
    libpayloadsdk.a -lm -ldl -o udta_4e_liveview_probe
