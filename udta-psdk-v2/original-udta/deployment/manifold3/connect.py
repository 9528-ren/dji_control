#!/usr/bin/env python3
"""识别 Linux 上的 DJI USB 网卡，或通过已确认的板端 IPv4 使用 SSH。"""
import argparse
import ipaddress
import os
from pathlib import Path
import subprocess


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('address', nargs='?', type=ipaddress.IPv4Address,
                        help='妙算 3 的实际 IP，例如从扩展坞所在路由器的 DHCP 租约取得')
    parser.add_argument('--user', default='dji', help='板端 SSH 用户名')
    parser.add_argument('--check', action='store_true', help='登录后只读取主机名、架构和板卡型号')
    args = parser.parse_args()
    if args.check and args.address is None:
        parser.error('--check 需要板端 IP')
    found = False
    for interface in sorted(Path('/sys/class/net').iterdir()):
        device = (interface / 'device').resolve()
        for parent in device.parents:
            vendor = parent / 'idVendor'
            if vendor.is_file() and vendor.read_text().strip().lower() == '2ca3':
                driver = (device / 'driver').resolve().name
                print(f'DJI USB 网卡 {interface.name}，驱动 {driver}', flush=True)
                subprocess.run(['ip', '-br', '-4', 'addr', 'show', 'dev', interface.name], check=True)
                found = True
                break
    if not found:
        print('当前未发现 DJI USB 网卡。', flush=True)
    if args.address is None:
        print('登录需要妙算 3 的实际 IP。用 --check 板端IP 可验证登录。')
        return
    address = str(args.address)
    subprocess.run(['ip', '-4', 'route', 'get', address], check=True)
    command = ['ssh', '-o', 'ConnectTimeout=6', '-o', 'ForwardAgent=no', '-l', args.user, address]
    if args.check:
        command.append("hostname && uname -m && { if test -r /proc/device-tree/model; then tr -d '\\000' </proc/device-tree/model; echo; fi; }")
    os.execvp('ssh', command)


if __name__ == '__main__':
    main()
