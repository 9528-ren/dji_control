"""Load a local dji_control PSDK profile without printing its values."""

import argparse
from configparser import ConfigParser
import json
from pathlib import Path


FIELDS = {
    "user_app_name": "USER_APP_NAME",
    "user_app_id": "USER_APP_ID",
    "user_app_key": "USER_APP_KEY",
    "user_app_license": "USER_APP_LICENSE",
    "user_dev_account": "USER_DEVELOPER_ACCOUNT",
    "user_baudrate": "USER_BAUD_RATE",
}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("config", type=Path)
    parser.add_argument("header", type=Path)
    args = parser.parse_args()
    config = ConfigParser(interpolation=None, strict=False)
    with args.config.open() as stream:
        config.read_file(stream)
    profiles = [section for section in config.values() if all(field in section for field in FIELDS)]
    if len(profiles) != 1:
        parser.error("Expected one section containing a complete SDK profile")
    values = {macro: profiles[0][key].strip().strip('"') for key, macro in FIELDS.items()}
    if any(not value or value.lower().startswith("your_") for value in values.values()):
        parser.error("SDK profile has empty or placeholder fields")
    args.header.chmod(0o600)
    args.header.write_text("".join(f"#define {key} {json.dumps(value, ensure_ascii=False)}\n"
                                   for key, value in values.items()))
    print("Loaded local dji_control application profile (values hidden)")
