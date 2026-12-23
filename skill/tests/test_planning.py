import copy
import io
import json
import threading
import time
import unittest
import hashlib
import tempfile
from pathlib import Path
from urllib.request import Request, urlopen
from urllib.error import HTTPError
from unittest.mock import patch

from skill.planner import Planner, validate_steps, units, validate_intent
from skill.runtime import RuntimeSkills
from skill.server import Session, SkillServer
from skill.upstream import SkillError
from skill.tests.test_device import FakeController
from skill.tests.test_integration import BrowserPump


def call(name, **args):
    return {'skill':name, 'args':args, 'ids':[1]}


class TestPlanner(unittest.TestCase):
    def test_added_flight_stages_and_inverted_detection_are_rejected(self):
        for text,step in [('开启识别',call('flight_depart',role=1)),
                          ('开启识别',call('visual_stop')),
                          ('关闭人员识别',call('person_detect',enabled=True)),
                          ('不要让1号机准备，只开启识别',call('flight_prepare'))]:
            with self.assertRaises(SkillError):validate_intent(text,[step])

    def test_dropped_multi_aircraft_targets_and_stages_are_rejected(self):
        cmd='1号机，2号机，3号机准备然后升高。然后以1号机为基准，进行上下编队'
        formation=dict(op='formation',ids=[1,2,3],leader=1,shape='vertical',spacing=4)
        with self.assertRaises(SkillError) as missing_stage:
            validate_intent(cmd,[call('flight_prepare'),formation])
        self.assertEqual(missing_stage.exception.code,'model_plan_incomplete')
        with self.assertRaises(SkillError) as missing_targets:
            validate_intent(cmd,[call('flight_prepare'),call('flight_ascend'),formation])
        self.assertEqual(missing_targets.exception.code,'model_target_incomplete')
        complete=([{'skill':'flight_prepare','args':{},'ids':[i]} for i in (1,2,3)]
                  +[{'skill':'flight_ascend','args':{},'ids':[i]} for i in (1,2,3)]
                  +[formation])
        validate_intent(cmd,complete)
        validate_intent('让2号机关闭人员识别',[{'skill':'person_detect','args':{'enabled':False},'ids':[2]}])
        validate_intent('不要让1号机准备，只开启人员识别',[{'skill':'person_detect','args':{'enabled':True},'ids':[2]}])

    def test_user_text_is_preserved_and_unnamed_targets_use_the_selected_schema(self):
        planner=Planner();output={'steps':[{'skill':'person_detect','args':{'enabled':True},'ids':[2]}]}
        response={'choices':[{'finish_reason':'stop','message':{'content':json.dumps(output)}}]}
        with patch.object(planner,'health',return_value={'ready':True,'model':'fixture'}), patch(
            'skill.planner.urlopen',side_effect=[io.BytesIO(b'{"tokens":[1,2]}'),io.BytesIO(json.dumps(response).encode())]) as transport:
            planner.plan('开启人员识别',[2])
        payload=json.loads(transport.call_args.args[0].data)
        self.assertEqual(payload['messages'][1]['content'],'开启人员识别')
        nodes=payload['response_format']['schema']['properties']['steps']['items']['anyOf']
        self.assertEqual(len(nodes),1)
        self.assertEqual(nodes[0]['properties']['ids']['enum'],[[2]])
        self.assertIs(nodes[0]['properties']['args']['properties']['enabled']['const'],True)
    def test_closed_plan_rejects_unknown_actions_targets_and_roles(self):
        bad=[{'action':'photo','ids':[1],'params':{'count':1}},
             {'action':'takeoff'},
             {'action':'takeoff','ids':[1],'params':{'target_height_m':99}},
             {'action':'relative_move','ids':[1],'params':{'direction':'forward'}},
             {'skill':'shell','args':{},'ids':[1]},
             {**call('flight_prepare'),'ids':[True]},
             {**call('flight_depart',role=1),'ids':[1,2]},
             call('flight_depart',role=2), call('directional_recon',heading_deg=360)]
        for step in bad:
            with self.subTest(step=step), self.assertRaises(SkillError):
                validate_steps({'steps':[step]})
        valid_steps=[
            {'action':'takeoff','ids':[1],'params':{'target_height_m':10}},
            {'action':'relative_move','ids':[1],'params':{'direction':'forward','distance_m':10}},
            {'action':'rotate','ids':[1],'params':{'direction':'right','angle_deg':90}},
            {'skill':'flight_prepare','args':{},'ids':[1,2,3]},
        ]
        self.assertEqual(validate_steps({'steps':valid_steps}),valid_steps)

    def test_stale_or_extra_output_and_continuous_sequences_are_rejected(self):
        for plan in ({'steps':[],'extra':True},{'steps':[call('flight_prepare')]*13},
                     {'steps':[call('person_follow'),call('flight_ascend')]},
                     {'steps':[{'action':'return_home','ids':[1]},call('flight_ascend')]}):
            with self.assertRaises(SkillError):validate_steps(plan)
        rth_after_continuous=[
            {'op':'formation','ids':[1,2,3],'leader':1,'shape':'vertical','spacing':4},
            {'action':'return_home','ids':[1,2,3]},
        ]
        self.assertEqual(validate_steps({'steps':rth_after_continuous}),rth_after_continuous)

    def test_escort_chain_is_atomic_and_cycles_rejected(self):
        steps=[dict(op='escort',ids=[2],leader=1,side='left',spacing=4),
               dict(op='escort',ids=[3],leader=2,side='left',spacing=4)]
        self.assertEqual(units(validate_steps({'steps':steps})),[steps])
        steps[1]['ids']=[1]
        with self.assertRaises(SkillError):validate_steps({'steps':steps})

    def test_real_request_contains_disk_prompt_schema_and_no_thinking(self):
        planner=Planner()
        output={'steps':[call('person_detect',enabled=True)]}
        response={'choices':[{'finish_reason':'stop','message':{'content':json.dumps(output)}}]}
        with patch.object(planner,'health',return_value={'ready':True,'model':'fixture'}), patch(
                'skill.planner.urlopen',side_effect=[io.BytesIO(b'{"tokens":[1,2]}'),io.BytesIO(json.dumps(response).encode())]) as transport:
            result=planner.plan('让1号机开启识别',[1])
        self.assertEqual(result['steps'],output['steps'])
        self.assertEqual(transport.call_count,2)
        payload=json.loads(transport.call_args.args[0].data)
        self.assertFalse(payload['chat_template_kwargs']['enable_thinking'])
        self.assertEqual(payload['messages'][0]['content'],planner.system_prompt())
        self.assertIn('schema',payload['response_format'])

    def test_invalid_model_reply_is_not_retried_or_replaced_with_rules(self):
        planner=Planner()
        for response in ({'choices':[{'finish_reason':'length','message':{'content':'{"steps":['}}]},
                         {'choices':[{'finish_reason':'stop','message':{'content':'not JSON'}}]}):
            with patch.object(planner,'health',return_value={'ready':True,'model':'fixture'}), patch(
                    'skill.planner.urlopen',side_effect=[io.BytesIO(b'{"tokens":[1,2]}'),io.BytesIO(json.dumps(response).encode())]) as transport:
                with self.assertRaises(SkillError):planner.plan('1号准备',[1])
                self.assertEqual(transport.call_count,2)

    def test_busy_model_never_starts_a_second_call(self):
        planner=Planner();planner.lock.acquire()
        try:
            with self.assertRaises(SkillError) as error:planner.plan('1号准备',[1])
            self.assertEqual(error.exception.code,'planner_busy')
        finally:planner.lock.release()

    def test_wrong_model_weights_are_rejected_before_inference(self):
        with tempfile.TemporaryDirectory() as directory:
            model=Path(directory)/'test.gguf';model.write_bytes(b'fixture')
            settings={'model_url':'http://127.0.0.1:1','model_alias':'fixture','model_path':str(model),
                      'model_sha256':'0'*64,'context_size':4096}
            models={'data':[{'id':'fixture','meta':{'n_params':1720574976,'ftype':'Q8_0','n_ctx':4096}}]}
            props={'model_path':str(model)}
            with patch('skill.planner.urlopen',side_effect=[io.BytesIO(json.dumps(v).encode()) for v in (models,props)]) as transport:
                self.assertFalse(Planner(settings).health()['ready'])
                self.assertEqual(transport.call_count,2)

    def test_intent_disambiguation_and_unsupported_requests(self):
        from skill.planner import INTENT_WORDS, explicitly_requested
        def req(text):
            return {n for n in INTENT_WORDS if explicitly_requested(n, text)}
        self.assertNotIn('person_follow', req('让2号机停止跟踪'))
        self.assertNotIn('directional_recon', req('让3号机结束侦察'))
        self.assertNotIn('person_follow', req('取消3号机的人员跟踪'))
        self.assertNotIn('directional_recon', req('中止1号机定向侦察'))
        self.assertIn('person_follow', req('1号机停止跟踪，然后开始跟踪目标3'))
        self.assertEqual(req('让1号机切换前后队形'), {'formation_front'})
        self.assertEqual(req('以2号机为基准进行前后编队'), {'formation'})
        self.assertIn('formation', req('三机以1号为基准组成上下编队'))
        self.assertEqual(req('让2号机在1号机左侧伴飞4米'), {'escort'})
        self.assertEqual(req('让3号机朝向正东'), {'rotate'})
        self.assertEqual(req('让1号机面向正南'), {'rotate'})
        self.assertEqual(req('让2号机朝向西北方向'), {'rotate'})
        self.assertEqual(req('把2号机云台向下转30度'), set())
        planner = Planner()
        with patch.object(planner, 'health', return_value={'ready': True, 'model': 'fixture'}):
            with self.assertRaises(SkillError) as err:
                planner.plan('让4号机起飞', [1])
            self.assertEqual(err.exception.code, 'invalid_aircraft')
        response = {'choices': [{'finish_reason': 'stop', 'message': {'content': '{"steps":[]}'}}]}
        for text in ('给1号机拍一张照片', '1号机现在电量是多少'):
            with patch.object(planner, 'health', return_value={'ready': True, 'model': 'fixture'}), patch(
                    'skill.planner.urlopen', side_effect=[io.BytesIO(b'{"tokens":[1,2]}'), io.BytesIO(json.dumps(response).encode())]):
                self.assertEqual(planner.plan(text, [1])['steps'], [])


