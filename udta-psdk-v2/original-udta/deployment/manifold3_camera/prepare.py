"""Stage a camera-only derivative of the official Manifold 3 C example."""

import argparse
from pathlib import Path
import re
import shutil


def prepare(sdk, output):
    sample = sdk / "samples/sample_c"
    linux = sample / "platform/linux"
    application = linux / "manifold3/application"
    original = (application / "main.c").read_text()
    start = original.index("int main(int argc, char **argv)")
    end = original.index("static T_DjiReturnCode DjiUser_PrepareSystemEnvironment(void)\n{", start)
    monitor = original.index("static void *DjiUser_MonitorTask(void *argument)\n{", end)
    bootstrap = original[start:original.index("    /*!< Step 4:", start)]
    # Reject the SDK's placeholder configuration before initializing the platform.
    preflight = bootstrap.index("    /*!< Step 1:")
    fill = bootstrap.index("    /*!< Step 2:")
    core = bootstrap.index("    /*!< Step 3:")
    bootstrap = bootstrap[:preflight] + bootstrap[fill:core] + bootstrap[preflight:fill] + bootstrap[core:]
    bootstrap = bootstrap.replace('"PSDK_APPALIAS"', '"UDTA_CAMERA_CHECK"')
    bootstrap = bootstrap.replace('"PSDK12345678XX"', '"UDTACAM20261201"')
    signal_setup = bootstrap.index("    // attention:")
    bootstrap = bootstrap[:signal_setup] + bootstrap[bootstrap.index("    /*!< Step 2:", signal_setup):]
    bootstrap = bootstrap.replace(
        'USER_LOG_ERROR("Fill user info error, please check user info config");\n'
        '        return DJI_ERROR_SYSTEM_MODULE_CODE_SYSTEM_ERROR;',
        'fprintf(stderr, "PSDK application profile is missing or invalid; see dji_sdk_app_info.h.\\n");\n'
        '        return 2;',
    )
    camera_main = """    returnCode = DjiCore_ApplicationStart();
    if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
        USER_LOG_ERROR("Start SDK application failed: %#llx", (unsigned long long)returnCode);
        DjiCore_DeInit();
        return 3;
    }
    int status = Udta_RunLiveviewProbe(argc, argv);
    DjiCore_DeInit();
    return status;
}

"""
    output.mkdir(parents=True, exist_ok=False)
    app = output / "manifold3/application"
    app.mkdir(parents=True)
    helpers = original[end:monitor].replace(
        '!strcmp(USER_BAUD_RATE, "your_app_license")',
        '!strcmp(USER_APP_LICENSE, "your_app_license")',
    )
    # Match dji_control: these fields must remain C strings even when the
    # configuration value fills the nominal capacity of the SDK structure.
    helpers = re.sub(
        r"memcpy\(userInfo->(\w+), (USER_\w+),\s*"
        r"USER_UTIL_MIN\(sizeof\(userInfo->\1\), strlen\(\2\)\)\);",
        r"strncpy(userInfo->\1, \2, sizeof(userInfo->\1) - 1);",
        helpers,
    )
    (app / "main.c").write_text(
        original[:start] + "int Udta_RunLiveviewProbe(int argc, char **argv);\n\n"
        + bootstrap + camera_main + helpers
    )
    for name in ("dji_sdk_config.h", "dji_sdk_app_info.h"):
        shutil.copy2(application / name, app)
    shutil.copy2(Path(__file__).with_name("liveview_probe.c"), app)
    shutil.copytree(linux / "manifold3/hal", output / "manifold3/hal")
    shutil.copytree(linux / "common", output / "common")
    for header in (sample / "module_sample").rglob("*.h"):
        destination = output / "module_sample" / header.relative_to(sample / "module_sample")
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(header, destination)
    shutil.copytree(sdk / "psdk_lib/include", output / "include")
    shutil.copy2(sdk / "psdk_lib/lib/aarch64-linux-gnu-gcc/libpayloadsdk.a", output)
    shutil.copy2(Path(__file__).with_name("build_on_manifold.sh"), output)
    shutil.copy2(Path(__file__).with_name("load_profile.py"), output)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("sdk", type=Path)
    parser.add_argument("out", type=Path)
    args = parser.parse_args()
    prepare(args.sdk, args.out)
