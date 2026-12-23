"""Collect the public-only round, frozen field results and reproduction commands."""
from collections import Counter
import hashlib
import html
import json

from scripts.public_refine_prepare import ROOT,WORK,read_rows
from scripts.public_joint_eval import match


def main():
    frozen=json.loads((WORK/'freeze.json').read_text())
    tests=json.loads((WORK/'public_test_results.json').read_text())['results']
    field=json.loads((WORK/'field_results.json').read_text())['results']['field']
    temporal=json.loads((WORK/'transvis_public_summary.json').read_text())
    temporal_field=json.loads((WORK/'transvis_field_summary.json').read_text())
    audit=json.loads((WORK/'data_audit.json').read_text())
    replay=json.loads((WORK/'replay_summary.json').read_text())
    replay_rows=[]
    for path in sorted((WORK/'replay').glob('*.json')):
        replay_rows.extend(json.loads(path.read_text())['frames'])
    replay_tp=replay_fp=0
    for row in replay_rows:
        if row['truth'] is None:
            continue
        predictions=[p for p in row['predictions'] if p[4]>=.55]
        hits,used=match(row['truth'],predictions)
        replay_tp+=len(hits);replay_fp+=len(predictions)-len(used)
    replay_parity=dict(tp=replay_tp,fp=replay_fp,
        matches_still_evaluation=replay_tp==field['trained_fixed']['tp'] and replay_fp==field['trained_fixed']['fp'])
    processing_fps=1000*len(replay_rows)/sum(r['milliseconds'] for r in replay_rows)
    rows=read_rows(WORK/'manifest.jsonl')
    table=[]
    groups={'nps_test':'NPS 留出序列','fred_outdoor':'FRED 室外留出','field':'实飞已复核帧',
            'FRED':'FRED 室外抽样','NPS-Drones':'NPS 诊断抽样'}
    variants={'prior_fixed':'旧权重，0.55','trained_fixed':'新权重，0.55','selected':'公开集 F2 诊断方案',
              'past_five':'历史五帧','repeated_current':'重复当前帧'}
    for group,values in list(tests.items())+[('field',field)]:
        for name,m in values.items():
            table.append([groups[group],variants[name],f"{m['tp']}/{m['targets']}",m['fp'],f"{m['precision']:.1%}",f"{m['recall']:.1%}"])
    for group,values in temporal['summary'].items():
        for name,m in values.items():
            table.append([groups[group],'TransVisDrone '+variants[name],f"{m['tp']}/{m['targets']}",m['fp'],f"{m['precision']:.1%}",f"{m['recall']:.1%}"])
    for name,m in temporal_field['summary']['User flight'].items():
        table.append(['实飞已复核帧','TransVisDrone '+variants[name],f"{m['tp']}/{m['targets']}",m['fp'],f"{m['precision']:.1%}",f"{m['recall']:.1%}"])
    headers=['素材','方案','命中／真值','未匹配框','精确率','召回率']
    body='<tr>'+''.join(f'<th>{html.escape(v)}</th>' for v in headers)+'</tr>'
    body+=''.join('<tr>'+''.join(f'<td>{html.escape(str(v))}</td>' for v in line)+'</tr>' for line in table)
    selected=frozen['choice']
    weight_names={'prior':'旧权重','best':'公开微调最佳权重','last':'公开微调末轮权重'}
    pipeline_names={'refined':'切片检测加局部框复核','proposal_classified':'切片候选加局部外观判别',
                    'refined_classified':'局部框复核后再判别外观'}
    text=f'''<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>公开数据训练与最终场景验证</title>
<style>body{{font-family:Inter,"Noto Sans CJK SC",sans-serif;max-width:1100px;margin:36px auto;padding:0 24px;line-height:1.7;color:#18232e}}table{{border-collapse:collapse;width:100%;font-size:14px}}td,th{{border:1px solid #ccd3da;padding:7px 10px;text-align:left}}th{{background:#eef2f5}}a{{color:#145f9e}}</style>
<h1>公开数据训练与最终场景验证</h1>
<p>本轮训练 {audit['counts']['train']} 张，内部验证 {audit['counts']['val']} 张。数据来自 MAV-VID、Halmstad RGB 和 NPS-Drones。原始序列分组后抽样、裁剪，像素哈希检查跨集合重复为零。已确认叠框的 MAV-VID 44、45 组被排除。</p>
<p>公开集 F2 诊断候选使用{weight_names[selected['name']]}，采用{pipeline_names[selected['variant']]}，阈值 {selected['threshold']}。公开验证的 90% 精确率和 90% 召回率条件通过情况为 {'通过' if frozen['passes_90_90'] else '未通过'}。未满足条件时保留诊断候选，选择依据为公开来源平均 F2。</p>
<table>{body}</table>
<p>新旧权重对照均使用 640 输入、1920 宽切片源、相同局部复核和 0.55 阈值，只替换检测权重。F2 诊断方案使用公开验证冻结的流程与阈值。匹配要求为 IoU ≥0.5。未匹配框是逐帧统计。</p>
<p>并排视频固定相同的 0.55 阈值，用于查看训练本身的变化。F2 诊断流程的结果另列于表格与逐帧记录。</p>
<p>RTX 4060 连续回放共 {replay['frames']} 帧，新权重固定切片处理速度为 {processing_fps:.2f} 帧／秒，中位耗时 {replay['median_ms']:.1f} ms，P95 为 {replay['p95_ms']:.1f} ms。计时覆盖预处理、推理及后处理，解码、绘制、传输和跟踪另计。回放已标注帧与单帧对照一致情况为 {'一致' if replay_parity['matches_still_evaluation'] else '存在差异，见 completion.json'}。</p>
<p>TransVisDrone 使用作者 NPS 五帧权重，1280 输入、FP16 和 0.55 阈值。历史五帧方案只读取当前及过去四帧，重复帧对照使用五张相同的当前帧。NPS 预训练划分重叠仍需进一步审计，该项作为诊断对照。FRED 多帧结果来自分散抽样。</p>
<p>实飞素材在本轮训练、选权重和阈值选择中全部留出，冻结后统一评估。素材在历史轮次已被检查，结果属于该场景回归证据。实飞只有 39 张已复核正样本，已复核负样本为零。持续误报事件、首次发现延迟和目标身份需要完整时段真值。</p>
<p>本轮公开数据按来源序列隔离。上游检测权重的完整预训练清单尚未全部审计，公开集成绩需结合这一限制解释。</p>
<p>训练来源为 <a href="https://github.com/alejodosr/adaptive-inattention">MAV-VID</a>、<a href="https://github.com/DroneDetectionThesis/Drone-detection-dataset">Halmstad RGB</a> 和 <a href="https://charlesbouman.org/UAV_Dataset/">NPS-Drones</a>。外部公开对照采用 <a href="https://huggingface.co/datasets/GabrieleMagrini/FRED">FRED</a> 的室外序列。</p>
<p>局部外观网络沿用 GLAD 作者的 Net 和预训练权重，以公开训练目标及背景微调。背景依据作者框排除或非无人机类别，抽查不能覆盖全部未知漏标。</p>
<p>宽窄视场核对尚待设备连接。当前 USB 清单为空，现有遥控器代码中长焦走原生预览，检测接入广角。相机标定、镜头切换时延与妙算 3 实测仍待完成。</p>
<p>斜上方与同高度跟飞场景的分项验收仍待完成。现有录像与 39 张标签不能覆盖两类完整闭环。</p>
<p><a href="manifest.jsonl">数据清单</a>　<a href="data_audit.json">划分与质检</a>　<a href="freeze.json">冻结参数</a>　<a href="commands.txt">复现命令</a>　<a href="export/verification.json">导出核对</a></p>
<p><a href="replay/DJI_20261208103428_0006_V.mp4">短片回放</a>　<a href="replay/DJI_20261208103456_0007_V.mp4">长片回放</a></p>
</html>'''
    (WORK/'report.html').write_text(text)
    commands=f'''cd {ROOT}
export UDTA_PUBLIC_REFINE_WORK=/media/stafff/data2/UDTA_training/public_refine_reproduce_20261209
bash scripts/run_env.sh -m scripts.public_refine_prepare
bash scripts/run_env.sh -m scripts.public_refine_train
mkdir -p "$UDTA_PUBLIC_REFINE_WORK/vendor"
cp {WORK}/vendor/transvis_nps.pt "$UDTA_PUBLIC_REFINE_WORK/vendor/transvis_nps.pt"
bash scripts/run_env.sh -m scripts.public_transvis_evaluate --stage public --vendor {WORK}/vendor/TransVisDrone --dependencies {WORK}/vendor/transvis_dependencies
bash scripts/run_env.sh -m scripts.public_local_classifier --vendor {WORK}/vendor/glad
bash scripts/run_env.sh -m scripts.public_refine_evaluate --stage validation
bash scripts/run_env.sh -m scripts.public_refine_evaluate --stage public_test
bash scripts/run_env.sh -m scripts.public_refine_evaluate --stage field
bash scripts/run_env.sh -m scripts.public_transvis_evaluate --stage field --vendor {WORK}/vendor/TransVisDrone --dependencies {WORK}/vendor/transvis_dependencies
bash scripts/run_env.sh -m scripts.public_refine_replay
bash scripts/run_env.sh -m scripts.public_refine_export
bash scripts/run_env.sh -m scripts.public_refine_report
'''
    (WORK/'commands.txt').write_text(commands)
    completed=dict(offline_round_complete=True,public_selection_passes_90_90=frozen['passes_90_90'],
        field_selected_passes_90_90=all(field['selected'][key]>=.9 for key in ('precision','recall')),
        field_used_for_training=False,field_used_for_selection=False,
        field_prior_exposure='Historical regressions before this round. Final scene regression only.',
        data_counts=audit['counts'],data_source_counts=audit['by_source'],
        replay_parity=replay_parity,replay_processing_fps=processing_fps,
        reviewed_public_sample_counts={'positive':16,'negative':16},
        source_label_counts={split:dict(Counter('positive' if row['boxes'] else 'negative' for row in rows if row['split']==split)) for split in ('train','val')},
        pending=['Onboard timing','Wide/tele camera mapping and switching test; USB RC unavailable',
                 'Separate oblique and same-height scene acceptance','Full-clip temporal ground truth and confirmed field negative segments'],
        source_hashes={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in
            list(ROOT.glob('scripts/public_refine*.py'))+[ROOT/'scripts/public_transvis_evaluate.py',ROOT/'scripts/public_local_classifier.py',
            ROOT/'scripts/compare_small_eval.py',ROOT/'scripts/field_p2_verify_roi.py']},
        files={str(p.relative_to(WORK)):hashlib.sha256(p.read_bytes()).hexdigest() for p in
            [WORK/'manifest.jsonl',WORK/'freeze.json',WORK/'field_results.json',WORK/'public_test_results.json',WORK/'export/detector.pt',WORK/'export/classifier.pt',WORK/'report.html',WORK/'commands.txt']})
    (WORK/'completion.json').write_text(json.dumps(completed,indent=2))
    print('PUBLIC_ROUND_REPORT_COMPLETE',flush=True)


if __name__=='__main__':
    main()
