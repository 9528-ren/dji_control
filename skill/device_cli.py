"""JSONL device entry point, from the project root: python3 -m skill.device_cli --help."""
import argparse
import json
import os
import sys

from .runtime import RuntimeSkills
from .upstream import SkillError, TrackClient


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--url', default=os.environ.get('DJI_SKILL_WS_URL'))
    parser.add_argument('--aircraft-id', type=int, choices=(1, 2, 3), required=True)
    args = parser.parse_args()
    if not args.url:
        parser.error('Set DJI_SKILL_WS_URL or --url to the upstream NetBridge WebSocket.')
    try:
        client = TrackClient.connect(args.url)
    except SkillError as error:
        print(json.dumps({'ok': False, 'error': error.code}), file=sys.stderr)
        return 1
    runtime = RuntimeSkills(client, aircraft_id=args.aircraft_id)
    try:
        for line in sys.stdin:
            try:
                request = json.loads(line)
                if not isinstance(request, dict):
                    raise SkillError('invalid_request')
                op = request.get('operation', 'execute')
                if op == 'execute':
                    result = runtime.execute(request['step'], session_id=request['session_id'],
                                             request_id=request.get('request_id'))
                elif op == 'heartbeat':
                    result = runtime.heartbeat(request['session_id'], request['lease_id'])
                elif op == 'status':
                    result = {'vision': runtime.vision.status(), 'preset': runtime.preset.status()}
                else:
                    raise SkillError('invalid_operation')
                packet = {'ok': True, 'result': result}
            except SkillError as error:
                packet = {'ok': False, 'error': error.code, 'detail': error.detail}
            except (ValueError, KeyError, TypeError):
                packet = {'ok': False, 'error': 'invalid_request'}
            print(json.dumps(packet, ensure_ascii=False), flush=True)
    finally:
        # Do not replay a stop on shutdown or renew ownership without operator input.
        client.close()
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
