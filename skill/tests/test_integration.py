"""HTTP + real RuntimeSkills/TrackClient tests. All endpoints are loopback fixtures."""
import copy
import json
import math
import threading
import time
import unittest
from urllib.error import HTTPError
from urllib.request import Request, urlopen

from skill.fleet_runtime import FleetRuntime, segment_distance, valid_group
from skill.server import Session, SkillServer
from skill.upstream import SkillError, TrackClient
from skill.tests.test_device import FakeSocket


def nav(lat=32.05, lon=118.78, height=7):
    return dict(lat=lat, lon=lon, relative=height, absolute=21.943+height, ground=21.943, yaw=0)


class Device:
    def __init__(self, pose):
        self.pose = pose
        self.calls = []
        self.track = ''
        self.state = 'IDLE'

    def telemetry(self):
        return copy.deepcopy(self.pose)

    def request(self, *fields):
        self.calls.append(fields)
        if fields[0] == 'STAT':
            return [self.state, self.track]
        if fields[0] == 'PTE':
            return ['IMPORTED']
        if fields[0] == 'EXEC':
            self.track, self.state = fields[1], 'RUN'
            return ['0','2','0']
        if fields[0] == 'TRACK_STOP':
            self.state = 'ABORT'
        return []


class TestFleet(unittest.TestCase):
    def setUp(self):
        k=111320*math.cos(math.radians(32.05))
        self.clients={1:Device(nav()),2:Device(nav(lon=118.78-7/k)),3:Device(nav(lon=118.78+7/k))}
        self.runtime=FleetRuntime(self.clients)
        self.step=dict(op='formation',ids=[1,2,3],leader=1,shape='line',spacing=4)

    def tearDown(self):
        self.runtime.stop()

    def test_heading_north_places_left_wing_to_west(self):
        plan=self.runtime.preview(self.step)
        self.assertLess(plan['routes'][2][-1]['lon'],self.clients[1].pose['lon'])
        self.assertGreater(plan['routes'][3][-1]['lon'],self.clients[1].pose['lon'])

    def test_individual_ground_datums_convert_absolute_to_relative(self):
        self.clients[2].pose['ground']+=2
        self.clients[2].pose['relative']-=2
        plan=self.runtime.preview(self.step)
        self.assertAlmostEqual(plan['routes'][2][-1]['relative'],5)

    def test_paths_crossing_leader_are_rejected_before_io(self):
        self.step['ids']=[1,3,2]
        with self.assertRaises(SkillError):
            self.runtime.preview(self.step)
        self.assertFalse(any(d.calls for d in self.clients.values()))

    def test_vertical_paths_first_change_height(self):
        self.step['shape']='vertical'
        plan=self.runtime.preview(self.step)
        self.assertEqual(plan['routes'][2][1]['lon'],self.clients[2].pose['lon'])
        self.assertAlmostEqual(plan['routes'][2][-1]['relative'],11)
        self.assertAlmostEqual(plan['routes'][3][-1]['relative'],3)

    def test_invalid_members_spacing_and_cycles_rejected(self):
        for change in ({'ids':[1,True]},{'ids':[1,1]},{'spacing':float('nan')},{'spacing':10**500},{'leader':4}):
            with self.assertRaises(SkillError):
                valid_group({**self.step,**change})
        self.runtime.group={'mode':'escort','leader':1,'followers':[2],
                            'offsets':{'2':[0,4,0]},'parents':{'2':1}}
        with self.assertRaises(SkillError):
            self.runtime.preview(dict(op='escort',ids=[1],leader=2,spacing=4))

    def test_chain_is_validated_as_one_batch(self):
        k=111320*math.cos(math.radians(32.05))
        self.clients[2].pose=nav(lon=118.78-6/k)
        self.clients[3].pose=nav(lon=118.78-12/k)
        plan=self.runtime.preview([dict(op='escort',ids=[2],leader=1,side='left',spacing=4),
                                   dict(op='escort',ids=[3],leader=2,side='left',spacing=4)])
        self.assertEqual(plan['group']['parents'],{'2':1,'3':2})

    def test_routes_use_real_import_protocol_and_stop_on_expired_lease(self):
        result=self.runtime.start(self.step)
        deadline=time.monotonic()+2
        while time.monotonic()<deadline and not any(c[0]=='EXEC' for c in self.clients[2].calls):
            time.sleep(.01)
        self.assertTrue(result['accepted'])
        self.assertFalse(result['completed'])
        self.runtime.deadline=0
        self.runtime.thread.join(timeout=2)
        self.assertFalse(self.runtime.thread.is_alive())
        self.assertIn('TRACK_STOP',[c[0] for c in self.clients[2].calls])
        self.assertIn('PTP',[c[0] for c in self.clients[2].calls])
        points=[dict(lat=float(c[3]),lon=float(c[4]),absolute=float(c[5])+21.943)
                for c in self.clients[2].calls if c[0]=='PTP']
        from skill.fleet_runtime import xyz
        expected_target=self.runtime.preview(self.step)['routes'][2][-1]
        self.assertLessEqual(math.dist(xyz(points[-1],expected_target),xyz(expected_target,expected_target)),0.05)
        with self.assertRaises(SkillError):
            self.runtime.heartbeat(result['lease_id'])

    def test_segment_distance_handles_stationary_and_skew_lines(self):
        self.assertEqual(segment_distance([0,0,0],[0,0,0],[3,0,0],[3,1,0]),3)
        self.assertEqual(segment_distance([-1,0,0],[1,0,0],[0,-1,2],[0,1,2]),2)

    def test_manual_preemption_never_sends_late_track_stop(self):
        self.runtime.start(self.step)
        deadline=time.monotonic()+2
        while time.monotonic()<deadline and not any(c[0]=='EXEC' for c in self.clients[2].calls):
            time.sleep(.01)
        self.runtime.preempt()
        self.runtime.thread.join(timeout=2)
        self.assertFalse(self.runtime.thread.is_alive())
        self.assertNotIn('TRACK_STOP',[c[0] for c in self.clients[2].calls])

    def test_followers_receive_new_routes_when_leader_moves(self):
        self.runtime.start(self.step)
        deadline=time.monotonic()+2
        while time.monotonic()<deadline and not any(c[0]=='EXEC' for c in self.clients[3].calls):
            time.sleep(.005)
        for i in (2,3):
            point=next(c for c in reversed(self.clients[i].calls) if c[0]=='PTP')
            self.clients[i].pose=nav(lat=float(point[3]),lon=float(point[4]))
            self.clients[i].state='DONE'
        before=sum(c[0]=='EXEC' for c in self.clients[2].calls)
        self.clients[1].pose['lat']+=2/111320
        self.runtime.heartbeat(self.runtime.lease)
        deadline=time.monotonic()+2
        while time.monotonic()<deadline and sum(c[0]=='EXEC' for c in self.clients[2].calls)==before:
            time.sleep(.01)
        self.assertGreater(sum(c[0]=='EXEC' for c in self.clients[2].calls),before)