class StageDevice(FakeController):
    def __init__(self):
        super().__init__()
        self.stage='IDLE';self.request_id='-';self.polls=0;self.never_finish=False;self.steal=False

    def request(self, verb, *args):
        if verb!='VOICE':return super().request(verb,*args)
        self.calls.append((verb,*args))
        if args==('STATUS',):
            self.polls+=1
            if not self.never_finish and self.polls>=2:
                self.stage={'PREPARING':'PREPARED','ASCENDING':'READY','HOLDING':'HELD'}.get(self.stage,self.stage)
            return ['VOICE1',self.stage,'b'*32 if self.steal else self.request_id,'fixture']
        action,self.request_id=args[:2];self.polls=0
        self.stage={'PREPARE':'PREPARING','ASCEND':'ASCENDING','STOP':'HOLDING'}[action]
        return ['VOICE1',self.stage,self.request_id,'fixture']

    def close(self):pass


class TestPlanExecution(unittest.TestCase):
    def setUp(self):
        self.session=Session();self.device=StageDevice()
        self.session.clients[1]=self.device
        self.session.runtimes[1]=RuntimeSkills(self.device)
        self.session.bindings[1]={'id':'binding','mode':'sim'}

    def tearDown(self):
        if self.session.job:
            self.session.job.cancel()
            self.session.job.thread.join(timeout=3)
        self.session.close()

    def start(self, steps=None):
        self.session.plans['plan']={'steps':steps or [call('flight_prepare'),call('flight_ascend')],'at':time.monotonic()}
        preview=self.session.plan_preview('plan')
        result=self.session.plan_execute(preview['preview_id'],'operator',3)
        return self.session.job,preview,result

    def test_sequence_waits_for_completion_not_just_acceptance(self):
        job,_,_=self.start()
        job.thread.join(timeout=3)
        self.assertEqual(job.state['status'],'completed')
        commands=self.device.calls
        ascend=next(i for i,c in enumerate(commands) if c[:2]==('VOICE','ASCEND'))
        self.assertGreaterEqual(sum(c==('VOICE','STATUS') for c in commands[:ascend]),2)
        self.assertEqual(job.state['receipts'][-1]['receipt']['stage'],'READY')

    def test_preview_is_immutable_and_only_executes_once(self):
        job,preview,_=self.start([call('flight_prepare')])
        self.session.plans['plan']['steps'][0]['skill']='flight_ascend'
        job.thread.join(timeout=2)
        self.assertEqual(job.state['status'],'completed')
        with self.assertRaises(SkillError):self.session.plan_execute(preview['preview_id'],'operator',3)
        self.assertEqual(sum(c[:2]==('VOICE','PREPARE') for c in self.device.calls),1)

    def test_expired_lease_cancels_following_steps(self):
        self.device.never_finish=True
        job,_,_=self.start();job.deadline=0
        job.thread.join(timeout=2)
        self.assertEqual(job.state['error'],'plan_lease_expired')
        self.assertNotIn('ASCEND',[c[1] for c in self.device.calls if c[0]=='VOICE'])

    def test_foreign_request_id_does_not_trigger_late_stop(self):
        self.device.steal=True
        job,_,_=self.start();job.thread.join(timeout=2)
        self.assertEqual(job.state['status'],'preempted')
        self.assertNotIn('STOP',[c[1] for c in self.device.calls if c[0]=='VOICE'])

    def test_manual_preemption_never_sends_stop_or_later_steps(self):
        self.device.never_finish=True
        job,_,_=self.start();job.cancel(preempt=True);job.thread.join(timeout=2)
        self.assertEqual(job.state['status'],'preempted')
        self.assertFalse(any(c[1] in ('STOP','ASCEND') for c in self.device.calls))

    def test_binding_change_between_preview_and_execute_is_rejected(self):
        self.session.plans['p']={'steps':[call('flight_prepare')],'at':time.monotonic()}
        preview=self.session.plan_preview('p');self.session.bindings[1]['id']='changed'
        with self.assertRaises(SkillError):self.session.plan_execute(preview['preview_id'],'operator',3)
        self.assertEqual(self.device.calls,[])

    def test_multi_aircraft_preset_step_runs_all_targets_and_waits_completion(self):
        dev2=StageDevice();dev3=StageDevice()
        for i,dev in ((2,dev2),(3,dev3)):
            self.session.clients[i]=dev
            self.session.runtimes[i]=RuntimeSkills(dev,aircraft_id=i)
            self.session.bindings[i]={'id':f'b{i}','mode':'sim'}
        steps=[
            {'skill':'flight_prepare','args':{},'ids':[1,2,3]},
            {'skill':'flight_ascend','args':{},'ids':[1,2,3]},
        ]
        job,_,_=self.start(steps)
        job.thread.join(timeout=4)
        self.assertEqual(job.state['status'],'completed')
        for dev in (self.device,dev2,dev3):
            verbs=[c[1] for c in dev.calls if c[0]=='VOICE' and c[1]!='STATUS']
            self.assertEqual(verbs,['PREPARE','ASCEND'])

    def test_basic_flight_actions_takeoff_move_rotate_and_hover_execute_end_to_end(self):
        class ActionDevice(StageDevice):
            def __init__(self):
                super().__init__()
                self.raw=[]
                self.flt=0
                self.pose={'lat':32.05,'lon':118.78,'relative':5.0,'absolute':26.943,'ground':21.943,'yaw':0.0}
                self.track=''
            def send_raw(self,line):
                self.raw.append(line)
                if line=='TAKEOFF':self.flt=2
                elif line in ('LANDING','GO_HOME'):self.flt=0
            def flight_state(self):
                return (self.flt,0.05)
            def telemetry(self):
                return dict(self.pose)
            def request(self,verb,*args):
                if verb in ('PUT','PTP','PTE','EXEC','STAT','TRACK_STOP'):
                    self.calls.append((verb,*args))
                    if verb=='PTE':return ['IMPORTED']
                    if verb=='EXEC':
                        self.track=args[0]
                        return ['0','2','0']
                    if verb=='STAT':return ['DONE',self.track]
                    return ['OK']
                return super().request(verb,*args)
        dev=ActionDevice()
        self.session.clients[1]=dev
        self.session.runtimes[1]=RuntimeSkills(dev,aircraft_id=1)
        steps=[
            {'action':'takeoff','ids':[1],'params':{'target_height_m':10}},
            {'action':'relative_move','ids':[1],'params':{'direction':'forward','distance_m':10}},
            {'action':'rotate','ids':[1],'params':{'direction':'right','angle_deg':90}},
            {'action':'hover','ids':[1],'params':{'duration_s':0.05}},
            {'action':'land','ids':[1]},
        ]
        job,_,_=self.start(steps)
        job.thread.join(timeout=4)
        self.assertEqual(job.state['status'],'completed',job.state)
        self.assertEqual(dev.raw,['TAKEOFF','LANDING'])
        self.assertEqual(sum(1 for c in dev.calls if c[0]=='EXEC'),3)

    def test_return_home_does_not_preempt_running_plan_and_cannot_be_interrupted(self):
        land_gate=threading.Event()
        started_rth=threading.Event()
        class RthDevice(StageDevice):
            def __init__(self):
                super().__init__()
                self.raw=[]
                self.flt=2
            def send_raw(self,line):
                self.raw.append(line)
                if line=='GO_HOME':
                    started_rth.set()
                    land_gate.wait(timeout=3)
                    self.flt=0
            def flight_state(self):
                return (self.flt,0.05)
        dev=RthDevice()
        dev.never_finish=True
        self.session.clients[1]=dev
        self.session.runtimes[1]=RuntimeSkills(dev,aircraft_id=1,clock=lambda:dev.clock)
        # Start a running finite step: a separate return_home plan must NOT preempt it.
        old_job,_,_=self.start([call('flight_prepare'),call('flight_ascend')])
        self.session.plans['rth_blocked']={'steps':[{'action':'return_home','ids':[1]}],'at':time.monotonic()}
        blocked_preview=self.session.plan_preview('rth_blocked')
        with self.assertRaises(SkillError) as e_busy:
            self.session.plan_execute(blocked_preview['preview_id'],'operator',5)
        self.assertEqual(e_busy.exception.code,'plan_busy')
        old_job.cancel()
        old_job.thread.join(timeout=3)

        # Start a continuous task ('active', e.g. person_follow): return_home CAN take over from continuous tasks!
        cont_job,_,_=self.start([call('person_follow')])
        deadline=time.monotonic()+2
        while time.monotonic()<deadline and cont_job.state['status']!='active':
            time.sleep(.01)
        self.assertEqual(cont_job.state['status'],'active')
        self.session.plans['rth']={'steps':[{'action':'return_home','ids':[1]}],'at':time.monotonic()}
        rth_preview=self.session.plan_preview('rth')
        res=self.session.plan_execute(rth_preview['preview_id'],'operator',5)
        self.assertEqual(res['priority'],'return_home')
        rth_job=self.session.job
        self.assertTrue(started_rth.wait(timeout=3))
        self.assertTrue(rth_job.in_return_home)
        # Once RTH starts, cancel, new plans, and single-skill execute MUST all be rejected!
        with self.assertRaises(SkillError) as e_cancel:
            rth_job.cancel()
        self.assertEqual(e_cancel.exception.code,'return_home_protected')
        self.session.plans['other']={'steps':[call('flight_prepare')],'at':time.monotonic()}
        other_preview=self.session.plan_preview('other')
        with self.assertRaises(SkillError) as e_plan:
            self.session.plan_execute(other_preview['preview_id'],'operator',3)
        self.assertEqual(e_plan.exception.code,'return_home_in_progress')
        single_preview=self.session.preview(call('flight_prepare'))
        with self.assertRaises(SkillError) as e_single:
            self.session.execute(single_preview['preview_id'],'operator')
        self.assertEqual(e_single.exception.code,'return_home_in_progress')
        land_gate.set()
        rth_job.thread.join(timeout=3)
        self.assertEqual(rth_job.state['status'],'completed',rth_job.state)
        self.assertIn('GO_HOME',dev.raw)


