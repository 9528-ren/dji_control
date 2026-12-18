"""Protocol/ownership tests; never connect to a DJI device."""
import copy
import queue
import threading
import time
import unittest

from skill import PRESET_SKILLS, RuntimeSkills, SkillError, plan_schema, upstream_valid_call
from skill.preset_catalog import COMMANDS, valid_call as preset_valid_call
from skill.upstream import TrackClient, parse_detection
from skill.visual_catalog import call_nodes


class FakeController:
    def __init__(self):
        self.calls = []
        self.errors = {}
        self.clock = 10.0
        self.snapshot_value = parse_detection('VDET,123,1,0,1920,1080,1,7,0,5000,5000,2000,3500,90', self.clock)
        self.status = ['123', '1', '1', '1', '7', '', '5']

    def request(self, verb, *args):
        self.calls.append((verb, *args))
        if verb in self.errors:
            raise SkillError(self.errors[verb])
        if verb == 'FOLLOW_STAT':
            return self.status.copy()
        if verb == 'FOLLOW_START':
            return ['QUEUED', str(args[1])]
        if verb == 'FOLLOW_PING':
            return []
        if verb == 'VOICE':
            if args == ('STATUS',):
                return ['VOICE1', 'IDLE', '-', '-']
            return ['VOICE1', 'HOLDING' if args[0] == 'STOP' else 'PREPARING', args[1], '-']
        return ['QUEUED']

    def snapshot(self):
        return self.snapshot_value

    def clear_snapshot(self):
        self.snapshot_value = None


