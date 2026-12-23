"""Exercise previous-pose admission independently of MOP or the tracking runtime."""
import ast
from pathlib import Path
import unittest
import cv2
import numpy as np
root=Path(__file__).resolve().parents[4]/'output'/'ground_v7'
import json
def read(p):
    with p.open() as fd:yield from map(json.loads,fd)

def load():
    tree=ast.parse((root/'field_vision.py').read_text())
    tree.body=[f for f in tree.body if isinstance(f,ast.FunctionDef) and f.name in {'appearance','previous_view','pose_at_scale','overlap'}]
    env=dict(cv2=cv2,np=np)
    exec(compile(tree,'history','exec'),env)
    return env['previous_view']

class Admission(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cv2.setNumThreads(1)
        cls.lookup=staticmethod(load())
        table={}
        for r in read(root.parent/'ground_v6/current.jsonl'):
            if r['event']!='frame':continue
            d=r['detail']
            people=[]
            for person in d['objects']:
                if person['kind']!='person':continue
                b=np.array(person['box'])*[1280,960,1280,960]
                b[2:]-=b[:2]
                people.append(('person',b.tolist(),person['score']))
            table[d['replay_index']]=people
        cls.table=table
        video=cv2.VideoCapture(str(root.parent/'outdoor_finetune_20261207/sources/board-review.mp4'))
        cls.frames={}
        for idx in range(283):
            ok,frame=video.read()
            assert ok
            if idx in table:cls.frames[idx]=cv2.resize(frame,(1280,960))
        video.release()

    def run_case(self,idx,edit=lambda x:x):
        history=[((idx-i)/30,self.frames[i],self.table[i]) for i in sorted(self.frames,reverse=True) if 0<idx-i<=31]
        return self.lookup(self.frames[idx],self.table[idx][0][1],edit(history))

    def test_admits_continuous_track(self):
        for index in [125,257]:
            with self.subTest(index=index):
                result=self.run_case(index)
                self.assertIsNotNone(result)
                self.assertGreaterEqual(result[-2],24)
                self.assertLessEqual(result[-3],1.05)

    def test_rejects_ambiguous_or_stale_history(self):
        for edit in [lambda h:[],lambda h:[(t,f,p+p) for t,f,p in h],
                     lambda h:[(t+2,f,p) for t,f,p in h],
                     lambda h:[(t,f,[]) for t,f,p in h],
                     lambda h:[(t,f,[(k,b,.2) for k,b,_ in p]) for t,f,p in h],
                     lambda h:[(t,np.zeros_like(f),p) for t,f,p in h]]:
            with self.subTest(edit=edit):
                self.assertIsNone(self.run_case(257,edit))

    def test_rejects_small_or_featureless(self):
        image=self.frames[257]
        self.assertIsNone(self.lookup(image,[10,10,20,60],[]))
        self.assertIsNone(self.lookup(np.zeros_like(image),[10,10,200,300],[]))

if __name__=='__main__':
    unittest.main()
