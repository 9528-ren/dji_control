"""Read-only status bridge for an optional local DJI Assistant 2 simulator service."""
import json
from urllib.request import urlopen

DEFAULT_PORT = 18106

REASONS = {
    'assistant_not_connected': '本机桥接已连通，正在等待 DJI Assistant 2 启动。',
    'm400_not_connected': '已连接 DJI Assistant 2，尚未检测到通过 USB 连接的飞机。',
    'simulator_channel_connecting': '已连接 DJI Assistant 2，正在建立仿真状态通道。',
    'simulator_not_running': '已连接 DJI Assistant 2，请在软件中开启仿真模拟。',
    'simulator_frame_expired': '已连接 DJI Assistant 2，仿真已暂停或状态帧已过期。',
}


def assistant2_status(port=DEFAULT_PORT, *, timeout=0.5):
    if type(port) is not int or not 1024 <= port <= 65535:
        raise ValueError('invalid_port')
    endpoint = f'http://127.0.0.1:{port}/state'
    try:
        with urlopen(endpoint, timeout=timeout) as response:
            payload = json.load(response)
    except (OSError, ValueError):
        return {
            'bridge_online': False,
            'ready': False,
            'endpoint': endpoint,
            'reason': 'bridge_offline',
            'detail': (
                f'未检测到本机 Assistant 2 仿真桥接（127.0.0.1:{port}）。'
                '可直接先使用内置多机离线仿真，或在连接 DJI Assistant 2 后启动桥接服务。'
            ),
            'aircraft': None,
            'session_id': None,
            'age_ms': None,
            'state': None,
        }

    if not isinstance(payload, dict):
        return {
            'bridge_online': True,
            'ready': False,
            'endpoint': endpoint,
            'reason': 'invalid_payload',
            'detail': 'Assistant 2 桥接返回了无法解析的状态数据。',
            'aircraft': None,
            'session_id': None,
            'age_ms': None,
            'state': None,
        }

    reason = payload.get('reason')
    age_ms = payload.get('age_ms')
    state = payload.get('state')
    ready = (
        payload.get('ready') is True
        and isinstance(payload.get('session_id'), str)
        and type(age_ms) in (int, float)
        and 0 <= age_ms < 500
        and isinstance(state, dict)
    )
    if ready:
        detail = 'Assistant 2 仿真状态已就绪（实时状态帧正常更新）。'
    else:
        detail = REASONS.get(reason, 'Assistant 2 仿真未运行或状态帧已过期。')
    return {
        'bridge_online': True,
        'ready': ready,
        'endpoint': endpoint,
        'reason': 'ready' if ready else (reason if isinstance(reason, str) else 'simulator_not_running'),
        'detail': detail,
        'aircraft': payload.get('aircraft'),
        'session_id': payload.get('session_id') if ready else None,
        'age_ms': age_ms if type(age_ms) in (int, float) else None,
        'state': state if ready else None,
    }
