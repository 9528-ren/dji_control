"""Assemble offline experiment evidence and a local, self-contained HTML report."""
import argparse,csv,hashlib,html,json
from pathlib import Path
from collections import defaultdict
from scripts.public_joint_eval import Totals


def main(work):
    environment=work/'environment.json'
    if environment.exists():
        env=json.loads(environment.read_text())
        env['source_hashes']={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in Path('scripts').glob('public_*.py')}
        environment.write_text(json.dumps(env,indent=2))
    load=lambda name:json.loads((work/name).read_text())
    freeze=load('freeze.json');quality=load('prepared/quality_audit.json')
    results={p.parent.name:json.loads(p.read_text()) for p in sorted((work/'evaluation').glob('*/summary.json')) if 'smoke' not in p.parent.name}
    datasets=[dict(name='MAV-VID',official='https://github.com/alejodosr/adaptive-inattention',
                   download='https://huggingface.co/datasets/guaguarobotics/mav-vid',license='CC BY 4.0',
                   view='空对空、地面监控和手持混合；完整1920×1080帧，YOLO无人机框',
                   background='城市建筑、电力设施、树林、海岸、天空；有近大目标及远小目标',
                   video='按原始视频编号保留帧；本包缺少可靠原始FPS，稀疏样本不作时序评分',use='联合训练；独立视频组作内部正样本验证'),
              dict(name='Halmstad Drone Detection Dataset (RGB)',official='https://github.com/DroneDetectionThesis/Drone-detection-dataset',
                   download='https://github.com/DroneDetectionThesis/Drone-detection-dataset/tree/master/Data/Video_V',license='CC0 1.0',
                   view='主要是地面相机仰拍，不等同于机载空对空；MAT框只取Drone列',
                   background='机场、树线、天空；鸟、飞机、直升机作为无人机负样本',
                   video='原始MP4连续片段，保留FPS与原始帧号',use='联合训练；相似拍摄背景保守整组，独立飞机片段作内部负样本验证'),
              dict(name='FRED — Florence RGB-Event Drone Dataset (RGB)',official='https://github.com/miccunifi/FRED',
                   download='https://huggingface.co/datasets/GabrieleMagrini/FRED',license='Apache 2.0',
                   view='固定RGB/event相机观察无人机，主要地面视角；完整RGB画面及coordinates_rgb.txt',
                   background='建筑、树木、夜间城市，另有室内压力样本；多型号与低对比度',
                   video='连续RGB帧；作者索引约定30Hz，本轮回放12Hz',use='独立验证；预先固定8个官方test序列的中间12秒，共约96秒，非全量FRED成绩')]
    rows=[]
    for key,s in results.items():
        for stage in ('raw_full','merged_crop','after_temporal','final'):
            m=s['stages'][stage]
            rows.append(dict(experiment=key,stage=stage,frames=m['frames'],targets=m['targets'],tp=m['tp'],fp=m['fp'],
                             precision=m['precision'],recall=m['recall'],negative_frames=m['negative_frames'],negative_fp_frames=m['negative_frames_with_fp'],
                             median_ms=s['timing']['median_ms'],p95_ms=s['timing']['p95_ms'],fps=s['timing']['serial_processing_fps']))
    with (work/'comparison.csv').open('w') as f:
        writer=csv.DictWriter(f,fieldnames=rows[0].keys());writer.writeheader();writer.writerows(rows)
    scene_tags=load('prepared/fred_scene_tags.json')['sequences'];scenes={}
    for config in ('baseline_640',freeze['config']):
        data=results['test_'+config];acc=defaultdict(lambda:dict(targets=0,hits=0,fp=0,frames=0))
        for seq,m in data['sequences'].items():
            group=acc[scene_tags[seq]]
            for k in ('targets','hits','fp','frames'):group[k]+=m[k]
        scenes[config]=dict(acc)
    gate_audit={};outdoor={}
    for config in ('baseline_640',freeze['config']):
        counts=defaultdict(int)
        outdoor_stages={name:Totals() for name in ('raw_full','merged_crop','after_temporal','final')}
        for frame in map(json.loads,(work/'evaluation'/('test_'+config)/'frames.jsonl').read_text().splitlines()):
            stages={k:set(v['hits']) for k,v in frame['stages'].items()}
            counts['gt']+=len(frame['truth'])
            counts['no_qualifying_merged_candidate']+=len(frame['truth'])-len(stages['merged_crop'])
            counts['recovered_by_crop']+=len(stages['merged_crop']-stages['raw_full'])
            counts['lost_at_temporal_gate']+=len(stages['merged_crop']-stages['after_temporal'])
            counts['lost_at_motion_gate']+=len(stages['after_temporal']-stages['final'])
            if frame['sequence']!='195':
                for name,totals in outdoor_stages.items():
                    totals.add(frame['truth'],frame['stages'][name]['boxes'],results['test_'+config]['input_size'],frame['content_box'])
        gate_audit[config]=dict(counts)
        outdoor[config]={name:t.result() for name,t in outdoor_stages.items()}
    limitations=[
        '板端今天未直连复核；基线来自2026-12-07已核对哈希的部署快照。未修改或部署任何设备代码、参数、权重。',
        '缺少板端原始person.onnx，消防栓等COCO类别冲突抑制在所有对照中同等省略。这里不是完整部署栈复现，不能证明消防栓问题已解决。',
        '主评估在RTX4060 8GB / i7-14700F上以FP32 PyTorch一对一头回放。真实部署ONNX与可训练权重的50幅内部画面已核对；不是机载性能测试。',
        '内部验证只有36个640输入短边8–16像素的目标，短边<8像素为0；超小目标选型证据不足。没有把已用于训练的Halmstad无人机片段当成验证。',
        '图像空间对照不运行时序门控；ROI每四张采样图执行一次只比较空间策略。稀疏MAV帧没有真实FPS，不用于首次发现延迟或连续丢失时长。',
        '连续回放评估的是未锁定时的检测/候选获取，LETrack锁定跟踪、目标身份保持、飞机或云台控制均未实测。',
        'FRED为固定8段的独立子集，约96秒，包含1段室内压力样本，非全量基准。原标注的夜间/遮挡目标及个别紧框存在RGB可辨认性不确定性，未依据预测改动真值。',
        '未匹配框事件按框间IoU≥0.3、间隔≤1秒归并，仅为离线诊断；其中可能含真机框定位不准，不等于已确认的背景误报警。短样本按小时折算不等于长期误报率。',
        '作者来源、像素哈希、感知候选及有限中心裁剪检查已做；无法据此完全排除未公开的源视频复用或任意裁剪。Halmstad作者还提到少量网络视频。',
        '尚无今天的新实飞原片。此前本机室内录像被用户排除，未纳入这轮训练或现场验收；现场检测与跟踪表现仍待独立复核。']
    report=dict(datasets=datasets,freeze=freeze,quality=quality,results=results,scene_results=scenes,gate_audit=gate_audit,outdoor_only=outdoor,
                training=load('training_complete.json'),limitations=limitations,
                field_status='Waiting for clean wide-angle field recordings; no new field detection/tracking results',
                flight_status='Offline evidence only; no autonomous following acceptance or device actions')
    (work/'results.json').write_text(json.dumps(report,indent=2))
    esc=lambda x:html.escape(str(x))
    def table(headers,items):
        return '<table><thead><tr>'+''.join('<th>'+esc(x)+'</th>' for x in headers)+'</tr></thead><tbody>'+''.join('<tr>'+''.join('<td>'+str(x)+'</td>' for x in row)+'</tr>' for row in items)+'</tbody></table>'
    pct=lambda x:'—' if x is None else f'{100*x:.1f}%'
    page=['<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>无人机小目标联合训练与独立验证 · 2026-12-08</title>',
          '<style>body{font:16px/1.65 system-ui,sans-serif;max-width:1250px;margin:36px auto;padding:0 24px;color:#15283d;background:#f7f9fc}h1,h2{line-height:1.3}table{border-collapse:collapse;width:100%;margin:16px 0;background:white}td,th{padding:10px;border:1px solid #d6deea;text-align:left;vertical-align:top}th{background:#e9eff7}pre{background:#14263d;color:#eef4ff;padding:18px;white-space:pre-wrap;overflow-wrap:anywhere}img{max-width:100%;height:auto}li{margin:8px 0}.note{padding:16px;background:#fff3d5;border-left:5px solid #db9a00}code{overflow-wrap:anywhere}</style>',
          '<h1>无人机小目标联合训练与独立验证</h1><p>2026-12-08 · DJI Matrice 4E / 妙算3 / YOLO26n-P2 · 离线实验</p>',
          '<p class="note">本轮结果不足以支持进入实机跟飞：独立FRED筛选前只检出48/1086框次，原时序/运动门控后仅剩1/1086。内部改善未充分泛化；完整机载基线和现场跟踪仍未验收。板端辅助模型缺失，详见限制。</p><h2>数据选型</h2>',
          table(['真实名称 / 官方入口','许可','视角与框标注','背景与连续性','用途'],[
              [f'<a href="{d["official"]}">{esc(d["name"])}</a><br><a href="{d["download"]}">官方数据入口</a>',d['license'],d['view'],d['background']+'<br>'+d['video'],d['use']] for d in datasets]),
          '<h2>数据划分与质检</h2>',table(['来源','分组','图像','无人机框（去重）','标注负样本','原始序列','拍摄组'],[
              [r['source'],r['split'],r['images'],r['unique_boxes'],r['negative_images'],r['sequences'],r['groups']] for r in quality['stats']]),
          '<p>相似背景捕获组在训练前合并。首轮错误划分与初步权重保留在 discarded_initial_split，未用于本报告。8张图的重复框由训练器及评估器同等去重；一段飞机负样本因标注帧数异常隔离。</p>',
          '<p>完整清单：<a href="prepared/sequence_splits.csv">序列划分</a> · <a href="prepared/trainval_manifest.jsonl">逐帧来源与标签</a> · <a href="prepared/test_manifest.jsonl">独立验证清单</a> · <a href="prepared/quality_audit.json">查重审计</a></p>',
          '<details><summary>原始标注抽查</summary><img src="prepared/trainval_annotation_samples.jpg"><img src="prepared/fred_annotation_samples.jpg"><img src="prepared/fred_label_zoom_audit.jpg"></details>',
          '<h2>固定口径与冻结方案</h2><p>置信度0.25，匹配IoU0.5；基线640输入、整帧+交替中心裁剪。960仅改输入尺寸；tiled仅改现有ROI位置/顺序，保持部署时序门控和运动筛选。阈值未在FRED上调整。冻结选择：<b>'+esc(freeze['config'])+'</b>。</p>',
          '<p>'+esc(freeze['criterion'])+'</p><h2>内部验证对照</h2>']
    def comparison(keys,stage):
        items=[]
        for key in keys:
            s=results[key];m=s['stages'][stage]
            items.append([key,m['frames'],f"{m['tp']}/{m['targets']}",pct(m['precision']),pct(m['recall']),m['fp'],
                          f"{s['timing']['median_ms']:.1f} / {s['timing']['p95_ms']:.1f}",f"{s['timing']['serial_processing_fps']:.1f}"])
        return table(['方案','帧数','检出/目标','精确率','召回率','未匹配框','延迟中位/P95 ms','串行FPS'],items)
    page += [comparison(['images_'+c for c in ('baseline_640','trained_640','trained_960','trained_tiled_640')],'merged_crop'),
             '<p>以上是检测/空间策略，不是稀疏帧上的跟踪成绩。纯权重收益请查看 comparison.csv 中 raw_full 同640输入行。计时排除文件解码、相机网络排队和显示；不代表妙算3速度。</p>',
             '<h2>冻结后独立验证：FRED</h2><h3>整帧/裁剪合并候选，筛选前</h3>',
             comparison(['test_baseline_640','test_'+freeze['config']],'merged_crop'),
             '<h3>经过原部署时序与运动门控后</h3>',comparison(['test_baseline_640','test_'+freeze['config']],'final'),
             '<h3>排除预测前已识别的室内压力序列195：7段户外子集</h3>',
             table(['方案','阶段','户外帧数','检出/目标','精确率','召回率','未匹配框'],[
                 [c,stage,outdoor[c][stage]['frames'],f"{outdoor[c][stage]['tp']}/{outdoor[c][stage]['targets']}",pct(outdoor[c][stage]['precision']),pct(outdoor[c][stage]['recall']),outdoor[c][stage]['fp']]
                 for c in ('baseline_640',freeze['config']) for stage in ('merged_crop','final')]),
             '<h3>按640输入短边固定分组，比较同一批目标</h3>']
    for stage in ('merged_crop','final'):
        items=[]
        for label in ('<8','<16','<32','<64','>=64'):
            values=[]
            for c in ('baseline_640',freeze['config']):
                m=results['test_'+c]['stages'][stage]['fixed_640_min_side_bins'].get(label)
                values.append('0样本' if m is None else f"{m['hits']}/{m['targets']}（{pct(m['recall'])}），输入宽高中位 {m['actual_input_width_median']:.1f}×{m['actual_input_height_median']:.1f}px")
            items.append([stage,label,*values])
        page.append(table(['阶段','短边上限组','基线','冻结方案'],items))
    page.append('<p>“&lt;16”表示8–16像素，“&lt;32”表示16–32像素，依此类推；分组是互斥区间。实际输入宽×高二维分组及ROI放大后的像素数见各 summary.json 与 frames.jsonl。</p>')
    page.append('<h3>各场景与检测断续</h3>')
    page.append(table(['方案','真值框次','无合格合并候选','裁剪找回','时序筛选丢弃','运动筛选丢弃'],[
        [c,*[gate_audit[c].get(k,0) for k in ('gt','no_qualifying_merged_candidate','recovered_by_crop','lost_at_temporal_gate','lost_at_motion_gate')]] for c in ('baseline_640',freeze['config'])]))
    page.append(table(['方案','边缘检出/目标（筛选前）','边缘召回','未匹配框事件/录像时长','每小时折算（仅诊断）'],[
        [c,f"{results['test_'+c]['stages']['merged_crop']['edge']['hits']}/{results['test_'+c]['stages']['merged_crop']['edge']['targets']}",
         pct(results['test_'+c]['stages']['merged_crop']['edge']['recall']),
         f"{results['test_'+c]['false_positive_events']} / {results['test_'+c]['duration_s']:.2f}s",f"{results['test_'+c]['false_positive_events_per_hour']:.1f}"] for c in ('baseline_640',freeze['config'])]))
    seqrows=[]
    for c in ('baseline_640',freeze['config']):
        s=results['test_'+c]
        for seq,q in s['sequences'].items():
            seqrows.append([c,seq,scene_tags[seq],f"{q['hits']}/{q['targets']}",q['fp'],
                            '未检出' if q['first_discovery_delay_s'] is None else f"{q['first_discovery_delay_s']:.2f}s",f"{q['max_miss_s']:.2f}s"])
    page += [table(['方案','序列','人工场景标签','筛选后检出/目标','未匹配框','片段首次检出延迟','目标可见时最长未检出'],seqrows),
             '<p>此处是检测候选的断续，不是LETrack丢失或身份切换指标。多目标片段以任一真目标命中计首次发现。悬停不能只由图像位移推断，物理悬停表现需现场原片与飞行记录确认。</p>',
             '<h2>证据路径与命令</h2><ul>'+''.join(f'<li><code>{esc(x)}</code></li>' for x in [str(work/'dataset/data.yaml'),str(work/'runs/joint_yolo26n_p2/weights/best.pt'),str(work/'baseline/snapshot.json'),str(work/'freeze.json'),str(work/'comparison.csv'),str(work/'results.json')])+'</ul>',
             '<pre>'+esc((work/'commands.txt').read_text())+'</pre>',
             '<h2>限制与后续验收</h2><ol>'+''.join('<li>'+esc(x)+'</li>' for x in limitations)+'</ol>',
             '<p>补齐person.onnx后，先复现完整辅助抑制；收到实飞原片后先独立标注真机可见时段，再用冻结权重回放，统计首次发现、最长连续丢失、身份切换、消防栓误报事件与持续时间。只有在地面和受控现场证据满足要求后，再单独评审是否进入后续实机跟飞。</p>',
             '<h2>可转发采集要求</h2><pre>'+esc((work/'field_collection_requirements.txt').read_text())+'</pre></html>']
    cases=work/'review_cases/cases.json'
    if cases.exists():
        gallery='<h2>代表样例（绿框真值，红框预测）</h2>'
        for case in json.loads(cases.read_text()):
            gallery+='<p>'+esc(case['kind']+' · '+case['id'])+'</p><img src="review_cases/'+esc(Path(case['file']).name)+'">'
        page.insert(-1,gallery)
    (work/'report.html').write_text(''.join(page))
    print('REPORT_COMPLETE',work/'report.html')


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--work',type=Path,default=Path('/media/stafff/data2/UDTA_training/public_joint_20261208'))
    main(p.parse_args().work)
