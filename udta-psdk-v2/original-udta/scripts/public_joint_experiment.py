"""Run internal ablations, freeze a candidate, then score the independent test."""
import argparse,hashlib,json,os,subprocess,sys
from datetime import datetime,timezone
from pathlib import Path


def digest(path):return hashlib.sha256(path.read_bytes()).hexdigest()


def run(work,dataset,config):
    output=work/'evaluation'/f'{dataset}_{config}'
    if (output/'summary.json').exists():
        result=json.loads((output/'summary.json').read_text())
        weights=work/'baseline/train_init.pt' if config=='baseline_640' else Path(json.loads((work/'training_complete.json').read_text())['best'])
        if result['weights_sha256']!=digest(weights) or result['eval_code_sha256']!=digest(Path(__file__).with_name('public_joint_eval.py')):
            raise ValueError(f'Stale result cannot be reused: {output}')
        return result
    if output.exists():raise RuntimeError(f'Incomplete evaluation needs inspection: {output}')
    with (work/f'eval_{dataset}_{config}.log').open('w') as log:
        subprocess.run([sys.executable,'-u','-m','scripts.public_joint_eval','--work',str(work),
                        '--dataset',dataset,'--config',config],check=True,stdout=log,stderr=subprocess.STDOUT)
    return json.loads((output/'summary.json').read_text())


def main(work):
    if not (work/'training_complete.json').exists():raise ValueError('Training must finish before timing/selection')
    if not (work/'prepared/quality_audit.json').exists():raise ValueError('Data quality audit required')
    plan=json.loads((work/'experiment_plan.json').read_text())
    if not (work/'freeze.json').exists():
        summaries={c:run(work,'images',c) for c in ('baseline_640','trained_640','trained_960','trained_tiled_640')}
        for c in ('baseline_640','trained_640','trained_960','trained_tiled_640','diagnostic_nomotion'):run(work,'streams',c)
        def rank(config):
            s=summaries[config];m=s['stages']['merged_crop'];p=m['precision'] or 0;r=m['recall'] or 0
            f2=5*p*r/(4*p+r) if p+r else 0
            return f2,-s['timing']['p95_ms']
        config=max(('trained_640','trained_960','trained_tiled_640'),key=rank)
        trained=Path(json.loads((work/'training_complete.json').read_text())['best'])
        frozen=dict(config=config,weights_sha256=digest(trained),
                    baseline_sha256=digest(work/'baseline/train_init.pt'),
                    test_manifest_sha256=digest(work/'prepared/test_manifest.jsonl'),
                    eval_code_sha256=digest(Path(__file__).with_name('public_joint_eval.py')),
                    frozen_at=datetime.now(timezone.utc).isoformat(),criterion=plan['selection_criterion'],
                    internal_ranks={c:rank(c) for c in ('trained_640','trained_960','trained_tiled_640')},
                    independent_test_predictions_seen=False,auxiliary_model=summaries[config]['coco_auxiliary'],
                    detector_only_selection=True,flight_or_tracking_acceptance=False)
        (work/'freeze.json').write_text(json.dumps(frozen,indent=2))
        print('FROZEN',config,flush=True)
    frozen=json.loads((work/'freeze.json').read_text())
    run(work,'test','baseline_640');run(work,'test',frozen['config'])
    print('EXPERIMENT_COMPLETE',flush=True)


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--work',type=Path,default=Path('/media/stafff/data2/UDTA_training/public_joint_20261208'))
    main(p.parse_args().work)
