"""Aggregate recorded closed-loop trials without re-running Gazebo."""
import argparse
import json
from pathlib import Path

TARGET_NAMES={"drone":"无人机","cart":"地面小车","mannequin":"假人"}
CASE_NAMES={"normal":"正常照明","dim":"低照","turn":"转弯","box":"箱体阻挡","rail":"横栏阻挡"}


def report(directory):
    trials=[]
    for path in sorted(directory.glob("*/metrics.json")):
        manifest=path.with_name("manifest.json")
        if not manifest.is_file():
            continue
        trials.append((json.loads(manifest.read_text()),json.loads(path.read_text()),path.parent))
    if not trials:
        raise ValueError("No completed closed-loop trials")
    lines=["# Gazebo 室内闭环验收记录","",
           f"已记录 {len(trials)} 组，通过 {sum(score['passed'] for _,score,_ in trials)} 组。"
           "每组在同一架跟随机上同时运行 RGB-D 观测、避障规划和速度控制。","",
           "|目标|场景|最小静态净空|跟随距离达标率|正确观测率|接触消息|完成绕行|本轮结果|回放|",
           "|---|---|---:|---:|---:|---:|---|---|---|"]
    for meta,score,path in trials:
        lines.append("|"+"|".join((TARGET_NAMES[meta["target"]],CASE_NAMES.get(meta["case"],meta["case"]),
            f'{score["minimum_static_clearance_m"]:.2f} m',f'{score["follow_band_fraction"]:.1%}',
            f'{score["correct_observation_fraction"]:.1%}',str(score["contact_messages"]),
            "是" if score["passes_pillar"] and score["avoid_frames"] else "否",
            "通过" if score["passed"] else "未通过",f"[视频]({path.name}/closed_loop.mp4)"))+"|")
    lines += ["","## 本轮通过条件","",
              "- 静态障碍接触消息为 0，保守机体包络的最小静态净空至少 0.15 m。"
              "直线受阻时进入避障状态，最终越过障碍验收截面。",
              "- 去掉前 3 秒初始化后，至少 75% 的帧在 1.3–3.2 m 水平跟随距离内。",
              "- 同一时段至少 75% 的帧从当前图像得到正确目标位置，水平误差容限为 0.65 m。失跟帧计为失败。",
              "- 以上门槛是本轮首轮仿真的工程设定。现场限速、净空和验收门槛需按最终场地和机型确定。",
              "","## 方法和边界","",
              "深度转换为占用栅格，A* 绕开膨胀障碍，近距离深度检查负责制动。"
              "相机 RGB 和深度结合选定类别的尺寸和外观约束识别目标，使用历史观测预测短时搜索范围。"
              "Gazebo 原生四旋翼控制器接收速度指令并产生转子推力。",
              "",
              f"各试验的感知代码哈希共有 {len({m['sha256']['guidance.py'] for m,_,_ in trials})} 个版本。"
              "感知输入为 RGB、Gazebo 模拟深度和里程计。脚本目标轨迹和场景几何用于评分与俯视图。"
              "低照场景调整场景光照。",
              "",
              "目前使用同一类简单房间、预先选择目标类别、标称相机、仿真里程计和理想深度。"
              "跟随机按预设高度沿房间纵向跟随，目标转弯组在此方向上叠加横向转弯，无人机目标同时有小幅升降。"
              "横栏专项包含两根可见立柱。脱离支撑的细杆及透明障碍需要另行验收。"
              "实机成像、身份干扰、传感器延迟和板端硬件性能也需独立验证。"]
    output=directory/"闭环验收报告.md"
    output.write_text("\n".join(lines)+"\n")
    print(output)


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory",type=Path)
    report(parser.parse_args().directory)
