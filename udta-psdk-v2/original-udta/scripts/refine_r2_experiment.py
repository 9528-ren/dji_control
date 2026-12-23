"""Select checkpoints internally; freeze; score new reserved public videos."""
from pathlib import Path
import json,hashlib,subprocess,sys,time,shutil,os
from datetime import datetime,timezone
from scripts.refine_r2_prepare import WORK,SOURCE


def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()


def call(module,args,log):
    with log.open('w') as f:subprocess.run([sys.executable,'-u','-m',module,*args],check=True,stdout=f,stderr=subprocess.STDOUT)


def val(weights,name,legacy=False):
    p=WORK/'validation'/name/'summary.json'
    if not p.exists():call('scripts.refine_r2_eval',['--weights',str(weights),'--name',name]+(['--legacy-only'] if legacy else []),WORK/(name+'_validation.log'))
    result=json.loads(p.read_text())
    if result['weights_sha256']!=sha(weights):raise ValueError('Validation weight changed')
    return result


def checkpoint_state(path):
    import torch
    c=torch.load(path,map_location='cpu');model=c.get('ema') or c['model'];h=hashlib.sha256()
    for name,tensor in sorted(model.float().state_dict().items()):h.update(name.encode());h.update(tensor.cpu().numpy().tobytes())
    return h.hexdigest()


def bundle(name,weights,confidence):
    b=WORK/'replay'/name
    for folder in ('baseline','prepared'): (b/folder).mkdir(parents=True,exist_ok=True)
    for name in ('train_init.pt','deployed_field_server.py','local_tiled_field_server.py','person.onnx'):
        p=b/'baseline'/name
        if not p.exists():p.symlink_to(WORK/'baseline'/name)
    for name in ('trainval_manifest.jsonl','test_manifest.jsonl'):
        p=b/'prepared'/name
        if not p.exists():p.symlink_to(WORK/'prepared'/('base_manifest.jsonl' if name=='trainval_manifest.jsonl' else name))
    for name,target in [('vendor',SOURCE/'vendor'),('sources',SOURCE/'sources'),('raw',SOURCE/'raw')]:
        p=b/name
        if not p.exists():p.symlink_to(target,target_is_directory=True)
    (b/'training_complete.json').write_text(json.dumps({'best':str(weights)}))
    frozen=dict(config='trained_640',candidate_confidence=confidence,weights_sha256=sha(weights),baseline_sha256=sha(WORK/'baseline/train_init.pt'),
                test_manifest_sha256=sha(WORK/'prepared/test_manifest.jsonl'),eval_code_sha256=sha(Path('scripts/refine_r2_replay.py')),
                frozen_at=datetime.now(timezone.utc).isoformat(),policy='New FRED cohort scored only after internal selection; exact deployed auxiliary retained')
    if (b/'freeze.json').exists():
        old=json.loads((b/'freeze.json').read_text());assert all(old[k]==frozen[k] for k in ('candidate_confidence','weights_sha256','baseline_sha256','test_manifest_sha256','eval_code_sha256'))
    else:(b/'freeze.json').write_text(json.dumps(frozen,indent=2))
    return b


