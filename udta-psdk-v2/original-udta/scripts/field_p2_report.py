"""Report the complete P2 experiment, size bins, delivery hashes and failures."""
import hashlib
import html
import json
from pathlib import Path
import cv2
import numpy as np
from scripts.field_p2_prepare import WORK,ROOT
from scripts.public_joint_eval import source_canvas,box_iou,match
from scripts.compare_small_eval import positions


def actual_size_bins(records,choice):
    bins={key:dict(targets=0,hits=0) for key in ('<8','8-16','16-32','>=32')}
    for r in records:
        pred=[p for p in r['predictions'] if p[4]>=choice['threshold']]
        hits,_=match(r['truth'],pred)
        for i,(a,b,c,d) in enumerate(r['truth']):
            gain=min(1280/r['width'],960/r['height'])*choice['size']/1280
            if choice['mode'].startswith('tiles'):
                local=min(1.,1920/r['width'])
                width=round(r['width']*local)
                height=round(r['height']*local)
                contained=any(a*local>=x and b*local>=y and c*local<=x+min(640,width) and d*local<=y+min(640,height)
                              for x in positions(width,640) for y in positions(height,640))
                if contained:gain=max(gain,local*640/max(min(640,width),min(640,height)))
            side=min(c-a,d-b)*gain
            key='<8' if side<8 else '8-16' if side<16 else '16-32' if side<32 else '>=32'
            bins[key]['targets']+=1
            bins[key]['hits']+=i in hits
    return bins


