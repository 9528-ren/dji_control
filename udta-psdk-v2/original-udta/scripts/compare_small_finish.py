"""Select snapshots on public data, freeze modes, then evaluate the field scene."""
import json
from pathlib import Path
import shutil
import subprocess
import sys
import time

from scripts.compare_small_eval import WORK

REPO=Path(__file__).resolve().parents[1]


def run(python,module,arguments,log):
    with (WORK/log).open('w') as stream:
        subprocess.run([str(python),'-m',module,*map(str,arguments)],cwd=REPO,
                       stdout=stream,stderr=subprocess.STDOUT,check=True)


def main():
    python=REPO/'.venv/bin/python'
    rtm_python=WORK/'rtm_env/bin/python'
    while not ((WORK/'yolo11s_complete.json').exists() and (WORK/'rtmdet_complete.json').exists()):
        time.sleep(10)
    (WORK/'selected').mkdir(exist_ok=True)
    shutil.copy2('/media/stafff/data2/UDTA_training/small_hardneg_20261208_r2/selected/best.pt',
                 WORK/'selected/yolo26p2.pt')
    for name,backend,executable,suffix in [('yolo11s','yolo',python,'.pt'),('rtmdet_s','rtm',rtm_python,'.pth')]:
        directory=WORK/'runs'/name
        files=list((directory/'weights').glob('*.pt')) if backend=='yolo' else list(directory.glob('epoch_*.pth'))+list(directory.glob('best*.pth'))
        files=sorted(p for p in files if 'last' not in p.name)
        candidates=[]
        for index,weights in enumerate(files):
            candidate=f'{name}_snapshot{index}'
            path=WORK/'evaluation'/candidate/'full640/summary.json'
            if not path.exists():
                run(executable,'scripts.compare_small_eval',
                    ['--backend',backend,'--weights',weights,'--name',candidate,'--mode','full640'],f'{candidate}.log')
            candidates.append(json.loads(path.read_text()))
        eligible=[c for c in candidates if c['metrics']['precision']>=.8]
        choice=max(eligible or candidates,key=lambda c:c['metrics']['small_f2'])
        selected=WORK/'selected'/(name+suffix)
        if not selected.exists():
            shutil.copy2(choice['weights'],selected)
            run(executable,'scripts.compare_small_strip',['--path',selected,'--backend',backend],f'{name}_strip.log')
        (WORK/(name+'_checkpoint_selection.json')).write_text(json.dumps(dict(candidates=candidates,choice=choice),indent=2))
        for mode in ('full640','full960','tiles640','tiles640_border'):
            if not (WORK/'evaluation'/name/mode/'summary.json').exists():
                run(executable,'scripts.compare_small_eval',
                    ['--backend',backend,'--weights',selected,'--name',name,'--mode',mode],f'{name}_{mode}.log')
    run(python,'scripts.compare_small_field',['--freeze'],'freeze.log')
    run(python,'scripts.compare_small_precision',[],'precision_freeze.log')
    for name,backend,executable in [('yolo26p2','yolo',python),('yolo11s','yolo',python),('rtmdet_s','rtm',rtm_python)]:
        if not (WORK/'benchmark'/(name+'.json')).exists():
            run(executable,'scripts.compare_small_benchmark',['--name',name,'--backend',backend],f'{name}_benchmark.log')
        if not (WORK/'independent'/name/'summary.json').exists():
            run(executable,'scripts.compare_small_independent',['--name',name,'--backend',backend],f'{name}_independent.log')
        if not (WORK/'field'/name/'summary.json').exists():
            run(executable,'scripts.compare_small_field',['--name',name,'--backend',backend],f'{name}_field.log')
    run(python,'scripts.compare_small_examples',[],'examples.log')
    choices=json.loads((WORK/'frozen_selection.json').read_text())['choices']
    eligible=[c for c in choices if c['metrics']['precision']>=.8]
    winner=max(eligible or choices,key=lambda c:c['metrics']['small_f2'])
    executable=rtm_python if winner['name']=='rtmdet_s' else python
    if not (WORK/'continuous_replay').exists():
        run(executable,'scripts.compare_small_video',[],'continuous_replay.log')
    run(python,'scripts.compare_small_strict_scores',[],'precision_scores.log')
    run(python,'scripts.compare_small_localization',[],'localization.log')
    if not (WORK/'acquisition_filters/summary.json').exists():
        run(python,'scripts.compare_small_gates',[],'acquisition_filters.log')
    run(python,'scripts.compare_small_report',[],'report.log')
    (WORK/'comparison_complete.json').write_text(json.dumps(dict(status='offline comparison complete')))


if __name__=='__main__':
    main()