class TestDevice(unittest.TestCase):
    def setUp(self):
        self.client = FakeController()
        self.runtime = RuntimeSkills(self.client, clock=lambda: self.client.clock)

    def execute(self, name, **args):
        return self.runtime.execute({'skill': name, 'args': args}, session_id='alice')

    def assertCode(self, code, function, *args, **kwargs):
        with self.assertRaises(SkillError) as result:
            function(*args, **kwargs)
        self.assertEqual(result.exception.code, code)

    def test_visual_bounds_and_required_heading_match_schema(self):
        recon = next(node for node in call_nodes() if node['properties']['skill']['enum'] == ['directional_recon'])
        self.assertEqual(recon['properties']['args']['required'], ['heading_deg'])
        for args in ({}, {'heading_deg': 360}, {'heading_deg': True}, {'heading_deg': float('nan')},
                     {'heading_deg': 10**500}, {'heading_deg': 0, 'speed_mps': 2.1}):
            self.assertFalse(upstream_valid_call({'skill': 'directional_recon', 'args': args}))
            self.assertCode('invalid_skill_call', self.execute, 'directional_recon', **args)
        self.assertEqual(self.client.calls, [])

    def test_detect_on_off_map_to_real_verbs(self):
        self.execute('person_detect')
        self.execute('person_detect', enabled=False)
        self.assertEqual(self.client.calls, [('FOLLOW_DETECT',), ('FOLLOW_DETECT_STOP',)])
        self.assertIsNone(self.client.snapshot())

    def test_follow_pins_epoch_target_and_our_defaults(self):
        result = self.execute('person_follow')
        self.assertEqual(self.client.calls[-1], ('FOLLOW_START', 123, 7, '0.5', '0.35'))
        self.assertTrue(result['accepted'])
        self.assertFalse(result['completed'])
        self.assertIn('lease_id', result)

    def test_follow_explicit_settings(self):
        self.execute('person_follow', target_id=7, speed_mps=1.2, height_fraction=0.4)
        self.assertEqual(self.client.calls[-1], ('FOLLOW_START', 123, 7, '1.2', '0.4'))

    def test_disabled_initial_vision_status_allows_epoch_zero_but_not_active_zero(self):
        self.client.status=['0','0','0','0','0','-','0']
        self.assertFalse(self.runtime.vision.status()['running'])
        self.client.status[1]='1'
        self.assertCode('invalid_status',self.runtime.vision.status)

    def test_multiple_people_require_id_and_do_not_autoselect(self):
        self.client.snapshot_value = parse_detection(
            'VDET,123,2,0,1920,1080,2,7,0,5000,5000,2000,3500,90,8,0,6000,5000,2000,3500,80', 10)
        self.assertCode('target_id_required', self.execute, 'person_follow')
        self.assertNotIn('FOLLOW_START', [c[0] for c in self.client.calls])
        self.execute('person_follow', target_id=8)
        self.assertEqual(self.client.calls[-1][2], 8)

    def test_stale_epoch_age_and_absent_target_rejected(self):
        original = self.client.snapshot_value
        for snapshot in (None, parse_detection('VDET,124,1,0,1,1,0', 10),
                         parse_detection('VDET,123,1,1201,1,1,0', 10)):
            self.client.snapshot_value = snapshot
            self.assertCode('fresh_target_required', self.execute, 'person_follow')
        self.client.snapshot_value = original
        self.client.clock = 11.3
        self.assertCode('fresh_target_required', self.execute, 'person_follow')
        self.client.clock = 10
        self.assertCode('target_not_found', self.execute, 'person_follow', target_id=99)
        self.client.status[2] = '0'
        self.assertCode('follow_not_ready', self.execute, 'person_follow')

    def test_recon_uses_real_heading_and_defaults(self):
        self.execute('directional_recon', heading_deg=135)
        self.assertEqual(self.client.calls, [('FOLLOW_RECON', '135', '0.5', '0.35')])

    def test_stop_attempts_both_commands_on_partial_failure_and_clears_owner(self):
        lease = self.execute('person_follow')['lease_id']
        self.client.errors['FOLLOW_STOP'] = 'stop_pending'
        self.assertCode('stop_unconfirmed', self.execute, 'visual_stop')
        self.assertEqual(self.client.calls[-2:], [('FOLLOW_STOP',), ('FOLLOW_DETECT_STOP',)])
        self.assertCode('not_owner', self.runtime.heartbeat, 'alice', lease)

    def test_owner_and_expired_generation_do_not_ping(self):
        lease = self.execute('person_follow')['lease_id']
        self.assertCode('not_owner', self.runtime.heartbeat, 'bob', lease)
        self.assertCode('not_owner', self.runtime.heartbeat, 'alice', 'old-generation')
        self.assertEqual(self.runtime.heartbeat('alice', lease), {'renewed': True})
        self.client.clock += 3
        self.assertCode('lease_expired', self.runtime.heartbeat, 'alice', lease)
        self.assertEqual([c[0] for c in self.client.calls].count('FOLLOW_PING'), 1)

    def test_backend_failure_or_finished_follow_has_no_lease(self):
        self.client.errors['FOLLOW_RECON'] = 'busy'
        self.assertCode('busy', self.execute, 'directional_recon', heading_deg=0)
        self.assertCode('not_owner', self.runtime.heartbeat, 'alice', 'any')
        lease = self.execute('person_follow')['lease_id']
        self.client.status[3] = '0'
        self.assertCode('follow_inactive', self.runtime.heartbeat, 'alice', lease)
        self.assertNotIn('FOLLOW_PING', [c[0] for c in self.client.calls])

    def test_all_seven_scripts_use_strict_voice_and_stable_request_id(self):
        request_id = 'a' * 32
        for name, command in COMMANDS.items():
            with self.subTest(name=name):
                args = {'role': 1} if name == 'flight_depart' else {}
                result = self.runtime.execute({'skill': name, 'args': args}, session_id='alice', request_id=request_id)
                expected = ('VOICE', command, request_id, 1) if args else ('VOICE', command, request_id)
                self.assertEqual(self.client.calls[-1], expected)
                self.assertEqual(result['request_id'], request_id)
        self.assertFalse(any(c[0] == 'VOICE_LATEST' for c in self.client.calls))

    def test_normalized_planner_node_is_executable_but_conflicting_op_is_not(self):
        step = {'op': 'flight_prepare', 'skill': 'flight_prepare', 'args': {}, 'ids': [1]}
        result = self.runtime.execute(step, session_id='alice')
        self.assertTrue(result['accepted'])
        self.assertCode('invalid_skill_call', self.runtime.execute,
                        {**step, 'op': 'flight_stop'}, session_id='alice')

    def test_stage_rejection_never_inserts_earlier_flight_phases(self):
        self.client.errors['VOICE'] = 'need_prepare'
        self.assertCode('need_prepare', self.execute, 'flight_ascend')
        self.assertEqual(len(self.client.calls), 1)
        self.assertEqual(self.client.calls[0][:2], ('VOICE', 'ASCEND'))

    def test_voice_status_is_observational_and_mismatch_is_rejected(self):
        status = self.runtime.preset.status()
        self.assertEqual(status['stage'], 'IDLE')
        self.assertFalse(status['completed'])
        from skill.runtime import PresetFlightControl
        self.assertCode('voice_request_mismatch', PresetFlightControl._parse,
                        ['VOICE1', 'COMPLETE', 'a' * 32, '-'], 'b' * 32)

    def test_preset_role_and_cross_aircraft_rejected_before_io(self):
        self.assertFalse(preset_valid_call({'skill': 'flight_depart', 'args': {}}))
        self.assertCode('invalid_skill_call', self.execute, 'flight_depart')
        self.assertCode('wrong_aircraft_role', self.execute, 'flight_depart', role=2)
        for ids in ([2], [1, 2], [True], '1'):
            self.assertCode('wrong_aircraft', self.runtime.execute,
                            {'skill': 'flight_prepare', 'args': {}, 'ids': ids}, session_id='alice')
        self.assertEqual(self.client.calls, [])

    def test_schema_opens_visual_and_preset_skills_without_mutation(self):
        schema = plan_schema()
        names = {node['properties']['skill']['enum'][0] for node in schema['properties']['steps']['items']['anyOf'] if 'skill' in node['properties']}
        self.assertEqual(names, {'person_detect', 'person_follow', 'directional_recon', 'visual_stop', *PRESET_SKILLS})
        before = copy.deepcopy(call_nodes())
        stop = plan_schema(only_stop=True)
        self.assertEqual(call_nodes(), before)
        names = {node['properties']['skill']['enum'][0] for node in stop['properties']['steps']['items']['anyOf']}
        self.assertEqual(names, {'person_detect', 'visual_stop'})


