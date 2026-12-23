"""Finish the already-authorized offline pipeline after training releases the GPU."""
import json,subprocess,sys,time
from pathlib import Path


def main():
    w=Path('/media/stafff/data2/UDTA_training/public_joint_20261208')
    deadline=time.monotonic()+1800
    while not (w/'training_complete.json').exists():
        if time.monotonic()>deadline:raise TimeoutError('Training completion file not produced')
        time.sleep(5)
    def run(module,*args):subprocess.run([sys.executable,'-u','-m',module,*args],check=True)
    run('scripts.public_joint_experiment')
    run('scripts.public_joint_export')
    run('scripts.public_joint_parity','--trained')
    run('scripts.public_joint_cases')
    f=json.loads((w/'freeze.json').read_text())
    commands=f'''# 本轮实际命令；训练产物已存在时脚本会保护性拒绝覆盖。
cd /home/stafff/my_work/UDTA
# 官方源采集（只下载固定清单中原始成员；保留CRC和SHA256）
.venv/bin/python -m scripts.public_joint_acquire mavvid
.venv/bin/python -m scripts.public_joint_acquire halmstad
.venv/bin/python -m scripts.public_joint_acquire fred
# 拍摄组、重复图审计（background_group_edges.json为本轮合并证据）
.venv/bin/python -m scripts.public_joint_prepare --kind train
.venv/bin/python -m scripts.public_joint_group_scenes
.venv/bin/python -m scripts.public_joint_prepare --kind train
.venv/bin/python -m scripts.public_joint_prepare --kind val-stream
.venv/bin/python -m scripts.public_joint_prepare --kind test
.venv/bin/python -m scripts.public_joint_qc
# 训练；如需复跑，请先复制本轮数据清单/配置到新的工作目录，再以--work指定。
.venv/bin/python -m scripts.public_joint_train --epochs 12 --batch 8
# 内部单因素评估、冻结，再统一独立验证（脚本校验权重/代码哈希）
.venv/bin/python -m scripts.public_joint_experiment
# 已有权重独立复查，不覆盖原结果
.venv/bin/python -m scripts.public_joint_eval --dataset test --config baseline_640 --tag _recheck
.venv/bin/python -m scripts.public_joint_eval --dataset test --config {f['config']} --tag _recheck
# 导出离线ONNX，opset13，固定{960 if f['config']=='trained_960' else 640}输入，不安装或部署到设备
.venv/bin/python -m scripts.public_joint_export
.venv/bin/python -m scripts.public_joint_parity --trained
.venv/bin/python -m scripts.public_joint_report
# 桌面需要可见CUDA设备；权限隔离导致不可见时应按本次授权方式运行，不能静默改为CPU。
'''
    (w/'commands.txt').write_text(commands)
    run('scripts.public_joint_report')
    (w/'offline_pipeline_complete.json').write_text(json.dumps(dict(completed=True,scope='Offline public detection; field tracking and flight not accepted'),indent=2))
    print('OFFLINE_PIPELINE_COMPLETE',flush=True)


if __name__=='__main__':main()