def main():
    w=WORK;deadline=time.monotonic()+5400
    while not (w/'training_complete.json').exists():
        if time.monotonic()>deadline:raise TimeoutError('Training did not complete')
        time.sleep(5)
    if not (w/'selection.json').exists():
        val(w/'baseline/train_init.pt','deployment_init')
        val(SOURCE/'runs/joint_yolo26n_p2/weights/best.pt','round1_legacy',True)
        paths=sorted((w/'runs/refine_r2/weights').glob('epoch*.pt'))+[w/'runs/refine_r2/weights/best.pt',w/'runs/refine_r2/weights/last.pt']
        unique={};candidates=[]
        for path in paths:
            state=checkpoint_state(path)
            if state in unique:continue
            name='candidate_'+path.stem;unique[state]=name;s=val(path,name);m=s['metrics']['all']['merged']
            candidates.append(dict(name=name,path=str(path),state_sha256=state,metrics=m,eligible=(m['precision'] or 0)>=.80))
        pool=[c for c in candidates if c['eligible']]
        chosen=max(pool or candidates,key=lambda c:c['metrics']['selection_score'])
        selected=w/'selected';selected.mkdir(exist_ok=True);copy=selected/'best.pt';shutil.copy2(chosen['path'],copy)
        from ultralytics.utils.torch_utils import strip_optimizer
        strip_optimizer(copy)
        assert checkpoint_state(copy)==chosen['state_sha256']
        selected_summary=json.loads((w/'validation'/chosen['name']/'summary.json').read_text());base=selected_summary['confidence_curve']['0.25']
        thresholds=[]
        for key,m in selected_summary['confidence_curve'].items():
            if (m['precision'] or 0)>=.90 and m['small_recall']>=base['small_recall']*.8 and (m['recall'] or 0)>=(base['recall'] or 0)*.9:
                thresholds.append((m['f1'],float(key)))
        confidence=max(thresholds)[1] if thresholds else .25
        selection=dict(chosen=chosen,candidates=candidates,weights=str(copy),weights_sha256=sha(copy),precision_gate_met=bool(pool),
            candidate_confidence=confidence,calibration_target_met=bool(thresholds),
            protocol=json.loads((w/'plan.json').read_text()),frozen_at=datetime.now(timezone.utc).isoformat(),fresh_test_predictions_seen=False)
        (w/'selection.json').write_text(json.dumps(selection,indent=2));print('R2_SELECTED',chosen['name'],confidence,flush=True)
    selection=json.loads((w/'selection.json').read_text())
    expected=json.loads((w/'sources/fred_selection.json').read_text())['sequences']
    while not all((w/'raw/fred_rgb'/Path(e['path']).stem/'canonical_manifest.json').exists() for e in expected):
        if time.monotonic()>deadline:raise TimeoutError('Fresh FRED download incomplete')
        time.sleep(5)
    if not (w/'prepared/test_manifest.jsonl').exists():call('scripts.refine_r2_fred_prepare',[],w/'test_prepare.log')
    selected=Path(selection['weights']);schemes=[('deployment',w/'baseline/train_init.pt',.25,'baseline_640'),
        ('round1',SOURCE/'runs/joint_yolo26n_p2/weights/best.pt',.25,'trained_640'),('round2_fixed',selected,.25,'trained_640')]
    if selection['candidate_confidence']!=.25:schemes.append(('round2_calibrated',selected,selection['candidate_confidence'],'trained_640'))
    results={}
    for name,weights,confidence,config in schemes:
        b=bundle(name,weights,confidence);p=b/'evaluation'/('test_'+config)/'summary.json'
        if not p.exists():call('scripts.refine_r2_replay',['--work',str(b),'--dataset','test','--config',config,'--confidence',str(confidence)],w/(name+'_test.log'))
        results[name]=json.loads(p.read_text());print('R2_NEW_HOLDOUT_COMPLETE',name,flush=True)
    (w/'new_holdout_results.json').write_text(json.dumps(results,indent=2))
    call('scripts.public_joint_export',['--work',str(w/'replay/round2_fixed')],w/'export.log')
    call('scripts.public_joint_parity',['--work',str(w/'replay/round2_fixed'),'--trained'],w/'export_parity.log')
    (w/'experiment_complete.json').write_text(json.dumps(dict(completed_at=datetime.now(timezone.utc).isoformat(),selection=str(w/'selection.json'),
        weights=str(selected),fresh_holdout=str(w/'new_holdout_results.json'),deployment='Offline only; no device installation or control'),indent=2))
    print('R2_EXPERIMENT_COMPLETE',flush=True)


if __name__=='__main__':main()