class FakePlanner:
    config={'stage_timeout':2}
    def __init__(self):
        self.calls=0
        self.on_plan=None
    def health(self):return {'ready':True,'model':'fixture'}
    def plan(self,text,ids):
        self.calls+=1
        if self.on_plan:self.on_plan()
        return {'steps':[call('flight_prepare'),call('flight_ascend')], 'raw':'fixture',
                'model':'fixture','model_ms':1,'thinking_used':False}


class TestPlanningHttp(unittest.TestCase):
    def setUp(self):
        self.planner=FakePlanner()
        self.server=SkillServer(('127.0.0.1',0),planner=self.planner)
        self.thread=threading.Thread(target=self.server.serve_forever,daemon=True);self.thread.start()
        self.url='http://127.0.0.1:'+str(self.server.server_port)
        self.key=self.post('session',{})['session_id']
        self.pump=BrowserPump(self.server.sessions[self.key],1)

    def post(self,path,data,key=None):
        headers={'Content-Type':'application/json'}
        token=getattr(self,'key',None) if key is None else key
        if token:headers['X-Skill-Session']=token
        with urlopen(Request(self.url+'/api/skills/'+path,data=json.dumps(data).encode(),headers=headers),timeout=4) as response:
            return json.load(response)

    def post_error(self,path,data,key=None):
        with self.assertRaises(HTTPError) as error:
            self.post(path,data,key=key)
        body=json.load(error.exception)
        code=error.exception.code
        error.exception.close()
        return code,body

    def tearDown(self):
        self.pump.close();self.server.shutdown();self.server.server_close();self.thread.join(timeout=2)

    def test_generate_preview_confirm_and_execute_are_separate(self):
        plan=self.post('plan',{'text':'1号准备然后升高','selected_ids':[1]})
        self.assertEqual(self.pump.seen,[])
        preview=self.post('plan-preview',{'plan_id':plan['plan_id']})
        self.assertEqual(self.pump.seen,[])
        result=self.post('plan-execute',{'preview_id':preview['preview_id']})
        deadline=time.monotonic()+3
        while time.monotonic()<deadline:
            state=self.post('plan-status',{'job_id':result['job_id']})
            if state['status'] in ('failed','completed'):break
            time.sleep(.02)
        self.assertEqual(state['status'],'completed')
        self.assertEqual([line.split(',')[3] for line in self.pump.seen if ',VOICE,' in line],['PREPARE','ASCEND'])
        with self.assertRaises(HTTPError) as error:
            self.post('plan-execute',{'preview_id':preview['preview_id']})
        self.assertEqual(error.exception.code,409);error.exception.close()

    def test_session_boundary_and_mixed_modes_cannot_execute_a_plan(self):
        plan=self.post('plan',{'text':'1号准备','selected_ids':[1]})
        session=self.server.sessions[self.key]
        session.plans[plan['plan_id']]['steps'].append({'skill':'flight_prepare','args':{},'ids':[2]})
        session.bind(2,'other','ws')
        with self.assertRaises(HTTPError) as error:self.post('plan-preview',{'plan_id':plan['plan_id']})
        self.assertEqual(error.exception.code,409);error.exception.close()
        self.assertEqual(self.pump.seen,[])

    def test_idle_session_ping_does_not_renew_flight_lease_or_send_commands(self):
        session=self.server.sessions[self.key]
        session.fleet.deadline=123
        self.assertTrue(self.post('session-ping',{})['alive'])
        self.assertEqual(session.fleet.deadline,123)
        self.assertEqual(self.pump.seen,[])

    def test_expired_session_rejects_plan_before_model_and_fresh_session_never_replays_old_flight(self):
        old_plan=self.post('plan',{'text':'1号准备然后升高','selected_ids':[1]})
        old_preview=self.post('plan-preview',{'plan_id':old_plan['plan_id']})
        self.assertEqual(self.planner.calls,1)
        old_session=self.server.sessions[self.key]
        old_session.last_seen=time.monotonic()-20
        with self.server.sessions_lock:
            expired=self.server._prune_expired_locked(time.monotonic())
        for stale in expired:
            stale.close()
        self.assertNotIn(self.key,self.server.sessions)
        code,body=self.post_error('plan',{'text':'让1号机开启人员识别','selected_ids':[1]})
        self.assertEqual((code,body['error']),(409,'session_expired'))
        self.assertEqual(self.planner.calls,1)
        new_key=self.post('session',{},key='')['session_id']
        new_plan=self.post('plan',{'text':'让1号机开启人员识别','selected_ids':[1]},key=new_key)
        self.assertEqual(self.planner.calls,2)
        self.assertIn('plan_id',new_plan)
        code,body=self.post_error('plan-preview',{'plan_id':old_plan['plan_id']},key=new_key)
        self.assertEqual((code,body['error']),(409,'plan_expired'))
        code,body=self.post_error('plan-execute',{'preview_id':old_preview['preview_id']},key=new_key)
        self.assertEqual((code,body['error']),(409,'preview_expired'))
        self.assertEqual(self.pump.seen,[])

    def test_pending_plan_prevents_idle_expiry_and_mid_plan_close_returns_session_closed(self):
        session=self.server.sessions[self.key]
        def check_expiry_protected():
            session.last_seen=time.monotonic()-20
            with self.server.sessions_lock:
                self.assertEqual(self.server._prune_expired_locked(time.monotonic()),[])
        self.planner.on_plan=check_expiry_protected
        plan=self.post('plan',{'text':'1号准备','selected_ids':[1]})
        self.assertIn('plan_id',plan)
        self.assertEqual(session.pending_plans,0)

        def close_during_plan():
            self.post('close',{})
        self.planner.on_plan=close_during_plan
        code,body=self.post_error('plan',{'text':'1号准备','selected_ids':[1]})
        self.assertEqual((code,body['error']),(409,'session_closed'))
        self.assertEqual(session.pending_plans,0)
        self.assertEqual(self.pump.seen,[])

    def test_assistant2_status_endpoint_handles_offline_ready_and_invalid_port(self):
        with patch('skill.assistant2.urlopen',side_effect=OSError('connection refused')):
            with urlopen(self.url+'/api/skills/assistant2-status',timeout=4) as response:
                offline=json.load(response)
        self.assertFalse(offline['bridge_online'])
        self.assertFalse(offline['ready'])
        self.assertEqual(offline['reason'],'bridge_offline')

        ready_payload={'ready':True,'reason':'ready','aircraft':'pm440','session_id':'sim-1',
                       'age_ms':42,'state':{'height_m':5.2,'flying':True,'yaw_deg':33.0}}
        with patch('skill.assistant2.urlopen',return_value=io.BytesIO(json.dumps(ready_payload).encode())):
            with urlopen(self.url+'/api/skills/assistant2-status?port=18106',timeout=4) as response:
                ready=json.load(response)
        self.assertTrue(ready['bridge_online'])
        self.assertTrue(ready['ready'])
        self.assertEqual(ready['session_id'],'sim-1')
        self.assertAlmostEqual(ready['state']['height_m'],5.2)

        with self.assertRaises(HTTPError) as error:
            urlopen(self.url+'/api/skills/assistant2-status?port=80',timeout=4)
        self.assertEqual(error.exception.code,400)
        error.exception.close()


if __name__=='__main__':unittest.main()