class BrowserPump:
    """A browser-shaped relay: only test protocol fixtures, no flight hardware."""
    def __init__(self, session, aircraft):
        self.session=session
        self.aircraft=aircraft
        self.binding=session.bind(aircraft,'generation','sim')['binding']
        self.stop=threading.Event()
        self.seen=[]
        self.stage='IDLE';self.request_id='-';self.detecting=False;self.following=False
        self.thread=threading.Thread(target=self.run,daemon=True)
        self.thread.start()

    def run(self):
        lines=[]
        while not self.stop.is_set():
            try:
                result=self.session.io(self.aircraft,self.binding,lines)
            except SkillError:
                return
            lines=[]
            for command in result['commands']:
                self.seen.append(command)
                f=command.split(',');verb=f[2]
                response='QUEUED'
                if verb=='VOICE':
                    if f[3]!='STATUS':
                        self.stage={'PREPARE':'PREPARED','ASCEND':'READY','STOP':'HELD'}.get(f[3],'COMPLETE')
                        self.request_id=f[4]
                    response='VOICE1,'+self.stage+','+self.request_id+',fixture'
                elif verb=='FOLLOW_STAT':
                    response='123,'+','.join([str(int(self.detecting))]*2)+','+str(int(self.following))+',7,-,1'
                elif verb=='FOLLOW_START':
                    self.following=True
                    response='QUEUED,7'
                elif verb=='FOLLOW_PING':
                    response=''
                elif verb=='FOLLOW_DETECT':self.detecting=True
                elif verb=='FOLLOW_DETECT_STOP':self.detecting=False
                elif verb=='FOLLOW_STOP':self.following=False
                lines.append('TRK,'+f[1]+',OK'+(','+response if response else ''))
                if verb=='FOLLOW_DETECT':
                    lines.append('VDET,123,1,0,1920,1080,1,7,0,5000,5000,2000,3500,90')
            self.stop.wait(.005)

    def close(self):
        self.stop.set();self.thread.join(timeout=1)


