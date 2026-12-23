import unittest
from scripts.plan_a_label_audit import original
from scripts.plan_a_independent import filter_review
from scripts.plan_a_soak_summary import analyze


class Audit(unittest.TestCase):
    def test_original_order(self):
        self.assertEqual(original(['time_layer: 521 detections: ', 'time_layer: 542 detections: (42, 333, 68, 361), ']),
                         {520:[],541:[[333,42,361,68]]})

    def test_bad_annotation(self):
        for lines in [['bad'],['time_layer: 1 detections: (1,2)'],['time_layer: 2 detections:']*2]:
            with self.assertRaises(ValueError):
                original(lines)

    def test_review(self):
        box=[8,8,22,18]
        area=(0,0,1280,960)
        self.assertIsNone(filter_review(box,None,area,5))
        self.assertEqual(filter_review(box,None,area,7),box)
        self.assertEqual(filter_review(box,box,area,5),box)
        self.assertIsNone(filter_review(box,[90,90,104,100],area,5))
        self.assertIsNone(filter_review(None,None,area,7))

    def test_short_read(self):
        with self.assertRaises(ValueError):
            analyze(dict(decoded=3,stamps=[0,1]),[])

    def test_memory(self):
        samples=[dict(frames=i,decoder=1024,rss=2**20,fds=6) for i in range(1,12)]
        data=dict(decoded=12,stamps=list(range(12)),r3=[dict(index=11,compute_ms=7,start_age_ms=1)],observer=[],cache=False)
        result=analyze(data,samples)
        self.assertEqual(result["memory"]["rss"]["delta_mib"],0)
        self.assertEqual(result["skipped"],11)
