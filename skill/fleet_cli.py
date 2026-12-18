"""JSONL fleet skill entry point for an onboard computer or ground station."""
import argparse
import json
from pathlib import Path
import sys

from .fleet_runtime import FleetRuntime
from .upstream import SkillError, TrackClient


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--devices', type=Path, required=True,
                        help='Private JSON file: {"1":"ws://...:8766", "2":"ws://...:8766"}')
    args = parser.parse_args()
    clients = {}
    fleet = None
    try:
        urls = json.loads(args.devices.read_text())
        if not isinstance(urls, dict) or not urls or not set(urls) <= {'1', '2', '3'}:
            raise SkillError('invalid_device_config')
        for aircraft, url in urls.items():
            clients[int(aircraft)] = TrackClient.connect(url)
        fleet = FleetRuntime(clients)
        for line in sys.stdin:
            try:
                request = json.loads(line)
                operation = request.get('operation')
                if operation == 'preview':
                    result = fleet.preview(request['step'])
                elif operation == 'execute':
                    result = fleet.start(request['step'])
                elif operation == 'heartbeat':
                    result = fleet.heartbeat(request['lease_id'])
                elif operation == 'status':
                    result = fleet.state
                elif operation == 'stop':
                    result = fleet.stop()
                else:
                    raise SkillError('invalid_operation')
                packet = {'ok': True, 'result': result}
            except SkillError as error:
                packet = {'ok': False, 'error': error.code, 'detail': error.detail}
            except (ValueError, KeyError, TypeError, AttributeError):
                packet = {'ok': False, 'error': 'invalid_request'}
            print(json.dumps(packet, ensure_ascii=False, allow_nan=False), flush=True)
    except (SkillError, OSError, ValueError) as error:
        print(json.dumps({'ok': False, 'error': getattr(error, 'code', 'invalid_device_config')}), file=sys.stderr)
        return 1
    finally:
        if fleet:
            fleet.stop()
        for client in clients.values():
            client.close()
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