class FakeSocket:
    def __init__(self, handler):
        self.handler = handler
        self.incoming = queue.Queue()
        self.sent = []

    def send(self, packet):
        self.sent.append(packet)
        self.handler(self, packet)

    def recv(self):
        return self.incoming.get(timeout=2)

    def shutdown(self):
        self.incoming.put('')


class TestTransport(unittest.TestCase):
    def test_interleaved_batched_fragmented_lines_match_request_id(self):
        def handler(ws, packet):
            rid = packet.split(',')[1]
            ws.incoming.put('TRK,other,ERROR:busy\nHB\nVDET,123,1,0,1920,1080,0\nTRK,' + rid + ',OK,QUE')
            ws.incoming.put('UED\n')
        ws = FakeSocket(handler)
        client = TrackClient(ws, timeout=.1)
        try:
            self.assertEqual(client.request('FOLLOW_DETECT'), ['QUEUED'])
            self.assertEqual(client.snapshot().epoch, 123)
            self.assertEqual(len(ws.sent), 1)
            self.assertTrue(ws.sent[0].endswith(',FOLLOW_DETECT\n'))
        finally:
            client.close()

    def test_upstream_error_and_timeout_are_not_replayed(self):
        for code in ('busy', 'request_timeout'):
            def handler(ws, packet):
                if code == 'busy':
                    ws.incoming.put('TRK,' + packet.split(',')[1] + ',ERROR:busy\n')
            ws = FakeSocket(handler)
            client = TrackClient(ws, timeout=.02)
            try:
                with self.assertRaises(SkillError) as result:
                    client.request('FOLLOW_STOP')
                self.assertEqual(result.exception.code, code)
                self.assertEqual(len(ws.sent), 1)
            finally:
                client.close()

    def test_disconnect_unblocks_pending_request(self):
        ws = FakeSocket(lambda ws, packet: ws.incoming.put(''))
        client = TrackClient(ws, timeout=.5)
        try:
            with self.assertRaises(SkillError) as result:
                client.request('FOLLOW_STOP')
            self.assertEqual(result.exception.code, 'connection_lost')
            self.assertIsNone(client._snapshot)
        finally:
            client.close()

    def test_invalid_detection_is_rejected(self):
        for line in ('VDET,123,1,0,1,1,1', 'VDET,123,1,-1,1,1,0',
                     'VDET,123,1,0,1,1,1,1,0,5000,5000,0,1000,90'):
            with self.assertRaises(SkillError):
                parse_detection(line, 10)


if __name__ == '__main__':
    unittest.main()
