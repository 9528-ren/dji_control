import hashlib
import shutil
from scripts.plan_a_r3_window import extract
from scripts.plan_a_r3_review_set import prepare as queue
from scripts.check_plan_a_board import verify
import json
from pathlib import Path
import subprocess
import tempfile
import unittest
import numpy as np
from deployment.rc_plus2.board.field_server import clear_preview_padding
from scripts.plan_a_r3_ingest import ingest
from scripts.check_plan_a_board import replay_environment
from scripts.plan_a_r3_dataset import ROOT,check


class Ingest(unittest.TestCase):
    def test_roundtrip(self):
        with tempfile.TemporaryDirectory() as temp:
            p=Path(temp)
            jobs=[]
            for i,group in enumerate(('D01','V01')):
                folder=p/group
                folder.mkdir()
                source=folder/'source.h264'
                subprocess.run([replay_environment()['UDTA_REPLAY_FFMPEG'],'-v','error','-f','lavfi','-i',
                    f'color=c={"blue" if i else "red"}:s=640x360:r=12:d=0.5',
                    '-c:v','libx264','-threads','1','-f','h264',str(source)],check=True)
                data=source.read_bytes()
                raw=subprocess.check_output(['bash',str(ROOT/'deployment/rc_plus2/board/live_mop_source.sh'),
                                              '--capture-stdin'],input=data,env=replay_environment())
                image,area=clear_preview_padding(np.frombuffer(raw[:960*1280*3],np.uint8).reshape(960,1280,3))
                sha=hashlib.sha256(memoryview(image)).hexdigest()
                work=dict(index=0,seq=11,decoded_at_monotonic_ns=400,content_box=area,sha256=sha)
                chunk=dict(event='chunk',offset=0,size=len(data),arrival_ns=1)
                (folder/'closed.json').write_text(json.dumps(dict(version=1,error=None,source_bytes=len(data),
                    source_sha256=hashlib.sha256(data).hexdigest(),work_frames=2,base=11,board_id='board')))
                (folder/'index.jsonl').write_text(json.dumps(chunk)+'\n'+json.dumps(dict(work,event='work')))
                (folder/'field.jsonl').write_text(json.dumps(dict(work,event='frame',board_id='board')))
                other=dict(work,index=2,seq=13,decoded_at_monotonic_ns=100000400)
                with (folder/'index.jsonl').open('a') as f:
                    f.write('\n'+json.dumps(dict(other,event='work')))
                with (folder/'field.jsonl').open('a') as f:
                    f.write('\n'+json.dumps(dict(other,event='frame',board_id='board')))
                (folder/'review.jsonl').write_text(json.dumps(dict(seq=11,board_id='board',pixel_sha256=sha,
                    reviewer='fixture',reviewed=True,state='visible',boxes=[[110,180,120,200]])))
                jobs.append(dict(site=group,run_id=group,archive=group,group=group,leader='M4E',camera='wide_1x',
                                 field_log=group+'/field.jsonl',reviews=group+'/review.jsonl'))
            manifest=p/'batch.json'
            manifest.write_text(json.dumps(jobs))
            result=extract(manifest,'D01',11,13,p/'dense')
            self.assertEqual((result['window_frames'],result['live_anchors']),(3,2))
            self.assertEqual(len(list((p/'dense/images').glob('*.png'))),3)
            timeline=list(map(json.loads,(p/'dense/timeline.jsonl').read_text().splitlines()))
            self.assertIsNone(timeline[1]['decoded_at_monotonic_ns'])
            with self.assertRaises(ValueError):
                extract(manifest,'D01',11,14,p/'outside')
            self.assertFalse((p/'outside').exists())
            result=queue(manifest,p/'review')
            self.assertEqual([r['queued'] for r in result],[1,1])
            for i,job in enumerate(jobs):
                dest=p/'review'/f'run_{i:03d}'
                self.assertIn('000000011.png',(dest/'index.html').read_text())
                self.assertTrue((dest/'images/000000011.png').is_file())
                self.assertFalse((dest/'images/000000013.png').exists())
                shutil.copyfile(p/job['reviews'],dest/'review.jsonl')
            with self.assertRaisesRegex(ValueError,'Missing export'):
                verify(p/'V01',None,p/'missing',{999})
            ingest(p/'review/batch.json',p/'work')
            self.assertEqual(sum(check(p/'work/dataset')['counts'].values()),2)
            audit=p/'work/dataset/audit.json'
            obj=json.loads(audit.read_text())
            obj['counts']['train/M400/visible']=12
            audit.write_text(json.dumps(obj))
            with self.assertRaisesRegex(ValueError,'Incorrect audit'):
                check(audit.parent)
            jobs[1]['site']=' d01 '
            manifest.write_text(json.dumps(jobs))
            with self.assertRaisesRegex(ValueError,'reused'):
                queue(manifest,p/'same')
            jobs[0]['group']='T01'
            manifest.write_text(json.dumps(jobs))
            with self.assertRaises(ValueError):
                ingest(manifest,p/'blind')
            with self.assertRaises(ValueError):
                queue(manifest,p/'blind')
            self.assertFalse((p/'blind').exists())
