"""Audit completed trials against raw CSV; fail closed on missing trials."""
import csv
import argparse
import json
from pathlib import Path
import numpy as np

ROOT=Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser()
parser.add_argument('--results-dir',type=Path,default=ROOT/'results')
RESULTS=parser.parse_args().results_dir.resolve()
count=0
for model in ['LETrack','SGLATrack','AVTrack','broadcast']:
    for n,scenarios in [(3,['straight','turn','occlusion','comm_loss','distractor','blur']),(2,['turn','comm_loss'])]:
        for sc in scenarios:
            for seed in [0,1,2]:
                d=RESULTS/f'{model}_{sc}_n{n}_s{seed}'
                s=json.loads((d/'summary.json').read_text())
                rows=list(csv.DictReader((d/'frames.csv').open()))
                assert len(rows)==150*n,(d,'frame count')
                measured=[r for r in rows if float(r['t'])>=2]
                error=np.array([float(r['error_m']) for r in measured])
                clearance=min(float(r['clearance_m']) for r in measured)
                assert np.isfinite(error).all()
                assert abs(float(np.sqrt(np.mean(error**2)))-s['formation_rmse_m'])<1e-10
                assert bool(np.mean(error<=3)>=.95 and clearance>=4)==s['follow_success']
                # Pairwise separation must agree with recorded positions at each timestamp.
                for offset in range(0,len(rows),n):
                    batch=rows[offset:offset+n]
                    pos=np.array([[float(r[k]) for k in ['x','y','z']] for r in batch])
                    lead=np.array([float(batch[0][k]) for k in ['leader_x','leader_y','leader_z']])
                    for j,r in enumerate(batch):
                        expected=min(np.linalg.norm(pos[j]-lead),*(np.linalg.norm(pos[j]-pos[k]) for k in range(n) if k!=j))
                        assert abs(expected-float(r['clearance_m']))<1e-9
                count+=1
print(f'PASS: {count} trials; frame counts, metrics, finite values, and simultaneous-state clearance checked.')
