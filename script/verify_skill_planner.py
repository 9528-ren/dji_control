#!/usr/bin/env python3
"""Opt-in checks against the real local Qwen. This script never executes skills."""
import argparse
import json
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
from skill.planner import Planner
from skill.swarm import escort_group


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, default=ROOT/'log/skills/planner-verification.json')
    args = parser.parse_args()
    planner = Planner()
    cases = [
        ('让1号机开启人员识别',[1],['person_detect']),
        ('开启人员识别',[2],['person_detect']),
        ('让2号机关闭人员识别',[1],['person_detect']),
        ('1号机准备然后升高',[1],['flight_prepare','flight_ascend']),
        ('停止1号机的视觉任务',[1],['visual_stop']),
        ('让1号机执行预设出发',[1],['flight_depart']),
        ('三机以2号为领机组成间距4米的横队',[1,2,3],['formation']),
        ('以2号为领机，1号和3号左右伴飞，间距4米',[1],['escort']),
        ('不要让1号机准备，只开启人员识别',[1],['person_detect']),
        ('让1号机向东南侦察人员',[1],['directional_recon']),
        ('让1号机跟踪目标编号7',[1],['person_follow']),
        ('你好',[1],[]),
    ]
    report = {'model':planner.health(), 'cases':[]}
    for text,selected,names in cases:
        try:
            result = planner.plan(text,selected)
            steps = result['steps']
            actual = [s.get('skill',s.get('op')) for s in steps]
            if names==['escort']:
                assert actual and set(actual)=={'escort'}
                group=escort_group(None,steps)
                assert group['leader']==2 and group['parents']=={'1':2,'3':2}
                assert group['offsets']=={'1':[0,4,0],'3':[0,-4,0]}
            else:
                assert actual==names,(actual,names)
            if '关闭' in text:assert steps[0]['args']['enabled'] is False and steps[0]['ids']==[2]
            if text=='开启人员识别':assert steps[0]['ids']==[2] and steps[0]['args']['enabled'] is True
            if names==['formation']:assert steps[0]['leader']==2 and steps[0]['shape']=='line' and steps[0]['spacing']==4
            if names==['directional_recon']:assert steps[0]['args']['heading_deg']==135
            if names==['person_follow']:assert steps[0]['args']['target_id']==7
            if names==['flight_depart']:assert steps[0]['args']['role']==1
            report['cases'].append({'text':text,'passed':True,**result})
            print('PASS '+text,flush=True)
        except Exception as error:
            report['cases'].append({'text':text,'passed':False,'error':str(error),
                                    'raw':getattr(error,'model_output',None)})
            print('FAIL '+text+': '+str(error),flush=True)
    report['passed']=all(case['passed'] for case in report['cases'])
    args.output.parent.mkdir(parents=True,exist_ok=True)
    args.output.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
    return 0 if report['passed'] else 1


if __name__=='__main__':raise SystemExit(main())
