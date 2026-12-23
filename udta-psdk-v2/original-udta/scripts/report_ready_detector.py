"""Make the accuracy gate and evidence reviewable from the cached predictions."""
import hashlib
import html
import json
from pathlib import Path
import cv2
import numpy as np
from scripts.validate_ready_detector import WORK, ROOT, WEIGHT
from scripts.public_joint_eval import box_iou


def main():
    frozen=json.loads((WORK/'frozen.json').read_text())
    independent=json.loads((WORK/'independent.json').read_text())
    field=json.loads((WORK/'field.json').read_text())
    choice=frozen['selected']
    selected=field[choice['mode']]['frozen_threshold']
    stages={'internal':choice['metrics'],'independent_outdoor':independent['outdoor'],'field_positive_frames':selected}
    gate=dict(requirement=dict(precision=.9,recall=.9,confirmed_by_user=True),
              stages={name:dict(precision=m['precision'],recall=m['recall'],tp=m['tp'],fp=m['fp'],
                               targets=m['targets'],passes=m['precision']>=.9 and m['recall']>=.9) for name,m in stages.items()},
              overall_pass=False,field_confirmed_negative_frames=0,
              limitations=['Only one already inspected field flight. Field frames excluded from training and selection.',
                           'Public internal set is reused development data. Upstream source reuse not exhaustively audited.',
                           'FRED has dark or occluded author boxes. Results use the existing RGB-box policy.',
                           'SPAE author implementation and trained weights remain unavailable. This is a separately identified ready-trained bridge candidate.',
                           'Existing shared summary size bins are fixed640 references. Actual1280 size bins below override its input-size descriptions.'],
              weight_sha256=hashlib.sha256(WEIGHT.read_bytes()).hexdigest(),
              frozen_policy_sha256=hashlib.sha256((WORK/'frozen.json').read_bytes()).hexdigest())
    (WORK/'acceptance.json').write_text(json.dumps(gate,indent=2))
    sizing={}
    for stage,file in [('internal','board1280_internal.jsonl'),('independent_outdoor','independent.jsonl'),('field','board1280_field.jsonl')]:
        bins={k:dict(targets=0,hits=0) for k in ['<8','8-16','16-32','>=32']}
        for r in map(json.loads,(WORK/file).read_text().splitlines()):
            if stage=='independent_outdoor' and r['id'].startswith('fred_r2_187_'):
                continue
            predictions=[p for p in r['predictions'] if p[4]>=choice['threshold']]
            from scripts.public_joint_eval import match
            hits,_=match(r['truth'],predictions)
            gain=min(1280/r['width'],960/r['height'])
            for i,(a,b,c,d) in enumerate(r['truth']):
                side=min(c-a,d-b)*gain
                key='<8' if side<8 else '8-16' if side<16 else '16-32' if side<32 else '>=32'
                bins[key]['targets']+=1
                bins[key]['hits']+=i in hits
        sizing[stage]=bins
    (WORK/'actual_input_size_bins.json').write_text(json.dumps(sizing,indent=2))
    review=ROOT/'output/field_review_20261208_r2'
    sources={r['id']:r for r in json.loads((review/'batch.json').read_text())}
    predictions=[json.loads(line) for line in (WORK/'board1280_field.jsonl').read_text().splitlines()]
    from scripts.public_joint_eval import source_canvas
    illustrations=[]
    for i in [0,8,18,28,38]:
        r=predictions[i]
        src=sources[r['id']]
        frame=cv2.imread(str(review/src['image']))
        image,_,_=source_canvas(frame,[])
        for a,b,c,d in r['truth']:
            gain=min(1280/r['width'],960/r['height'])
            left=(1280-round(r['width']*gain))//2
            top=(960-round(r['height']*gain))//2
            cv2.rectangle(image,(round(a*gain+left),round(b*gain+top)),(round(c*gain+left),round(d*gain+top)),(0,255,0),2)
        for a,b,c,d,s in r['predictions']:
            if s<choice['threshold']:
                continue
            gain=min(1280/r['width'],960/r['height'])
            left=(1280-round(r['width']*gain))//2
            top=(960-round(r['height']*gain))//2
            cv2.rectangle(image,(round(a*gain+left),round(b*gain+top)),(round(c*gain+left),round(d*gain+top)),(0,0,255),2)
        name='field_example_'+str(i)+'.jpg'
        cv2.imwrite(str(WORK/name),image)
        illustrations.append(f'<figure><figcaption>{html.escape(src["source_id"])} {src["time_s"]:.2f}s · 绿框为人工标注，红框为预测</figcaption><img width="960" src="{name}"></figure>')
    rows=''.join(f'<tr><td>{name}</td><td>{m["precision"]:.1%}</td><td>{m["recall"]:.1%}</td><td>{m["tp"]}/{m["targets"]}</td><td>{m["fp"]}</td><td>{"通过" if m["passes"] else "未通过"}</td></tr>' for name,m in gate['stages'].items())
    contrasts=''.join(f'<tr><td>{mode}</td><td>{r["author_threshold"]["tp"]}/39</td><td>{r["author_threshold"]["fp"]}</td><td>{r["median_ms"]:.1f} ms</td></tr>' for mode,r in field.items())
    commands='bash scripts/run_env.sh -m scripts.validate_ready_detector\nbash scripts/run_env.sh -m scripts.validate_ready_independent\n.venv/bin/python -m scripts.report_ready_detector'
    (WORK/'commands.txt').write_text('cd '+str(ROOT)+'\n'+commands+'\n')
    document=f'''<!doctype html><meta charset="utf-8"><title>现成检测器准确率验收</title><style>body{{font:17px sans-serif;max-width:1100px;margin:40px auto;line-height:1.6}}table{{border-collapse:collapse}}td,th{{border:1px solid #aaa;padding:8px}}img{{max-width:100%}}pre{{white-space:pre-wrap}}</style>
    <h1>现成检测器准确率验收</h1><p>本轮未达到现场精确率和召回率均90%的目标。冻结配置为发布者YOLO26s无人机专用权重、板端模拟画布、1280输入、阈值0.10。它用于补充可直接运行的现成权重证据，SPAE作者权重仍待取得。</p>
    <table><tr><th>集合</th><th>精确率</th><th>召回率</th><th>命中/真值</th><th>未匹配预测</th><th>90/90门槛</th></tr>{rows}</table>
    <p>实飞39帧均有目标，0帧确认无目标。未匹配预测含定位误差和背景错误。相同架次已多次回放，结果用于现场回归。FRED室外7段共84秒，按12Hz评估，遵循作者RGB框口径，存在暗处和遮挡标签。</p>
    <p>内部验证选择配置后保存frozen.json，再进行现场打分。内部开发集1082帧，不代表独立验收。发布者列出的训练来源可能有未知网页复用，完整源级去重尚未核实。</p>
    <table><tr><th>预先设定对照，统一阈值0.40</th><th>实飞命中</th><th>未匹配预测</th><th>桌面中位耗时</th></tr>{contrasts}</table>
    <p>RTX4060 FP32，耗时包括预处理、推理和合并，排除视频解码、图传、跟踪与飞控。native模式使用4K原片，现场是否可用此分辨率仍待板端验证。自动切片覆盖全画面，无人工指定目标位置。</p>
    <p>actual_input_size_bins.json按实际1280输入短边统计。原共享汇总中的fixed640是固定比较基准，其best_complete_input尺寸描述沿用旧640实现，请使用此独立尺寸文件。</p>
    <p>下一步需要SPAE-YOLOv8作者提供匹配的源码、Det-Fly训练权重或ONNX、预处理和后处理配置及使用许可。论文网页作者栏选择通讯作者Xiaogang Fu。申请内容可用“用于DJI Matrice4E和Manifold3的合作无人机跟随研究，请提供论文SPAE-YOLOv8可复现推理包，包括模型配置、自定义算子、训练权重或ONNX、类别映射、预后处理、导出命令及许可。”取得后放在output/off_the_shelf_20261208/incoming_spae/，告知实际文件名。</p>
    <p><a href="https://www.mdpi.com/1424-8220/26/11/3424">SPAE作者论文</a> · <a href="https://github.com/NTU-ICG/multidrone-detection-tracking/tree/36bebbed8e28a6a8d327e9bed37b97d0abc75677">Drone-YOLOSORT作者源码</a> · <a href="https://huggingface.co/illimax/yolo26s-drone/tree/f5309759bd1248b5889013aa0509390ecf17a8db">本轮权重发布版本</a></p>
    <pre>{html.escape(commands)}</pre>{''.join(illustrations)}'''
    (WORK/'report.html').write_text(document)
    print(json.dumps(gate['stages'],ensure_ascii=False))

if __name__=='__main__':
    main()
