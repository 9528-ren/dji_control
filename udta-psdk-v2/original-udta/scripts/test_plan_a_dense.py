import unittest
from scripts.plan_a_field_batch import timing,coverage
from scripts.plan_a_continuity import run,proposals
from scripts.plan_a_extent import center,size_only


def frame(i,identity=1):
    return dict(ids=[identity],gt=[[0,0,14,10]],before=[],hints=[[0,0,14,10,4]],
                fps=25,index=i,group="A")


class Dense(unittest.TestCase):
    def test_no_future(self):
        r=run([frame(1),frame(2)],"persistent")
        self.assertEqual([t["hits"] for t in r["timeline"]],[0,1])
        self.assertEqual(r["longest_ms"],40)

    def test_gap(self):
        with self.assertRaises(ValueError):
            run([frame(1),frame(3)],"raw")

    def test_identity_change(self):
        self.assertEqual(run([frame(1),frame(2,2)],"raw")["longest_frames"],1)

    def test_duplicate(self):
        f=frame(2)
        f["before"]=[[0,0,14,10,.8]]
        self.assertEqual(proposals(f,frame(1),"persistent"),f["before"])

    def test_edge(self):
        b=[0,0,12,12,.4]
        self.assertEqual(size_only(b,[-2,-2,20,22,.2],(0,0,50,50)),b)

    def test_center(self):
        b=[8,9,24,28,.7]
        adjusted=size_only(b,[7,9,30,32,.3],(0,0,50,50))
        self.assertEqual(center(b),center(adjusted))
        self.assertEqual(adjusted[4],.7)

    def test_ticks(self):
        for leader in ("M4E","M400"):
            x=dict(run_id="a",leader=leader,truth_horizontal_m="20",estimate_horizontal_m="21",
                   leader_speed_mps="5",tick_ms=0)
            y=coverage([x,dict(x,tick_ms=100,estimate_horizontal_m="",leader_speed_mps="6"),
                        dict(x,tick_ms=200,leader_speed_mps="")])
            self.assertEqual(y["at_speed_coverage"],.5)
            self.assertEqual(y["speed_missing"],1)
            self.assertEqual(y["at_speed_error_m"]["p95"],1)

    def test_frame_keys(self):
        r=dict(event="frame",board_id="x",seq=2,decoded_at_monotonic_ns=123,compute_ms=5)
        keys={("x",2,123)}
        self.assertEqual(timing([r],keys)["n"],1)
        for rows in ([],[r,r],[dict(r,compute_ms=-1)]):
            with self.assertRaises(ValueError):
                timing(rows,keys)
