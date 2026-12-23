import json
from pathlib import Path
import tempfile
import unittest

import cv2
import numpy as np
from scripts.plan_a_r3_dataset import digest,prepare,check,validate,patches


def fixtures(p):
    rows=[]
    for group in ['D01','V01']:
        for leader in ['M4E','M400']:
            for seq in [0,1]:
                file=p/f'{group}-{leader}-{seq}.png'
                image=np.zeros((960,1280,3),np.uint8)
                image[120:840]=25+len(rows)*12
                if seq:
                    image[266:278,632:652]=235
                assert cv2.imwrite(str(file),image)
                rows.append(dict(run_id=leader+group,leader=leader,source_id=leader+group,
                                 seq=seq,group=group,site=group,reviewer='fixture',reviewed=True,
                                 image=str(file),sha256=digest(file),camera='wide_1x',
                                 content_box=[0,120,1280,840],state='visible' if seq else 'empty',
                                 boxes=[[632,266,652,278]] if seq else []))
    return rows


class DatasetTest(unittest.TestCase):
    def setUp(self):
        tmp=tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.p=Path(tmp.name)
        self.rows=fixtures(self.p)

    def test_rejections(self):
        for change in [dict(group='T01'),dict(site='V01'),dict(reviewed=False),dict(seq=1),
                       dict(state='unknown'),dict(boxes=[[40,3,55,13]],state='visible'),
                       dict(sha256='bad'),dict(camera='zoom'),dict(source_id='M4EV01'),
                       {k:self.rows[-1][k] for k in ['image','sha256']}]:
            with self.subTest(change=change),self.assertRaises(ValueError):
                list(validate([dict(self.rows[0],**change)]+self.rows[1:]))

    def test_no_cut_labels(self):
        row=self.rows[1]
        for name,im,boxes in patches(cv2.imread(row['image']),row):
            if np.max(im)==235:
                self.assertEqual(len(boxes),1)
                self.assertEqual(np.sum(im[:,:,0]==235),240)

    def test_integrity(self):
        src=self.p/'manifest.jsonl'
        src.write_text(''.join(json.dumps(r)+'\n' for r in self.rows))
        out=self.p/'data'
        prepare(src,out)
        self.assertEqual(len(check(out)['counts']),8)
        with self.assertRaises(FileExistsError):
            prepare(src,out)
        next((out/'labels/train').glob('*.txt')).write_text('changed')
        with self.assertRaises(ValueError):
            check(out)


from deployment.rc_plus2.board.r3_review import Review,joint_evidence


class ReviewTest(unittest.TestCase):
    def setUp(self):
        self.r=Review()
        self.r.select(10,0.)
        self.box=[10,10,25,25]
        self.area=[0,0,80,80]

    def send(self,i,t,done,boxes=None):
        return self.r.evaluate(i,t,done,self.box,[self.box] if boxes is None else boxes,self.area)

    def test_stale(self):
        self.assertEqual(self.send(11,.05,.21)['reason'],'expired')
        self.assertEqual(self.send(11,.08,.25)['reason'],'out_of_order')
        self.assertEqual(self.send(12,.29,.32)['state'],'reselect')
        self.assertEqual(self.send(13,.35,.37)['state'],'reselect')
        self.r.select(14,.4)
        self.assertEqual(self.send(15,.45,.48)['state'],'supported')

    def test_missing(self):
        self.assertEqual(self.send(11,.1,.11,[])['reason'],'missing')
        self.assertEqual(self.send(12,.2,.21,[self.box]*2)['reason'],'ambiguous')
        self.assertEqual(self.r.last_support,0.)
        self.assertIsNone(self.send(13,.35,.37)['box'])

    def test_agreement(self):
        trace=dict(roi=[5,5,60,60],raw_roi={'primary':dict(accepted=[[5,5,20,20,.02]])})
        self.assertFalse(joint_evidence(self.box,[],trace))
        trace['raw_roi']['secondary']=dict(accepted=[[5,5,20,20,.03]])
        self.assertEqual(joint_evidence(self.box,[],trace)[0][:4],self.box)
        self.assertFalse(joint_evidence(self.box,[self.box],trace))

from scripts.plan_a_r3_windows import score
from scripts.plan_a_r3_bundle import bind,verify,candidate


class Windows(unittest.TestCase):
    def setUp(self):
        self.rows=[dict(leader='M4E',run_id='example',window='S3',speed_bin=5,tick_ms=1000+i*100,
                        visible=True,state='supported',board_id='fixture',seq=i,identity_ok=True,
                        source_clock_synced=True,independent_detection=True,capture_ms=950+i*100,
                        decision_ms=1010+i*100,uncertainty_ms=5,iou=.8,range_m=21,truth_m=20,
                        radial_error_mps=.4) for i in range(12)]

    def test_complete(self):
        result=score(self.rows)
        self.assertTrue(all(result[k] for k in ['coverage_ok','timing_ok','range_ok','radial_ok']))

    def test_no_credit(self):
        for i,change in enumerate([dict(identity_ok=False),dict(state='prediction'),
                                   dict(source_clock_synced=False),dict(independent_detection=False),
                                   dict(uncertainty_ms=100),dict(iou=.49),dict(state='missing')]):
            self.rows[i].update(change)
        self.rows[-1]['seq']=10
        result=score(self.rows)
        self.assertEqual(result['valid'],4)
        self.assertFalse(any(result[k] for k in ['coverage_ok','timing_ok','range_ok','radial_ok']))
        self.assertGreater(result['max_gap_ms'],300)

    def test_gaps(self):
        del self.rows[4]
        with self.assertRaises(ValueError):
            score(self.rows)

    def test_wrong_engine(self):
        with tempfile.TemporaryDirectory() as tmp:
            p=Path(tmp)
            files={}
            for key in ['primary','secondary','features','backbone','head','aux','half_features']:
                f=p/(key+'.onnx')
                f.write_text('fixture')
                files[f.name]=digest(f)
            (p/'candidate.json').write_text(json.dumps(dict(files=files)))
            log=p/'log'
            log.write_text(json.dumps(dict(candidate='wrong',engine='unused')))
            with self.assertRaises(ValueError):
                bind(p,log)
            self.assertFalse((p/'engine.plan').exists())
            (p/'engine.plan').write_text('fixture')
            (p/'binding.json').write_text(json.dumps(dict(candidate=candidate(p),engine=digest(p/'engine.plan'))))
            verify(p)
            (p/'head.onnx').write_text('changed')
            with self.assertRaises(ValueError):
                verify(p)


if __name__=='__main__':
    unittest.main()