def main():
    results=json.loads((WORK/'results.json').read_text())
    frozen=json.loads((WORK/'frozen.json').read_text())
    choice=frozen['choice']
    audit=json.loads((WORK/'audit.json').read_text())
    stages={'内部验证':results['selected_internal'],'独立室外':results['independent_outdoor']['selected'],'实飞复核帧':results['field']['selected']}
    acceptance=dict(requirement={'precision':.9,'recall':.9},stages={name:dict(tp=m['tp'],fp=m['fp'],targets=m['targets'],
         precision=m['precision'],recall=m['recall'],passed=m['precision']>=.9 and m['recall']>=.9) for name,m in stages.items()},
         complete_offline=True,overall_pass=all(m['precision']>=.9 and m['recall']>=.9 for m in stages.values()),
         field_negative_frames=0,closed_loop_verification=False,board_runtime_verified=False)
    (WORK/'acceptance.json').write_text(json.dumps(acceptance,indent=2,ensure_ascii=False))
    paths=list((WORK/'evaluation').glob('*.jsonl'))
    verification={str(p.relative_to(WORK)):dict(sha256=hashlib.sha256(p.read_bytes()).hexdigest(),
         frames=sum(1 for _ in p.open())) for p in paths}
    files=['manifest.jsonl','yolo26s_field_p2.yaml','init.pt','frozen.json','results.json']
    for name in files:verification[name]=dict(sha256=hashlib.sha256((WORK/name).read_bytes()).hexdigest())
    (WORK/'verification.json').write_text(json.dumps(verification,indent=2))
    reviewed=ROOT/'output/field_review_20261208_r2'
    sources={r['id']:r for r in json.loads((reviewed/'batch.json').read_text())}
    records=[json.loads(line) for line in (WORK/'evaluation/field_selected.jsonl').read_text().splitlines()]
    internal_name='internal1280.jsonl' if choice['mode']=='full1280' else 'internal_tiles.jsonl' if choice['mode'].startswith('tiles') else Path(choice['weights']).stem+'_internal640.jsonl'
    actual={}
    for title,filename in [('internal',internal_name),('independent_outdoor','independent_outdoor_selected.jsonl'),('field','field_selected.jsonl')]:
        cached=[json.loads(line) for line in (WORK/'evaluation'/filename).read_text().splitlines()]
        actual[title]=actual_size_bins(cached,choice)
    (WORK/'actual_input_size_bins.json').write_text(json.dumps(actual,indent=2))
    examples=[]
    localization={str(t):0 for t in (.1,.3,.5)}
    size_bins={key:dict(targets=0,hits=0) for key in ('<8','8-16','16-32','>=32')}
    for r in records:
        pred=[p for p in r['predictions'] if p[4]>=choice['threshold']]
        for t in (.1,.3,.5):
            ious=box_iou(r['truth'],[p[:4] for p in pred]) if pred else np.zeros((len(r['truth']),0))
            localization[str(t)]+=sum(int(bool(len(row)) and max(row)>=t) for row in ious)
        hits,_=match(r['truth'],pred)
        for i,(a,b,c,d) in enumerate(r['truth']):
            if choice['mode'].startswith('tiles'):
                gain=min(1.,1920/r['width'])
            else:
                gain=min(1280/r['width'],960/r['height'])*choice['size']/1280
            side=min(c-a,d-b)*gain
            key='<8' if side<8 else '8-16' if side<16 else '16-32' if side<32 else '>=32'
            size_bins[key]['targets']+=1
            size_bins[key]['hits']+=i in hits
    for i in (0,8,18,28,38):
        r=records[i]
        item=sources[r['id']]
        image=cv2.imread(str(reviewed/item['image']))
        a,b,c,d=r['truth'][0]
        margin=max(c-a,d-b)*1.5
        left=max(0,int(a-margin));top=max(0,int(b-margin))
        right=min(image.shape[1],int(c+margin));bottom=min(image.shape[0],int(d+margin))
        for x1,y1,x2,y2 in r['truth']:cv2.rectangle(image,(round(x1),round(y1)),(round(x2),round(y2)),(0,255,0),3)
        for x1,y1,x2,y2,score in r['predictions']:
            if score>=choice['threshold']:cv2.rectangle(image,(round(x1),round(y1)),(round(x2),round(y2)),(0,0,255),3)
        name=f'field_failure_{i}.jpg'
        assert cv2.imwrite(str(WORK/name),image[top:bottom,left:right])
        examples.append(f'<figure><figcaption>{html.escape(item["source_id"])} {item["time_s"]:.2f}s · 绿框为人工框，红框为预测，局部放大供检查</figcaption><img width="700" src="{name}"></figure>')
    (WORK/'field_size_and_localization.json').write_text(json.dumps(dict(actual_input_short_side=size_bins,box_hits_by_iou=localization,
          note='Loose IoU is localization diagnosis only. Primary acceptance retains IoU>=0.5. Tiles use the best complete tile scale when target is contained.'),indent=2))
    compare=[]
    for group in ('independent_outdoor','field'):
        for label,key in [('源权重640固定0.25','source_fixed640'),('改进权重640固定0.25','new_fixed640'),('冻结后的改进配置','selected')]:
            m=results[group][key]
            compare.append(f'<tr><td>{group}</td><td>{label}</td><td>{m["precision"]:.1%}</td><td>{m["recall"]:.1%}</td><td>{m["tp"]}/{m["targets"]}</td><td>{m["fp"]}</td></tr>')
    rows=''.join(f'<tr><td>{name}</td><td>{m["precision"]:.1%}</td><td>{m["recall"]:.1%}</td><td>{"通过" if m["passed"] else "未通过"}</td></tr>' for name,m in acceptance['stages'].items())
    command='cd '+str(ROOT)+'\nbash scripts/run_env.sh -m scripts.field_p2_prepare\nbash scripts/run_env.sh -m scripts.field_p2_train\nbash scripts/run_env.sh -m scripts.field_p2_evaluate\nbash scripts/run_env.sh -m scripts.field_p2_export\nbash scripts/run_env.sh -m scripts.field_p2_video\n.venv/bin/python -m scripts.field_p2_report\n'
    (WORK/'commands.txt').write_text('# 以下为本轮实际执行的阶段命令。\n'+command+'\n# 完整重训前设置一个全新目录，然后依次运行上述命令。\n# export UDTA_FIELD_P2_WORK=/media/stafff/data2/UDTA_training/field_p2_reproduce\n# 评估复用完整JSONL，失败的.partial会自动重做。\n')
    document=f'''<!doctype html><meta charset="utf-8"><title>P2实飞检测改进验收</title><style>body{{font:17px sans-serif;max-width:1100px;margin:40px auto;line-height:1.6}}table{{border-collapse:collapse}}td,th{{border:1px solid #aaa;padding:8px}}img{{max-width:100%}}pre{{white-space:pre-wrap}}</style>
    <h1>P2实飞检测改进验收</h1><p>目标为精确率和召回率均达到90%。本轮离线验收结果为{'通过' if acceptance['overall_pass'] else '未通过'}。</p>
    <table><tr><th>集合</th><th>精确率</th><th>召回率</th><th>90/90</th></tr>{rows}</table>
    <p>基座采用已训练的YOLO26s无人机权重，沿用其P3–P5路径，添加并行P2浅层分支。{audit['transferred_tensor_elements']/audit['model_tensor_elements']:.1%}的张量元素完成迁移。采用标准Ultralytics算子，可导出ONNX。P2高分辨率特征参考SPAE等小目标检测思路，本轮实现保留现有YOLO26结构。未取得作者SPAE权重。</p>
    <p>训练集5501图，原像素640/1280裁剪加原片上下文及经来源框排除的背景。验证集1082图。按原视频分组，实飞和FRED没有进入训练。原片、旧权重保留。数据裁剪和新增P2在本轮联合改变，其单独收益仍需消融验证。公开来源中包含宣传文字及界面，已有隔离规则继承，剩余源级偏差待复核。</p>
    <p>最终配置为{html.escape(choice['mode'])}、网络输入{choice['size']}、置信度{choice['threshold']}，仅使用内部验证选定。尺寸基准沿用fixed640用于跨配置比较，实际现场网络输入尺寸桶保存在field_size_and_localization.json。</p>
    <table><tr><th>集合</th><th>配置</th><th>精确率</th><th>召回率</th><th>命中/真值</th><th>未匹配预测</th></tr>{''.join(compare)}</table>
    <p>独立室外1008帧、7段共84秒，采用作者RGB框。暗处和遮挡真值存在局限。实飞39张已复核有目标、0张已确认负样本、1张待确认排除。整架次已多次查看，当前用于现场回归。未匹配预测包括定位不足和背景错误。当前稀疏标签无法验收持续误报、首次发现延迟及原目标身份。</p>
    <p>桌面RTX4060 FP32，现场选定配置处理耗时中位数{results['field']['desktop_median_ms']:.1f}毫秒、P95 {results['field']['desktop_p95_ms']:.1f}毫秒。排除解码、传输、跟踪与飞控。妙算3端速度和连续端到端延迟仍待实测。较大输入或切片模式需要板端取图和吞吐核对。跟飞控制尚未验收。</p>
    <p>本轮生成PT、ONNX、数据清单、冻结配置、全部预测和两段完整视频12Hz回放。replay目录保存源时间戳，export/verification.json保存常规部署prepare/decode与PyTorch一致性检查。</p>
    <p><a href="https://docs.ultralytics.com/models/yolo26/">YOLO26官方模型</a> · <a href="https://www.mdpi.com/1424-8220/26/11/3424">SPAE作者论文</a> · <a href="https://huggingface.co/illimax/yolo26s-drone/tree/f5309759bd1248b5889013aa0509390ecf17a8db">基座权重与许可</a></p>
    <p>基座模型AGPL-3.0，训练来源各自保留条款。发布者提示DUT/Det-Fly商业使用条款待核实。全部权重来源及哈希写入audit.json，第三方预训练来源的完整网页复用审计尚未完成。</p>
    <pre>{html.escape(command)}</pre>{''.join(examples)}'''
    (WORK/'report.html').write_text(document)
    print(json.dumps(acceptance,ensure_ascii=False))

if __name__=='__main__':main()
