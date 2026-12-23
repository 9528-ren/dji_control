"""Test board-side clear handling without a network or a tracker."""
from pathlib import Path
import ast,threading,unittest
from concurrent.futures import ThreadPoolExecutor
root=Path(__file__).resolve().parents[4]/'output'/'ground_v7'
def methods():
    tree=ast.parse((root/'field_vision.py').read_text())
    session=next(c for c in tree.body if isinstance(c,ast.ClassDef) and c.name=='Session')
    tree.body=[f for f in session.body if isinstance(f,ast.FunctionDef) and f.name in {'command','clear_once'}]
    env={}
    exec(compile(tree,'clear','exec'),env)
    return env

class Session:
    command=methods()['command']
    clear_once=methods()['clear_once']
    def __init__(self):
        self.condition=threading.Condition()
        self.preview_epoch=11
        self.last_clear=None
        self.events=[]
    def log(self,event,**kw):self.events.append(event)

class Clear(unittest.TestCase):
    def test_duplicate(self):
        s=Session()
        with ThreadPoolExecutor(4) as pool:
            self.assertEqual(list(pool.map(lambda _:s.clear_once(125,11),range(8))),[12]*8)
        self.assertEqual(s.events.count('clear_request'),1)
        self.assertEqual(s.events.count('clear_duplicate'),7)
    def test_later_target(self):
        s=Session()
        self.assertEqual(s.clear_once(99,11),12)
        s.preview_epoch=13
        s.pending=('select',None,None)
        for request,epoch in [(99,11),(98,11),(99,13)]:
            self.assertIsNone(s.clear_once(request,epoch))
            self.assertEqual(s.pending[0],'select')
        self.assertEqual(s.clear_once(100,13),14)
    def test_malformed(self):
        s=Session()
        for pair in [(0,11),(True,11),(2,True),(1,-1),(None,11)]:
            with self.assertRaises(ValueError):s.clear_once(*pair)
        self.assertFalse(s.events)
if __name__=='__main__':unittest.main()
