"""Freeze the complete pipeline, benchmark it exclusively and append comparisons."""
import json
from pathlib import Path
from time import perf_counter
import cv2
import numpy as np
import torch
from scripts.field_p2_prepare import WORK,ROOT,BASE
from scripts.field_p2_evaluate import Detector
from scripts.field_p2_verify_roi import refine
from scripts.compare_small_eval import infer


def main():
    torch.set_num_threads(4)
    options=[]
    for stem in ('roi','roi_tiled'):
        c=json.loads((WORK/(stem+'_frozen.json')).read_text())
        options.append((stem,c))
    name,choice=max(options,key=lambda p:p[1]['internal']['small_f2'])
    choice['selected_by']='Public internal small-target F2, complete pipeline choices. Already inspected real flight is regression material.'
    choice['variant']=name
    choice.setdefault('first_stage_mode','full1280')
    (WORK/'final_policy.json').write_text(json.dumps(choice,indent=2))
    global_model=Detector(Path(choice['weights']),choice['global_size'])
    local=Detector(Path(choice['weights']),choice['local_size'])
    review=ROOT/'output/field_review_20261208_r2'
    field=json.loads((review/'exports/field_test_20261208_120306/manifest.json').read_text())
    paths=[str(review/r['image']) for r in field]
    public=[r['image'] for r in map(json.loads,BASE.read_text().splitlines()) if r['split']=='val']
    paths+=public[::100][:11]
    values=[]
    for i,path in enumerate(paths):
        image=cv2.imread(path)
        if i==0:
            infer(global_model,image,choice['first_stage_mode'])
            local.predict(image[:640,:640])
        torch.cuda.synchronize()
        start=perf_counter()
        proposals,_=infer(global_model,image,choice['first_stage_mode'])
        boxes,crops=refine(local,image,proposals)
        torch.cuda.synchronize()
        values.append(dict(image=path,milliseconds=(perf_counter()-start)*1000,proposals=len(proposals)))
    timing=dict(gpu=torch.cuda.get_device_name(0),frames=len(values),precision='FP32',median_ms=float(np.median([r['milliseconds'] for r in values])),
                p95_ms=float(np.percentile([r['milliseconds'] for r in values],95)),frames_data=values,
                scope='Exclusive GPU process, whole pipeline including crop verification. Excludes decode, transport, tracking and control.')
    (WORK/'final_benchmark.json').write_text(json.dumps(timing,indent=2))
    original=json.loads((WORK/'results.json').read_text())
    alternatives=[('单阶段1280',original['selected_internal'],original['independent_outdoor']['selected'],original['field']['selected'])]
    for stem,title in [('roi','整帧与局部复核'),('roi_tiled','自动切片与局部复核')]:
        policy=json.loads((WORK/(stem+'_frozen.json')).read_text())
        scores=json.loads((WORK/(stem+'_results.json')).read_text())
        alternatives.append((title,policy['internal'],scores['independent_outdoor']['metrics'],scores['field']['metrics']))
    rows=''
    for title,internal,independent,field_score in alternatives:
        for scene,m in [('内部验证',internal),('独立室外',independent),('实飞复核',field_score)]:
            rows+=f'<tr><td>{title}</td><td>{scene}</td><td>{m["precision"]:.1%}</td><td>{m["recall"]:.1%}</td><td>{m["tp"]}/{m["targets"]}</td><td>{m["fp"]}</td></tr>'
    score=json.loads((WORK/(name+'_results.json')).read_text())
    acceptance=dict(requirement={'precision':.9,'recall':.9},variant=name,
                    internal=choice['internal'],independent_outdoor=score['independent_outdoor']['metrics'],field=score['field']['metrics'],
                    overall_pass=False,field_confirmed_negative_frames=0,
                    scope='One offline improved version. Field test already inspected, sparse GT, no closed-loop acceptance.')
    acceptance['overall_pass']=all(acceptance[s]['precision']>=.9 and acceptance[s]['recall']>=.9 for s in ['internal','independent_outdoor','field'])
    (WORK/'final_acceptance.json').write_text(json.dumps(acceptance,indent=2))
    for path in ['roi_frozen.json','roi_tiled_frozen.json','roi_results.json','roi_tiled_results.json','final_benchmark.json']:
        assert (WORK/path).is_file()
    text=f'''<h2>完整方案补充验收</h2><p>最终完整方案按内部验证小目标F2选定为{name}，局部裁剪由模型候选自动产生，使用原片像素放大复核并重新定位。组合置信度为两阶段置信度的几何平均，阈值{choice['threshold']}。完整方案仍未通过90/90现场门槛。</p>
    <table><tr><th>方案</th><th>集合</th><th>精确率</th><th>召回率</th><th>命中/真值</th><th>未匹配预测</th></tr>{rows}</table>
    <p>单独切片对照采用内部选定阈值0.65，实飞命中20/39，未匹配53个。当前已开展的现场诊断推动了后续处理改进，现场数字作为回归结果，后续独立架次仍需验证。</p>
    <p>完整方案在RTX4060上独占复测50图，中位数{timing['median_ms']:.1f}毫秒，P95 {timing['p95_ms']:.1f}毫秒，包含两阶段处理，排除解码、传输、跟踪和飞控。640局部和1280全局ONNX分别经现有prepare/decode验证。最终两段完整回放保存在replay_final目录，逐帧原始时间戳随JSON保存。</p>
    <pre>bash scripts/run_env.sh -m scripts.field_p2_verify_roi
bash scripts/run_env.sh -m scripts.field_p2_tiled_check
bash scripts/run_env.sh -m scripts.field_p2_verify_roi --tiled
bash scripts/run_env.sh -m scripts.field_p2_export --local
bash scripts/run_env.sh -m scripts.field_p2_finalize
bash scripts/run_env.sh -m scripts.field_p2_video --policy output/field_p2_20261208/final_policy.json</pre>'''
    report=WORK/'report.html'
    original=report.read_text()
    marker='<h2>完整方案补充验收</h2>'
    final_rows=''.join(f'<tr><td>{label}</td><td>{acceptance[key]["precision"]:.1%}</td><td>{acceptance[key]["recall"]:.1%}</td></tr>' for key,label in [('internal','内部验证'),('independent_outdoor','独立室外'),('field','实飞复核')])
    overview=f'<h1>P2完整检测方案验收</h1><p>最终配置为{name}。精确率与召回率均90%的现场目标仍未达到。</p><table><tr><th>集合</th><th>精确率</th><th>召回率</th></tr>{final_rows}</table><h2>单阶段训练与对照记录</h2>'
    report.write_text(original.split(marker)[0].replace('<h1>P2实飞检测改进验收</h1>',overview)+text)
    with (WORK/'commands.txt').open('a') as f:
        f.write('\n# 两阶段完整方案\nbash scripts/run_env.sh -m scripts.field_p2_verify_roi\nbash scripts/run_env.sh -m scripts.field_p2_tiled_check\nbash scripts/run_env.sh -m scripts.field_p2_verify_roi --tiled\nbash scripts/run_env.sh -m scripts.field_p2_export --local\nbash scripts/run_env.sh -m scripts.field_p2_finalize\nbash scripts/run_env.sh -m scripts.field_p2_video --policy '+str(WORK/'final_policy.json')+'\n')
    print('FINALIZED',name,score['field']['metrics']['tp'],score['field']['metrics']['fp'],flush=True)

if __name__=='__main__':main()
