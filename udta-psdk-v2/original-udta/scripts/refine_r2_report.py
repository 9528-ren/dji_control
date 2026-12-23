"""Generate the second-round training and human-reviewed field evidence report."""
from pathlib import Path
import json,html,hashlib,datetime
from scripts.refine_r2_prepare import WORK,SOURCE
from scripts.public_joint_eval import Totals


def main():
    w=WORK;load=lambda p:json.loads((w/p).read_text());selection=load('selection.json');field=load('field_evaluation/summary.json');fresh=load('new_holdout_results.json')
    review=Path('/media/stafff/data2/UDTA_field/20261208_1034/blind_review40');qc=json.loads((review/'annotations/independent_qc.json').read_text())
    val={name:load('validation/'+name+'/summary.json') for name in ('deployment_init','round1_legacy',selection['chosen']['name'])}
    crop=load('field_evaluation/crop_diagnostic.json');scene=load('prepared/fred_scene_tags.json');outdoor={}
    for name in fresh:
        totals={s:Totals() for s in ('merged_crop','final')};bundle=w/'replay'/name
        config='baseline_640' if name=='deployment' else 'trained_640'
        for r in map(json.loads,(bundle/'evaluation'/('test_'+config)/'frames.jsonl').read_text().splitlines()):
            if r['sequence']=='187':continue
            for stage,t in totals.items():t.add(r['truth'],r['stages'][stage]['boxes'],640,r['content_box'])
        outdoor[name]={s:t.result() for s,t in totals.items()}
    frames=[json.loads(s) for s in (w/'field_evaluation/round2_frames.jsonl').read_text().splitlines()]
    priorities=[]
    for r in frames:
        m=r['stages']['merged_crop'];score=(len(r['truth'])-len(m['hits']))*3+m['fp']
        if score:priorities.append(dict(source=r['source'],time_s=r['time_s'],id=r['id'],missed=len(r['truth'])-len(m['hits']),unmatched_boxes=m['fp'],priority_score=score))
    chosen=[]
    for r in sorted(priorities,key=lambda r:-r['priority_score']):
        if all(r['source']!=a['source'] or abs(r['time_s']-a['time_s'])>=5 for a in chosen):chosen.append(r)
        if len(chosen)==6:break
    (w/'next_review_priorities.json').write_text(json.dumps(dict(existing_field_diagnostic_times=chosen,
        new_training_priority='Collect a separate flight/session with target against building/tree/dirt backgrounds, including hovering; manually label 30–50 representative frames. Do not mix current two field clips into this round training.',
        new_negative_priority='Record confirmed no-UAV building rooflines, facade windows, hydrants and road fixtures, each30–60s. Current39 reviewed frames all contain a drone, so negative-frame false alarm rate is not measurable.',
        field_split='Current two clips stay one held-out group; collect independent source groups for training and later flight acceptance'),indent=2))
    payload=dict(training=load('training_complete.json'),selection=selection,split=load('prepared/split_audit.json'),validation=val,
        new_fred=fresh,new_fred_outdoor=outdoor,field=field,crop_diagnostic=crop,human_quality=qc,
        decision='Do not deploy as an improvement: field recall increases but unmatched boxes also increase; new FRED degrades vs round1. No demonstrated simultaneous precision/recall improvement.',
        reviewed_field_policy='39 positive frames accepted; frame2 uncertain explicitly excluded. Entire flight remains held out. No negative frames, no temporal truth.',
        physical_actions='No board changes, no flight/gimbal/control actions in this round')
    (w/'results.json').write_text(json.dumps(payload,indent=2))
    pct=lambda x:'—' if x is None else f'{x*100:.1f}%'
    esc=lambda x:html.escape(str(x))
    def table(headers,rows):return '<table><tr>'+''.join('<th>'+esc(h)+'</th>' for h in headers)+'</tr>'+''.join('<tr>'+''.join('<td>'+esc(x)+'</td>' for x in row)+'</tr>' for row in rows)+'</table>'
    page=['<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>UDTA 第二轮训练与现场复核</title><style>body{font:16px/1.7 system-ui,sans-serif;max-width:1250px;margin:36px auto;padding:0 24px;background:#f6f8fb;color:#193149}table{width:100%;border-collapse:collapse;background:white;margin:16px 0}th,td{padding:10px;border:1px solid #cbd8e7;text-align:left}th{background:#e7eef7}img{max-width:100%}pre{white-space:pre-wrap;background:#132c44;color:white;padding:20px;overflow-wrap:anywhere}.note{background:#fff0ca;padding:18px;border-left:5px solid #cf9000}code{overflow-wrap:anywhere}</style>',
        '<h1>第二轮训练与实飞人工复核</h1><p>2026-12-08 · YOLO26n-P2 · 固定640输入 / 置信度0.25 / 匹配IoU0.5</p>',
        '<p class="note">本轮不建议替换机载模型。现场39帧检出从第一轮1/39提高到7/39，但未匹配框由5增至23；新的FRED保留子集也未超过第一轮。不能宣称已经同时提高识别准确度、降低误检率。</p>',
        '<h2>人工复核质检</h2><p>39张已复核有目标、1张待确认。第2张：短片1.94秒、第58帧，用户明确要求暂时排除。原图哈希、3840×2160尺寸、图像标签对应及框越界检查通过；已逐框放大抽查，无整体坐标偏移。少量框包含背景边距，保留人工结果；没有用模型输出改真值。39张均为正样本、一个架次，不能估算纯背景误报率或跟踪丢失时长。</p>',
        '<p>标注路径：<code>'+esc(review/'annotations/reviews.json')+'</code>；最新导出位于同目录下 exports/field_test_20261208_120306。</p>',
        '<details><summary>查看39张原图叠框抽查</summary><img src="field_review_zoom.jpg"></details>',
        '<h2>训练与划分</h2><p>9,001个训练样本，1,082张内部验证帧。从原部署可训练权重重新训练，防止上一轮已经训练过的新增小目标验证序列泄漏。训练到13轮提前停止，耗时约20.5分钟；内部选定 best.pt。原始权重和第一轮权重均保留。</p>',
        '<p>新增1,244个来源标注排除区域的背景负样本、1,017个小目标拼接增强。发现未标注停放无人机后，整组隔离；含测试团队、宣传图表等来源的负样本保守排除。派生样本与原视频属于同一分组，不能跨训练和验证。新增验证中有74个短边&lt;8像素目标、136个8–16像素目标。真实实飞帧未进入训练或选型。</p>',
        '<h2>同一旧内部验证集：空间检测对照</h2>',table(['方案','检出/目标','精确率','召回率','未匹配框'],[
            [name,f"{s['metrics']['legacy']['merged']['tp']}/{s['metrics']['legacy']['merged']['targets']}",pct(s['metrics']['legacy']['merged']['precision']),pct(s['metrics']['legacy']['merged']['recall']),s['metrics']['legacy']['merged']['fp']]
            for name,s in val.items()]),
        '<p>新增极小目标组第二轮召回156/223，精确率74.3%；原部署权重175/223、67.3%。第二轮的极小目标召回仍有回退。第一轮见过这些新增序列，不能作公平对照。内部阈值校准没有找到同时达到90%精确率和召回保留条件的阈值，故保持0.25。</p>',
        '<h2>新的FRED保留子集</h2><p>序列12、34、80、114、129、154、187、223；每段固定中间12秒，按12Hz评分，总1152帧、1116框次。名单在本轮模型预测前固定。与上一轮是同一FRED集合的不同序列，不能当成完全新的采集域。187为室内压力片段，另列户外结果。未用此子集调权重或阈值。</p>']
    def compare(results,stages):
        return table(['方案','阶段','检出/目标','精确率','召回率','未匹配框'],[[name,stage,f"{s['stages'][stage]['tp']}/{s['stages'][stage]['targets']}",pct(s['stages'][stage]['precision']),pct(s['stages'][stage]['recall']),s['stages'][stage]['fp']] for name,s in results.items() for stage in stages])
    page += [compare(fresh,('merged_crop','final')),
        '<p>连续回放保留原时序/运动门控和原person.onnx辅助模型；这仍是未锁定候选获取，不是LETrack身份跟踪或飞控。门控后框减少不能单独证明误检被正确解决。运行硬件RTX4060/i7-14700F，辅助模型使用CPU；非妙算3性能。</p>',
        '<h3>排除室内187的户外子集</h3>',table(['方案','阶段','检出/目标','精确率','召回率','未匹配框'],[
            [name,stage,f"{m['tp']}/{m['targets']}",pct(m['precision']),pct(m['recall']),m['fp']] for name,stages in outdoor.items() for stage,m in stages.items()]),
        '<h2>39张已复核实飞画面</h2>',table(['方案','阶段','检出/目标','精确率','召回率','未匹配框'],[
            [name,stage,f"{m['tp']}/{m['targets']}",pct(m['precision']),pct(m['recall']),m['fp']] for name,s in field['results'].items() for stage,m in s['metrics'].items()]),
        '<p>上述为稀疏画面空间检测；未运行运动筛选或LETrack，中心裁剪按相同采样帧序列执行。未匹配框可能包括真机框位置/大小不合IoU标准，不能全部称为背景误报。此批没有已确认的全帧负样本，不能证明房屋/消防栓误报率降低。</p>',
        '<h3>原图人工指定局部裁剪：仅查原因</h3>',table(['方案','裁剪诊断检出/目标','召回率'],[[name,f"{m['tp']}/{m['targets']}",pct(m['recall'])] for name,m in crop['results'].items()]),
        '<p>人工框定位1280×960裁剪后送640网络，目标相对整帧放大约3倍。此方式使用真值位置，不是自动分块搜索，不能当作实飞检测成绩，也未用于重选模型。详细目标原像素、网络像素及候选见 field_evaluation/crop_diagnostic.json。</p>',
        '<h2>下一批最值得补什么</h2>',table(['现有片段','时间戳','漏检','未匹配框'],[[r['source'],f"{r['time_s']:.2f}s",r['missed'],r['unmatched_boxes']] for r in chosen]),
        '<p>这些时间点用于查错，仍属于当前独立测试架次。下一轮训练优先补另一架次的真机贴近建筑/树线/土地产生的外观变化，以及明确无人机不在画面的屋顶、窗户、消防栓、路灯等连续负样本。不要把同一段相邻帧分到训练和测试。若后续决定用本架次训练，必须明确撤销其测试身份，并另留全新架次验收。</p>',
        '<h2>交付与复现</h2><ul><li>冻结候选：<code>'+esc(w/'selected/best.pt')+'</code></li><li>离线ONNX：<code>'+esc(w/'replay/round2_fixed/export/uav_public_joint.onnx')+'</code></li><li>数据集：<code>'+esc(w/'dataset/data.yaml')+'</code></li><li>逐帧来源、派生父图与分组：<code>'+esc(w/'prepared/trainval_manifest.jsonl')+'</code></li></ul>',
        '<pre>'+esc((w/'commands.txt').read_text())+'</pre><p>未修改机载源码、模型、参数，未触发起飞、跟飞或云台动作。本轮结果是离线证据，不能据此批准实飞跟飞。</p></html>']
    (w/'report.html').write_text(''.join(page))
    target=w/'field_review_zoom.jpg'
    if not target.exists():target.symlink_to(review/'annotations/reviewed_zoom.jpg')
    print('R2_REPORT_COMPLETE',w/'report.html')


if __name__=='__main__':main()
