import csv
import argparse
import json
from collections import defaultdict
from pathlib import Path
import numpy as np
import matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt

ROOT=Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser()
parser.add_argument('--results-dir',type=Path,default=ROOT/'results')
RESULTS=parser.parse_args().results_dir.resolve()
records=[json.loads(p.read_text()) for p in sorted(RESULTS.glob('*_n*_s*/summary.json'))]
if not records:raise SystemExit('No completed trials')
with (RESULTS/'all_trials.csv').open('w') as f:
    writer=csv.DictWriter(f,fieldnames=records[0].keys());writer.writeheader();writer.writerows(records)
groups=defaultdict(list)
for r in records:groups[(r['model'],r['followers'])].append(r)
summary=[]
for (model,n),rs in sorted(groups.items()):
    def avg(k):
        vals=[r[k] for r in rs if r[k] is not None]
        return float(np.mean(vals)) if vals else None
    summary.append(dict(model=model,followers=n,trials=len(rs),successes=sum(r['follow_success'] for r in rs),
        trial_success_rate=avg('follow_success'),rmse_mean_m=avg('formation_rmse_m'),
        visible_iou_mean=avg('visible_iou_mean'),iou50_rate=avg('visible_success_iou50'),
        p95_latency_mean_ms=avg('latency_p95_ms'),single_stream_fps_mean=avg('single_stream_fps'),
        worst_unavailable_s=max((r['unavailable_max_s'] or 0 for r in rs)),
        minimum_clearance_m=min(r['clearance_min_m'] for r in rs)))
(RESULTS/'aggregate.json').write_text(json.dumps(summary,indent=2))
full_chain=all('detector' in r for r in records)
protocol=('RTX 4060；DUT实测标定检测重放 + 多线索身份关联 + 实际SOT RGB推理 + 点质量动力学；'
          '15秒/试验；前2秒不计入统计；10Hz锁步。' if full_chain else
          'RTX 4060；合成 RGB + 点质量动力学；15秒/试验；前2秒不计入统计；首帧人工框；10Hz 锁步。')
lines=['# 本次闭环仿真实测汇总','',protocol,
    ('本轮联合闭环统一为3架跟随机，场景为转弯、遮挡和相似目标干扰。' if full_chain else
     '不同跟随数量分开汇总；2跟随机只测转弯和通信中断，不与3跟随机的六场景汇总横向排名。'),' ',
    '| 算法 | 跟随机 | 成功/试验 | 平均编队RMSE/m | 可见帧平均IoU | IoU≥0.5比例 | 各试验P95推理耗时均值/ms |',
    '|---|---:|---:|---:|---:|---:|---:|']
def fmt(v):return '-' if v is None else f'{v:.3f}'
for r in summary:
    lines.append(f"| {r['model']} | {r['followers']} | {r['successes']}/{r['trials']} | {fmt(r['rmse_mean_m'])} | {fmt(r['visible_iou_mean'])} | {fmt(r['iou50_rate'])} | {fmt(r['p95_latency_mean_ms'])} |")
lines+=['','## 分场景（3跟随机）','',
    '| 算法 | 场景 | 成功/试验 | RMSE均值±标准差/m | 最长视觉不可用/s |','|---|---|---:|---:|---:|']
for model in sorted({r['model'] for r in records}):
    for sc in ['straight','turn','occlusion','comm_loss','distractor','blur']:
        rs=[r for r in records if r['model']==model and r['scenario']==sc and r['followers']==3]
        if not rs:continue
        vals=[r['formation_rmse_m'] for r in rs]
        gap='-' if model=='broadcast' else f"{max(r['unavailable_max_s'] for r in rs):.1f}"
        lines.append(f"| {model} | {sc} | {sum(r['follow_success'] for r in rs)}/{len(rs)} | {np.mean(vals):.3f} ± {np.std(vals,ddof=1) if len(vals)>1 else 0:.3f} | {gap} |")
lines+=['','完整逐帧数据见各试验的 frames.csv。P95均值不是合并所有帧后的P95。',
    '单流FPS为每试验平均跟踪调用耗时的倒数，不含相机采集/编码/通信/渲染，不是妙算3速度。',
    '成功：编队误差≤3m占比≥95%、最小间隔≥4m，同时可见帧IoU≥0.5占比≥80%、误跟帧占比≤5%。',
    ('检测调用只在SEARCH/REACQUIRE触发；闭环检测框为真实测试集指标标定的统计重放，不是对简笔渲染图直接检测。' if full_chain else ''),
    '各展示场景仅1个指定种子；不据此宣称真实任务成功概率或统计显著性。']
(RESULTS/'summary.md').write_text('\n'.join(lines)+'\n')
models=sorted({r['model'] for r in records})
fig,axs=plt.subplots(1,2,figsize=(11,4.2))
for model in models:
    scenes=(['turn','occlusion','distractor'] if full_chain else
            ['straight','turn','occlusion','comm_loss','distractor','blur'])
    vals=[]
    for s in scenes:
        rs=[r['formation_rmse_m'] for r in records if r['model']==model and r['scenario']==s and r['followers']==3]
        vals.append(np.mean(rs) if rs else np.nan)
    axs[0].plot(scenes,vals,marker='o',label=model)
axs[0].set_ylabel('Formation RMSE (m), mean across seeds');axs[0].tick_params(axis='x',rotation=25)
axs[0].legend(fontsize=8);axs[0].grid(alpha=.25)
vals=[r for r in summary if r['followers']==3 and r['model']!='broadcast']
axs[1].bar([r['model'] for r in vals],[r['p95_latency_mean_ms'] for r in vals],color=['#2563eb','#0d9488','#d97706'][:len(vals)])
axs[1].set_ylabel('Mean per-trial P95 tracking latency (ms)')
axs[1].grid(axis='y',alpha=.25)
fig.suptitle('RTX 4060 | synthetic RGB, point mass, 10 Hz lockstep | NOT DJI SITL',fontsize=11)
fig.tight_layout();fig.savefig(RESULTS/'comparison.png',dpi=170);plt.close(fig)
print(json.dumps(summary,indent=2))