class TestSession(unittest.TestCase):
    def setUp(self):
        self.session=Session();self.pump=BrowserPump(self.session,1)

    def tearDown(self):
        self.pump.close();self.session.close()

    def test_preview_execute_runs_python_runtime_over_browser_transport(self):
        draft=self.session.preview({'skill':'flight_prepare','args':{},'ids':[1]})
        result=self.session.execute(draft['preview_id'],'operator')['aircraft']['1']
        self.assertEqual(result['stage'],'PREPARED')
        self.assertRegex(self.pump.seen[-1],r'^TRK,\d{9},VOICE,PREPARE,[a-f0-9]{32}$')
        with self.assertRaises(SkillError):
            self.session.execute(draft['preview_id'],'operator')

    def test_detect_follow_and_explicit_heartbeat(self):
        def execute(name,args={}):
            p=self.session.preview({'skill':name,'args':args,'ids':[1]})
            return self.session.execute(p['preview_id'],'operator')['aircraft']['1']
        execute('person_detect')
        deadline=time.monotonic()+1
        while not self.session.clients[1].snapshot() and time.monotonic()<deadline:
            time.sleep(.005)
        result=execute('person_follow')
        self.assertTrue(result['accepted'])
        self.session.runtimes[1].heartbeat('operator',result['lease_id'])
        self.assertTrue(any(line.endswith(',FOLLOW_PING') for line in self.pump.seen))

    def test_binding_change_invalidates_previews(self):
        p=self.session.preview({'skill':'flight_prepare','args':{},'ids':[1]})
        self.session.bind(1,'new-generation','sim')
        with self.assertRaises(SkillError):
            self.session.execute(p['preview_id'],'operator')

    def test_mixed_sim_and_real_and_cross_role_are_rejected(self):
        self.session.bind(2,'other','ws')
        for step in ({'skill':'person_detect','args':{},'ids':[1,2]},
                     {'skill':'flight_depart','args':{'role':2},'ids':[1]}):
            with self.assertRaises(SkillError):
                self.session.preview(step)

    def test_expired_transport_does_not_replay_queued_commands(self):
        self.pump.close()
        self.session.bindings[1]['seen']=time.monotonic()-4
        with self.assertRaises(SkillError):
            self.session.io(1,self.pump.binding,[])


class TestHttp(unittest.TestCase):
    def setUp(self):
        self.server=SkillServer(('127.0.0.1',0))
        self.thread=threading.Thread(target=self.server.serve_forever,daemon=True);self.thread.start()
        self.url='http://127.0.0.1:'+str(self.server.server_port)

    def tearDown(self):
        self.server.shutdown();self.server.server_close();self.thread.join(timeout=2)

    def test_catalog_contains_all_thirteen_and_static_page_has_adapter(self):
        with urlopen(self.url+'/api/skills/catalog') as r:
            self.assertEqual(len(json.load(r)['skills']),13)
        with urlopen(self.url+'/') as r:
            self.assertIn('/skills.js',r.read().decode())
        with urlopen(self.url+'/api/skills/prompts') as r:
            bundle=json.load(r)
            self.assertEqual(bundle['system_prompt'],self.server.planner.system_prompt())
            self.assertIn('steps',bundle['schema']['properties'])

    def test_foreign_origins_and_missing_session_are_rejected(self):
        for path,headers in (('session',{'Origin':'https://foreign.example'}),('execute',{})):
            request=Request(self.url+'/api/skills/'+path,data=b'{}',headers={'Content-Type':'application/json',**headers})
            with self.assertRaises(HTTPError) as response:
                urlopen(request)
            self.assertEqual(response.exception.code,409)
            response.exception.close()


class TestNavigation(unittest.TestCase):
    def test_missing_and_stale_absolute_navigation_cannot_drive_fleet(self):
        ws=FakeSocket(lambda *_:None);client=TrackClient(ws)
        try:
            with self.assertRaises(SkillError):client.telemetry()
            for line in ('FLT,2','RTK,4,1,28,1','POS,32.05,118.78,7,0,4,0,ATT,0,0,0,0',
                         f'NAV3,32.05,118.78,28.943,7,4,{int(time.time()*1000)}'):
                client._observe(line)
            self.assertAlmostEqual(client.telemetry()['ground'],21.943)
            client._observe('NAV3,32.05,118.78,28.943,7,4,1')
            with self.assertRaises(SkillError):client.telemetry()
        finally:client.close()


if __name__=='__main__':
    unittest.main()
