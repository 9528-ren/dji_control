"""Sequential GPU trials: no concurrent processes competing for timing results."""
import argparse
import json
import subprocess
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser()
p.add_argument('--models',nargs='+',default=['LETrack','SGLATrack','AVTrack','broadcast'])
p.add_argument('--seeds',nargs='+',type=int,default=[0,1,2])
p.add_argument('--prefix',default='',help='New subdirectory under results, e.g. my_validation_01')
a=p.parse_args()
if Path(a.prefix).is_absolute() or '..' in Path(a.prefix).parts:
    p.error('--prefix must be a relative subdirectory without ..')
for model in a.models:
    for followers,scenarios in [(3,['straight','turn','occlusion','comm_loss','distractor','blur']),
                                (2,['turn','comm_loss'])]:
        for scenario in scenarios:
            for seed in a.seeds:
                rid=f'{model}_{scenario}_n{followers}_s{seed}'
                if a.prefix:rid=str(Path(a.prefix)/rid)
                d=ROOT/'results'/rid
                if (d/'summary.json').exists():continue
                d.mkdir(parents=True,exist_ok=True)
                cmd=['bash',str(ROOT/'scripts/run_env.sh'),str(ROOT/'scripts/simulate.py'),
                     '--model',model,'--scenario',scenario,'--followers',str(followers),
                     '--seed',str(seed),'--run-id',rid]
                if seed==0 and followers==3 and scenario in ['turn','occlusion','comm_loss']:
                    cmd+=['--video']
                with (d/'run.log').open('w') as f:
                    result=subprocess.run(cmd,stdout=f,stderr=subprocess.STDOUT,cwd=ROOT)
                if result.returncode:
                    print((d/'run.log').read_text(),flush=True)
                    raise SystemExit(f'FAILED: {rid}')
                s=json.loads((d/'summary.json').read_text())
                print(rid,'success=',s['follow_success'],'rmse=',round(s['formation_rmse_m'],3),flush=True)
