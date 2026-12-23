"""Create a reviewable report from completed detector comparisons."""
import html
import json
from scripts.compare_small_eval import WORK, DATA


def main():
    import matplotlib
    matplotlib.use('Agg')
    import matplotlib.pyplot as plt
    frozen=json.loads((WORK/'frozen_selection.json').read_text())
    deployment_reference=json.loads((DATA/'field_evaluation/summary.json').read_text())['results']['deployment']
    public=[]; field=[]; independent=[]; benchmarks=[]
    for choice in frozen['choices']:
        name=choice['name']
        for mode in ('full640','full960','tiles640','tiles640_border'):
            public.append(json.loads((WORK/'evaluation'/name/mode/'summary.json').read_text()))
        field.append(json.loads((WORK/'field'/name/'summary.json').read_text()))
        independent.append(json.loads((WORK/'independent'/name/'summary.json').read_text()))
        benchmarks.append(json.loads((WORK/'benchmark'/(name+'.json')).read_text()))
    (WORK/'results.json').write_text(json.dumps(dict(public=public,field=field,frozen=frozen,
        independent=independent,benchmarks=benchmarks,deployment_reference=deployment_reference),indent=2))
    combined=json.loads((WORK/'results.json').read_text())
    for key,filename in [('acquisition_filters','acquisition_filters/summary.json'),('localization','localization_diagnostic.json'),('precision_reference','strict_selection.json')]:
        if (WORK/filename).exists():
            combined[key]=json.loads((WORK/filename).read_text())
    (WORK/'results.json').write_text(json.dumps(combined,indent=2))
    fig,axes=plt.subplots(1,2,figsize=(11,4),layout='constrained')
    for name in ('yolo26p2','yolo11s','rtmdet_s'):
        rows=[r for r in public if r['name']==name]
        axes[0].plot([r['mode'] for r in rows],[100*r['metrics']['small_recall'] for r in rows],marker='o',label=name)
    axes[0].set_ylabel('Recall, fixed full640 short side <16px (%)')
    axes[0].set_ylim(0,105);axes[0].legend();axes[0].grid(alpha=.2)
    axes[1].bar([r['name'] for r in field],[r['frozen_public_choice']['tp'] for r in field])
    axes[1].set_ylim(0,40);axes[1].set_ylabel('Reviewed field hits / 39 positive frames')
    axes[1].grid(axis='y',alpha=.2)
    fig.savefig(WORK/'comparison.png',dpi=160)
    body='''<!doctype html><html lang="zh"><meta charset="utf-8"><title>无人机小目标三模型对照</title>
<style>body{font:16px sans-serif;max-width:1150px;margin:32px auto;line-height:1.7;color:#222}table{border-collapse:collapse;width:100%;margin:18px 0}th,td{border:1px solid #bbb;padding:7px;text-align:left}img{max-width:100%}code{overflow-wrap:anywhere}</style>
<h1>无人机小目标三模型对照</h1>
<p><strong>公开验证的小目标检出已改善，现有实飞片段仍有较多漏检、定位误差和额外预测。当前结果用于筛选离线候选，斜上方及同高度实机跟飞仍需闭环验证。</strong></p>
<p>公开内部验证集用于选择权重、阈值和搜索方式。现有同架次两段实飞原片用于最终现场回放。该架次已在历史实验中多次诊断，现场结果只代表这些素材。</p>
<p>公开训练共9001帧，内部验证1082帧。目标尺度分组统一按1280×960板端画布再缩放到640后的短边计算。自动分块先将宽度限制为1920，再使用640×640、20%重叠的窗口覆盖整个视场。较小原图保留原有尺寸。</p>
<p>YOLO26n-P2复用已完成的R2公开联合训练权重，包含更早的项目预训练经历。YOLO11s、RTMDet-s从各自官方COCO预训练权重微调。三者使用同一份数据划分。YOLO使用默认nbs64梯度累积，RTMDet每批8张更新；数据增强、损失、优化步数与历史初始化存在差异，结果用于选择本项目候选方案。</p>
<h2>公开内部验证</h2><p>每一方案用验证集选择阈值，优先精确率≥80%，再比较小目标F2。这里的精确率不能替代整段无目标视频的每小时误报。</p>
<table><tr><th>模型</th><th>方式</th><th>阈值</th><th>精确率</th><th>总召回</th><th>小于16px命中/总数</th><th>边缘命中/总数</th><th>未匹配预测框</th><th>无目标帧误检/帧数</th></tr>'''
    for row in public:
        m=row['metrics'];bins=m['fixed_full640_size_bins'];count=bins['<8']['targets']+bins['8-16']['targets'];hits=bins['<8']['hits']+bins['8-16']['hits']
        body+=f'<tr><td>{row["name"]}</td><td>{row["mode"]}</td><td>{row["threshold"]}</td><td>{m["precision"]:.1%}</td><td>{m["recall"]:.1%}</td><td>{hits}/{count}</td><td>{m["edge"]["hits"]}/{m["edge"]["targets"]}</td><td>{m["fp"]}</td><td>{m["negative_frames_with_predictions"]}/{m["negative_frames"]}</td></tr>'
    body+='</table><h2>冻结方案的尺寸分组</h2><p>分组按统一640整帧参考尺度。网络宽高取实际执行窗口中能够完整容纳目标的最高尺度，再汇总中位数；分块窗口由整幅画面自动生成，人工框仅参与计分和尺度统计。</p><table><tr><th>模型</th><th>参考短边px</th><th>命中/总数</th><th>召回</th><th>网络宽×高中位数px</th></tr>'
    for choice in frozen['choices']:
        for group,m in choice['metrics']['fixed_full640_size_bins'].items():
            width=m['best_complete_input_width_median'];height=m['best_complete_input_height_median']
            dimensions=f'{width:.1f} × {height:.1f}' if width is not None else '—'
            rate=f'{m["recall"]:.1%}' if m['recall'] is not None else '—'
            body+=f'<tr><td>{choice["name"]}</td><td>{html.escape(group)}</td><td>{m["hits"]}/{m["targets"]}</td><td>{rate}</td><td>{dimensions}</td></tr>'
    body+='</table><h2>人工复核现场帧</h2><p>39帧均为已确认有目标，另1帧待确认排除。稀疏标注能够计算单帧检测，连续跟错、首次发现延迟和最长连续丢失尚缺逐时段真值。未匹配预测包括定位不准的重复框。</p><table><tr><th>模型</th><th>固定640、阈值0.25命中</th><th>冻结方式/阈值</th><th>冻结方案命中</th><th>未匹配预测</th></tr>'
    for row in field:
        m=row['frozen_public_choice'];c=row['choice']
        body+=f'<tr><td>{row["name"]}</td><td>{row["fixed_full640_at025"]["tp"]}/39</td><td>{c["mode"]} / {c["threshold"]}</td><td>{m["tp"]}/39</td><td>{m["fp"]}</td></tr>'
        if 'strict_precision_reference' in row:
            strict=row['strict_precision_reference'];m=strict['metrics'];c=strict['selection']
            body+=f'<tr><td>{row["name"]} 精度参考</td><td>同上</td><td>{c["mode"]} / {c["threshold"]}</td><td>{m["tp"]}/39</td><td>{m["fp"]}</td></tr>'
    baseline=deployment_reference['metrics']['raw_full']
    body+=f'<tr><td>历史部署记录</td><td>{baseline["tp"]}/39</td><td>整帧640 / 0.25</td><td>{baseline["tp"]}/39</td><td>{baseline["fp"]}</td></tr>'
    body+='</table><h2>独立FRED验证</h2><p>下表为7段户外连续片段，合计84秒、1008个12Hz采样帧。另有12秒室内压力片段单独保存，整体8段汇总可在JSON中查阅。使用冻结阈值。作者RGB标注包含暗场和遮挡等不确定情况，缺少标注的帧尚未经过人工负样本确认。</p><table><tr><th>模型</th><th>方式</th><th>户外命中/真值</th><th>精确率</th><th>未匹配预测</th></tr>'
    for row in independent:
        m=row['metrics']['outdoor_frozen_choice'];c=row['choice']
        body+=f'<tr><td>{row["name"]}</td><td>{c["mode"]}</td><td>{m["tp"]}/{m["targets"]}</td><td>{m["precision"]:.1%}</td><td>{m["fp"]}</td></tr>'
        if 'strict_precision_reference' in row:
            strict=row['strict_precision_reference'];m=strict['outdoor'];c=strict['selection']
            body+=f'<tr><td>{row["name"]} 精度参考</td><td>{c["mode"]} / {c["threshold"]}</td><td>{m["tp"]}/{m["targets"]}</td><td>{m["precision"]:.1%}</td><td>{m["fp"]}</td></tr>'
    body+='</table><h2>电脑独占GPU测速</h2><p>RTX4060 8GB、FP32；同50张公开验证原图。计入预处理、检测与分块合并，未计磁盘解码、传输、跟踪和控制。</p><table><tr><th>模型</th><th>方式</th><th>中位延迟ms</th><th>P95延迟ms</th><th>整帧FPS</th></tr>'
    for row in benchmarks:
        for mode,m in row['results'].items():
            body+=f'<tr><td>{row["name"]}</td><td>{mode}</td><td>{m["median_ms"]:.1f}</td><td>{m["p95_ms"]:.1f}</td><td>{m["fps"]:.1f}</td></tr>'
    body+='</table>'
    localization_file=WORK/'localization_diagnostic.json'
    if localization_file.exists():
        localization=json.loads(localization_file.read_text())
        body+='<h2>现场定位误差诊断</h2><p>下表使用预先冻结的精度参考阈值。主评估采用IoU≥0.5；较宽松IoU和中心附近候选用于区分漏候选与定位误差。中心附近定义为预测中心在人工框内、距人工框中心不超过框对角线25%、面积比在0.15～4之间。部分示例中预测框覆盖机体而遗漏旋翼，人工框保持原始复核结果。</p><table><tr><th>模型</th><th>IoU≥0.5</th><th>IoU≥0.3</th><th>中心附近存在候选</th></tr>'
        for name,points in localization['results'].items():
            point=points['precision'];hits=point['hits_at_iou']
            body+=f'<tr><td>{name}</td><td>{hits["0.5"]}/39</td><td>{hits["0.3"]}/39</td><td>{point["near_center_candidate_frames"]}/39</td></tr>'
        body+='</table><p><a href="field_examples.jpg">查看人工框与预测框对照图</a></p>'
    gate_file=WORK/'acquisition_filters/summary.json'
    if gate_file.exists():
        gates=json.loads(gate_file.read_text())
        body+='<h2>部署获取目标流程的筛选影响</h2><p>重用冻结预测、固定COCO辅助模型和板端现有时序与运动筛选，在同7段户外片段回放。该部分衡量选中目标前的获取流程。</p><table><tr><th>模型与阈值</th><th>候选命中/真值</th><th>时序及COCO屏蔽后</th><th>运动筛选后</th><th>最终未匹配框</th></tr>'
        for name,row in gates['results'].items():
            stages=row['outdoor'];a=stages['candidates'];b=stages['after_temporal'];c=stages['after_motion']
            body+=f'<tr><td>{name} / {row["threshold"]}</td><td>{a["tp"]}/{a["targets"]}</td><td>{b["tp"]}</td><td>{c["tp"]}</td><td>{c["fp"]}</td></tr>'
        body+='</table>'
    body+='''<img src="comparison.png"><h2>回放与运行范围</h2><p>continuous_replay目录保存按公开验证成绩选中的方案在两段完整原片上的12Hz检测回放与逐帧预测。绿色框满足精确率参考阈值，橙色框为更低阈值的附加候选。采样频率是离线回放设置，实际端到端速度仍需妙算3测量。部分公开评估期间存在并发训练负载，相关计时不能用于比较独占硬件性能。</p>
<p>P2初次评估时预测入口覆盖了输出头设置，相关诊断已归档到discarded_p2_head_mismatch。当前表格采用显式nms=False的一对一头重算结果，并已与原部署评估入口核对同图坐标和分数。</p>
<p>斜上方和同高度均属于项目目标。现有画面缺少同步相对位置真值，无法从本轮视频确认相对高度或间距。当前角度反馈控制需要另行覆盖同高度目标，检测改进须在之后的控制闭环中验证。</p>
<h2>可复现材料</h2><p>命令见commands.txt，数据和来源沿用small_hardneg_20261208_r2，具体划分哈希见yolo11s_training_parameters.json，RTMDet标签见rtm_train.json与rtm_val.json，选择依据见frozen_selection.json。权重在selected目录。部署基线保留在上一轮baseline目录。</p></html>'''
    (WORK/'report.html').write_text(body)
    print(WORK/'report.html')


if __name__=='__main__':
    main()
