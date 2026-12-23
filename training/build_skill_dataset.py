#!/usr/bin/env python3
"""Build a strictly validated SFT dataset (train/valid/test) for dji_control's 13 skills + 7 actions.

Every positive sample is checked against skill.planner.validate_steps() and
skill.planner.validate_intent() so zero malformed or inconsistent labels enter training.
"""
import argparse
import json
import random
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from skill.planner import validate_intent, validate_steps
from skill.prompts import execution_prompt

CN_NUM = {1: "一", 2: "二", 3: "三", 4: "四", 5: "五", 6: "六", 7: "七", 8: "八", 9: "九", 10: "十", 12: "十二", 15: "十五", 20: "二十", 30: "三十", 45: "四十五", 60: "六十", 90: "九十", 120: "一百二十", 180: "一百八十"}
HEADINGS = [
    ("北", 0), ("正北", 0), ("东北", 45), ("东", 90), ("正东", 90),
    ("东南", 135), ("南", 180), ("正南", 180), ("西南", 225),
    ("西", 270), ("正西", 270), ("西北", 315),
]
MOVE_DIRS = [
    ("forward", ["向前", "往前", "前进"]),
    ("backward", ["向后", "往后", "后退"]),
    ("left", ["向左", "往左", "左移"]),
    ("right", ["向右", "往右", "右移"]),
    ("up", ["向上", "往上", "上升", "爬升", "拉高", "抬高"]),
    ("down", ["向下", "往下", "下降", "降高"]),
    ("north", ["向北", "往北", "向正北"]),
    ("south", ["向南", "往南", "向正南"]),
    ("east", ["向东", "往东", "向正东"]),
    ("west", ["向西", "往西", "向正西"]),
    ("northeast", ["向东北", "往东北"]),
    ("southeast", ["向东南", "往东南"]),
    ("southwest", ["向西南", "往西南"]),
    ("northwest", ["向西北", "往西北"]),
]
SHAPES = [
    ("line", ["横队", "横排队形", "一字横队"]),
    ("column", ["纵队", "纵排编队", "一列纵队"]),
    ("triangle", ["三角队", "三角编队", "三角形编队"]),
    ("v", ["人字队", "人字形编队", "V字编队"]),
    ("vertical", ["上下编队", "垂直编队", "竖直编队", "上下队形"]),
]


def fmt_ids_text(ids, rng, allow_all=True):
    if ids == [1, 2, 3] and allow_all and rng.random() < 0.55:
        return rng.choice(["三机", "3机", "三架飞机", "3架无人机", "全部飞机", "所有无人机", "1、2、3号机"])
    labels = []
    for i in ids:
        num = rng.choice([str(i), CN_NUM[i]]) if i != 2 else rng.choice(["2", "二", "两"])
        # Avoid "两号" which is unnatural in Chinese
        if num == "两":
            num = "二"
        unit = rng.choice(["号机", "号", "号无人机", "号飞机"])
        labels.append(f"{num}{unit}")
    sep = rng.choice(["、", "，", "和"]) if len(labels) == 2 else rng.choice(["、", "，"])
    return sep.join(labels)


def fmt_num(val, rng):
    if isinstance(val, int) and val in CN_NUM and rng.random() < 0.35:
        return "两" if val == 2 else CN_NUM[val]
    return str(val)


def make_prefix(ids_text, rng):
    # Avoid unnatural "请让3机..." / "请让全部..." prefix on collective terms
    if ids_text in ("三机", "3机", "三架飞机", "3架无人机", "全部飞机", "所有无人机", "1、2、3号机"):
        return rng.choice([ids_text, ids_text, f"让{ids_text}"])
    return rng.choice([f"{ids_text}", f"让{ids_text}", f"请{ids_text}", f"请让{ids_text}"])


def pick_ids(rng, include_multi=True):
    if not include_multi:
        return [rng.choice([1, 2, 3])]
    return rng.choice([[1], [2], [3], [1, 2], [1, 3], [2, 3], [1, 2, 3], [1, 2, 3]])


def sample_one(category, rng, v11=False, v12=False):
    v11 = v11 or v12
    if category == "person_detect":
        enabled = rng.choice([True, False])
        ids = pick_ids(rng)
        unnamed = False if v12 else (rng.random() < 0.12 and enabled)
        verb = rng.choice(["开启", "打开", "开始", "启动"]) if enabled else rng.choice(["关闭", "停止", "取消", "结束"])
        noun = rng.choice(["人员识别", "人员检测", "行人识别", "人物检测", "识别"])
        if unnamed:
            text = f"{verb}{noun}"
            ids = [1]
        else:
            text = f"{make_prefix(fmt_ids_text(ids, rng), rng)}{verb}{noun}"
        return text, [{"skill": "person_detect", "args": {"enabled": enabled}, "ids": ids}]

    if category == "person_follow":
        ids = pick_ids(rng, include_multi=False) if rng.random() < 0.7 else pick_ids(rng)
        args = {}
        parts = []
        if rng.random() < 0.75:
            tid = rng.choice([1, 2, 3, 4, 5, 6, 7, 8, 9, 12, 15, 23])
            args["target_id"] = tid
            follow_phrases = [
                f"跟踪目标编号{tid}", f"跟踪{tid}号目标", f"跟踪编号{tid}的人员", f"跟随人员{tid}",
            ]
            if v12:
                follow_phrases.extend([
                    f"跟踪画面里编号{tid}的人员", f"跟踪画面中{tid}号目标",
                    f"跟踪画面里的{tid}号人员", f"跟随画面中编号{tid}的人",
                    f"锁定编号{tid}的目标", f"跟住画面里编号{tid}的目标",
                    f"跟踪目标{tid}", f"跟随目标编号{tid}",
                ])
            parts.append(rng.choice(follow_phrases))
        else:
            parts.append(rng.choice(["开启人员跟踪", "跟踪人员", "开始跟人", "跟踪当前目标"]))
        if rng.random() < 0.35:
            sp = rng.choice([0.3, 0.5, 0.8, 1, 1.2, 1.5, 2])
            args["speed_mps"] = sp
            parts.append(f"速度{sp}米每秒")
        if rng.random() < 0.25:
            hf = rng.choice([0.2, 0.3, 0.35, 0.4, 0.5, 0.6])
            args["height_fraction"] = hf
            parts.append(f"画面比例{hf}")
        text = f"{make_prefix(fmt_ids_text(ids, rng), rng)}{'，'.join(parts)}"
        return text, [{"skill": "person_follow", "args": args, "ids": ids}]

    if category == "directional_recon":
        ids = pick_ids(rng, include_multi=False) if rng.random() < 0.75 else pick_ids(rng)
        if rng.random() < (0.85 if v11 else 0.8):
            hlabel, hdeg = rng.choice(HEADINGS)
            dir_phrase = rng.choice([f"向{hlabel}", f"朝{hlabel}", f"往{hlabel}"]) if v11 else f"向{hlabel}"
        else:
            hdeg = rng.choice([15, 30, 60, 120, 150, 210, 240, 300, 330])
            dir_phrase = rng.choice([f"朝航向{hdeg}度", f"按航向{hdeg}度", f"向{hdeg}度方向"]) if v11 else f"朝航向{hdeg}度"
        args = {"heading_deg": hdeg}
        verb = rng.choice(["侦察人员", "侦查人员", "搜索人员", "寻找人员", "找人", "侦察"])
        text = f"{make_prefix(fmt_ids_text(ids, rng), rng)}{dir_phrase}{verb}"
        if rng.random() < 0.3:
            sp = rng.choice([0.4, 0.5, 0.8, 1, 1.5])
            args["speed_mps"] = sp
            text += f"，速度{sp}米每秒"
        if rng.random() < 0.2:
            hf = rng.choice([0.25, 0.35, 0.45, 0.5])
            args["height_fraction"] = hf
            text += f"，画面高度比例{hf}"
        return text, [{"skill": "directional_recon", "args": args, "ids": ids}]

    if category == "visual_stop":
        ids = pick_ids(rng)
        nouns = ["视觉任务", "跟踪", "人员跟踪", "侦察", "定向侦察"]
        verbs = ["停止", "结束", "关闭", "取消", "中止"]
        if v12:
            nouns = ["视觉任务", "跟踪", "人员跟踪", "目标跟踪", "侦察", "定向侦察", "人员侦察", "搜索"]
            if rng.random() < 0.25 and len(ids) == 1:
                i = ids[0]
                verb = rng.choice(verbs)
                noun = rng.choice(nouns)
                text = rng.choice([f"{verb}{i}号机的{noun}", f"{verb}{i}号机{noun}", f"请{verb}{i}号机的{noun}"])
                return text, [{"skill": "visual_stop", "args": {}, "ids": ids}]
        noun = rng.choice(nouns)
        verb = rng.choice(verbs)
        text = f"{make_prefix(fmt_ids_text(ids, rng), rng)}{verb}{noun}"
        return text, [{"skill": "visual_stop", "args": {}, "ids": ids}]

    if category == "flight_prepare":
        ids = pick_ids(rng)
        word = rng.choice(["准备", "执行预设准备", "开始准备", "备飞"])
        text = f"{make_prefix(fmt_ids_text(ids, rng), rng)}{word}"
        return text, [{"skill": "flight_prepare", "args": {}, "ids": ids}]

    if category == "flight_ascend":
        ids = pick_ids(rng)
        word = rng.choice(["升高", "抬升", "执行预设升高", "进行升高", "预设升高", "执行升高"] if v11 else ["升高", "抬升", "执行预设升高", "进行升高"])
        text = f"{make_prefix(fmt_ids_text(ids, rng), rng)}{word}"
        return text, [{"skill": "flight_ascend", "args": {}, "ids": ids}]

    if category == "flight_depart":
        if rng.random() < (0.55 if v11 else 0.65):
            i = rng.choice([1, 2, 3])
            word = rng.choice(["出发", "执行预设出发", "按预设出发", "开始出发", "预设出发"] if v11 else ["出发", "执行预设出发", "按预设出发", "开始出发"])
            return f"{make_prefix(fmt_ids_text([i], rng, False), rng)}{word}", [
                {"skill": "flight_depart", "args": {"role": i}, "ids": [i]}
            ]
        ids = sorted(rng.choice([[1, 2], [1, 3], [2, 3], [1, 2, 3]]))
        word = rng.choice(["出发", "执行预设出发", "按预设出发", "开始出发"] if v11 else ["出发", "执行预设出发"])
        return f"{make_prefix(fmt_ids_text(ids, rng), rng)}{word}", [
            {"skill": "flight_depart", "args": {"role": i}, "ids": [i]} for i in ids
        ]

    if category == "formation_front":
        ids = pick_ids(rng)
        word = rng.choice(["切换前队形", "前后变阵", "切到前队形", "前后队形", "执行前后变阵"] if v11 else ["切换前队形", "前后变阵", "切到前队形", "前后队形"])
        args = {} if v11 else ({"role": ids[0]} if len(ids) == 1 and rng.random() < 0.5 else {})
        return f"{make_prefix(fmt_ids_text(ids, rng), rng)}{word}", [
            {"skill": "formation_front", "args": args, "ids": ids}
        ]

    if category == "formation_vertical":
        ids = pick_ids(rng)
        word = rng.choice(["切换竖队形", "上下变阵", "变成竖队形", "切到上下变阵", "切换上下变阵", "竖队形变阵", "执行上下变阵"] if v11 else ["切换竖队形", "上下变阵", "变成竖队形", "切到上下变阵"])
        args = {} if v11 else ({"role": ids[0]} if len(ids) == 1 and rng.random() < 0.5 else {})
        return f"{make_prefix(fmt_ids_text(ids, rng), rng)}{word}", [
            {"skill": "formation_vertical", "args": args, "ids": ids}
        ]

    if category == "formation_origin":
        ids = pick_ids(rng)
        word = rng.choice(["归位", "回原点", "回到原点", "编队归位", "返回原点", "回到初始站位", "执行预设归位"] if v11 else ["归位", "回原点", "回到原点", "编队归位", "返回原点"])
        args = {} if v11 else ({"role": ids[0]} if len(ids) == 1 and rng.random() < 0.5 else {})
        return f"{make_prefix(fmt_ids_text(ids, rng), rng)}{word}", [
            {"skill": "formation_origin", "args": args, "ids": ids}
        ]

    if category == "flight_stop":
        ids = pick_ids(rng)
        phrase = rng.choice(["解散编队", "退出编队", "解除编队", "取消编队", "结束编队", "停止编队", "取消伴飞", "解散队形", "停止脚本", "停下"])
        text = f"{phrase}" if ids == [1, 2, 3] and "编队" in phrase and rng.random() < 0.4 else f"{make_prefix(fmt_ids_text(ids, rng), rng)}{phrase}"
        return text, [{"skill": "flight_stop", "args": {}, "ids": ids}]

    if category == "formation":
        leader = rng.choice([1, 2, 3])
        others = [i for i in (1, 2, 3) if i != leader]
        rng.shuffle(others)
        use_two = rng.random() < 0.25
        members = [leader, others[0]] if use_two else [leader, others[0], others[1]]
        shapes_pool = SHAPES
        if v12:
            shapes_pool = [
                ("line", ["横队", "横排队形", "一字横队", "左右编队", "横向编队"]),
                ("column", ["纵队", "纵排编队", "一列纵队", "前后编队", "前后编队", "前后编队"]),
                ("triangle", ["三角队", "三角编队", "三角形编队"]),
                ("v", ["人字队", "人字形编队", "V字编队"]),
                ("vertical", ["上下编队", "垂直编队", "竖直编队"]),
            ]
        shape, shape_words = rng.choice(shapes_pool)
        if v12 and rng.random() < 0.35:
            shape, shape_words = ("column", ["前后编队", "纵队", "纵排编队"])
        sword = rng.choice(shape_words)
        spacing = rng.choice([3, 4, 5, 6, 8, 10, 12])
        has_sp = rng.random() < 0.75
        actual_sp = spacing if has_sp else 4
        if shape == "vertical" and len(members) == 3 and rng.random() < 0.55:
            up_id, down_id = others[0], others[1]
            sp_txt = f"，高度差{fmt_num(spacing, rng)}米" if has_sp else ""
            text = rng.choice([
                f"三机以{leader}号为领机，{up_id}号在上方、{down_id}号在下方，组成{sword}{sp_txt}",
                f"{leader}号作为领航机居中，{up_id}号在它上方、{down_id}号在它下方，建立{sword}{sp_txt}",
            ])
            return text, [{"op": "formation", "ids": [leader, up_id, down_id], "leader": leader, "shape": "vertical", "spacing": actual_sp}]
        sp_txt = rng.choice([f"，间距{fmt_num(spacing, rng)}米", f"，相隔{spacing}m", f"，间隔{fmt_num(spacing, rng)}米"]) if has_sp else ""
        if use_two:
            ids_txt = fmt_ids_text(sorted(members), rng, False)
            text = f"{ids_txt}以{leader}号为领机组成{sword}{sp_txt}"
            return text, [{"op": "formation", "ids": [leader, others[0]], "leader": leader, "shape": shape, "spacing": actual_sp}]
        lead_txt = rng.choice([f"以{leader}号为基准", f"以{leader}号为领机", f"由{leader}号领飞", f"以{leader}号为首"])
        if v12 and rng.random() < 0.35:
            join = rng.choice(["进行", "组成", "排成", "切换成"])
            text = f"以{leader}号机为基准{join}{sword}{sp_txt}"
            return text, [{"op": "formation", "ids": [leader, *sorted(others)], "leader": leader, "shape": shape, "spacing": actual_sp}]
        prefix = rng.choice(["三机", "3机", "1号、2号、3号机", "全部无人机"])
        text = f"{prefix}{lead_txt}组成{sword}{sp_txt}"
        return text, [{"op": "formation", "ids": [leader, *sorted(others)], "leader": leader, "shape": shape, "spacing": actual_sp}]

    if category == "escort":
        mode = rng.choice(["both_merged", "both_split", "single", "chain", "chain"] if v11 else ["both_merged", "both_split", "single", "chain"])
        spacing = rng.choice([3, 4, 5, 6, 8, 10])
        has_sp = rng.random() < 0.75
        actual_sp = spacing if has_sp else 4
        sp_txt = rng.choice([f"，间距{fmt_num(spacing, rng)}米", f"，间隔{fmt_num(spacing, rng)}米", f"，相距{spacing}m"]) if has_sp else ""
        if mode == "single":
            leader, follower = rng.sample([1, 2, 3], 2)
            side, stxt = rng.choice([("left", "左侧"), ("left", "左边"), ("right", "右侧"), ("right", "右边")])
            text = rng.choice([
                f"{follower}号在{leader}号{stxt}伴飞{sp_txt}",
                f"让{follower}号跟随{leader}号{stxt}护航{sp_txt}",
            ])
            return text, [{"op": "escort", "ids": [follower], "leader": leader, "side": side, "spacing": actual_sp}]
        if mode == "chain":
            a, b, c = rng.sample([1, 2, 3], 3)
            s1, s1t = rng.choice([("left", "左侧"), ("right", "右侧")])
            s2, s2t = rng.choice([("left", "左侧"), ("right", "右侧")])
            text = rng.choice([
                f"{b}号跟随{a}号{s1t}伴飞，{c}号在{b}号{s2t}伴飞{sp_txt}",
                f"{b}号在{a}号{s1t}伴飞，{c}号跟随{b}号{s2t}伴飞{sp_txt}",
                f"让{b}号跟{a}号{s1t}伴飞，{c}号跟{b}号{s2t}伴飞{sp_txt}",
            ]) if v11 else f"{b}号跟随{a}号{s1t}伴飞，{c}号在{b}号{s2t}伴飞{sp_txt}"
            return text, [
                {"op": "escort", "ids": [b], "leader": a, "side": s1, "spacing": actual_sp},
                {"op": "escort", "ids": [c], "leader": b, "side": s2, "spacing": actual_sp},
            ]
        leader = rng.choice([1, 2, 3])
        left_id, right_id = rng.sample([i for i in (1, 2, 3) if i != leader], 2)
        if mode == "both_merged":
            text = rng.choice([
                f"以{leader}号为领机，{left_id}号在左、{right_id}号在右伴飞{sp_txt}",
                f"{right_id}号在{leader}号右边伴飞，{left_id}号在{leader}号左边伴飞{sp_txt}",
                f"让{left_id}号和{right_id}号分列{leader}号两侧伴飞{sp_txt}",
            ])
            return text, [{"op": "escort", "ids": [left_id, right_id], "leader": leader, "side": "both", "spacing": actual_sp}]
        text = f"以{leader}号为领机，{left_id}号和{right_id}号左右伴飞{sp_txt}"
        return text, [
            {"op": "escort", "ids": [left_id], "leader": leader, "side": "left", "spacing": actual_sp},
            {"op": "escort", "ids": [right_id], "leader": leader, "side": "right", "spacing": actual_sp},
        ]

    if category == "takeoff":
        ids = pick_ids(rng)
        if rng.random() < 0.75:
            h = rng.choice([2, 3, 4, 5, 6, 8, 10, 12, 15, 20, 30])
            text = f"{make_prefix(fmt_ids_text(ids, rng), rng)}{rng.choice(['起飞到', '起飞', '升空到'])}{fmt_num(h, rng)}米"
            return text, [{"action": "takeoff", "ids": ids, "params": {"target_height_m": h}}]
        text = f"{make_prefix(fmt_ids_text(ids, rng), rng)}{rng.choice(['起飞', '原地起飞', '升空'])}"
        return text, [{"action": "takeoff", "ids": ids}]

    if category == "relative_move":
        ids = pick_ids(rng)
        if rng.random() < (0.24 if v11 else 0.12):
            d = rng.choice([2, 3, 4, 5, 6, 8, 10]) if v11 else rng.choice([2, 3, 5, 8, 10])
            sq_txt = rng.choice([
                f"飞一个边长{fmt_num(d, rng)}米的正方形",
                f"画一个边长{fmt_num(d, rng)}米的正方形",
                f"飞边长{fmt_num(d, rng)}m的正方形",
                f"走一个边长{fmt_num(d, rng)}米的正方形",
            ]) if v11 else f"飞一个边长{fmt_num(d, rng)}米的正方形"
            text = f"{make_prefix(fmt_ids_text(ids, rng), rng)}{sq_txt}"
            return text, [{"action": "relative_move", "ids": ids, "params": {"direction": dr, "distance_m": d}}
                          for dr in ("forward", "right", "backward", "left")]
        direction, words = rng.choice(MOVE_DIRS[6:] if (v11 and rng.random() < 0.65) else MOVE_DIRS)
        w = rng.choice(words)
        d = rng.choice([1, 2, 3, 4, 5, 6, 8, 10, 15, 20, 30, 50])
        suffix = "米" if rng.random() < 0.8 else "m"
        if w in ("左移", "右移", "前进", "后退", "上升", "下降", "爬升", "拉高", "抬高", "降高"):
            text = f"{make_prefix(fmt_ids_text(ids, rng), rng)}{w}{fmt_num(d, rng)}{suffix}"
        else:
            verb = rng.choice(["飞", "飞行", "移动", ""])
            text = f"{make_prefix(fmt_ids_text(ids, rng), rng)}{w}{verb}{fmt_num(d, rng)}{suffix}"
        return text, [{"action": "relative_move", "ids": ids, "params": {"direction": direction, "distance_m": d}}]

    if category == "rotate":
        ids = pick_ids(rng)
        if rng.random() < (0.45 if v11 else 0.65):
            direction, word = rng.choice([("left", "左转"), ("left", "向左转"), ("left", "向左偏转"), ("right", "右转"), ("right", "向右转"), ("right", "向右偏转")])
            ang = rng.choice([15, 30, 45, 60, 90, 120, 135, 180])
            text = f"{make_prefix(fmt_ids_text(ids, rng), rng)}{word}{fmt_num(ang, rng)}度"
            return text, [{"action": "rotate", "ids": ids, "params": {"direction": direction, "angle_deg": ang}}]
        hlabel, hdeg = rng.choice([h for h in HEADINGS if len(h[0]) >= 2 or h[0] in ("东", "南", "西", "北")])
        plain = hlabel.lstrip("正")
        word = rng.choice([f"朝向{hlabel}", f"面向{hlabel}", f"回到正{plain}", f"转向正{plain}", f"机头朝向{hlabel}"] if v11 else [f"朝向{hlabel}", f"面向{hlabel}", f"回到正{plain}"])
        return f"{make_prefix(fmt_ids_text(ids, rng), rng)}{word}", [
            {"action": "rotate", "ids": ids, "params": {"heading_deg": hdeg}}
        ]

    if category == "hover_wait":
        ids = pick_ids(rng)
        action = rng.choice(["hover", "wait"])
        verb = rng.choice(["悬停", "停留", "停顿"]) if action == "hover" else rng.choice(["等待", "稍等"])
        if rng.random() < 0.8:
            dur = rng.choice([1, 2, 3, 5, 8, 10, 15, 20, 30])
            return f"{make_prefix(fmt_ids_text(ids, rng), rng)}{verb}{fmt_num(dur, rng)}秒", [
                {"action": action, "ids": ids, "params": {"duration_s": dur}}
            ]
        return f"{make_prefix(fmt_ids_text(ids, rng), rng)}{verb}", [{"action": action, "ids": ids}]

    if category == "land_rth":
        ids = pick_ids(rng)
        if rng.random() < 0.5:
            return f"{make_prefix(fmt_ids_text(ids, rng), rng)}{rng.choice(['降落', '着陆', '落地'])}", [
                {"action": "land", "ids": ids}
            ]
        return f"{make_prefix(fmt_ids_text(ids, rng), rng)}{rng.choice(['返航', '飞回起点', '回家'])}", [
            {"action": "return_home", "ids": ids}
        ]

    if category == "multi_step":
        patterns = [
            "prepare_ascend",
            "prepare_ascend_formation",
            "takeoff_move_rotate",
            "takeoff_hover_land",
            "move_hover_rth",
            "takeoff_detect",
            "takeoff_recon",
            "takeoff_formation",
            "formation_then_rth",
            "recon_then_stop",
            "contrastive_neg",
            "two_aircraft_diff",
        ]
        if v12:
            patterns.extend([
                "formation_then_stop", "formation_then_stop",
                "stop_track_then_detect_off", "stop_track_then_detect_off",
                "stop_track_then_recon",
            ])
        pattern = rng.choice(patterns)
        if pattern == "prepare_ascend":
            ids = pick_ids(rng)
            conn = rng.choice(["然后", "，再", "，接着", "，随后"])
            return f"{make_prefix(fmt_ids_text(ids, rng), rng)}准备{conn}升高", [
                {"skill": "flight_prepare", "args": {}, "ids": ids},
                {"skill": "flight_ascend", "args": {}, "ids": ids},
            ]
        if pattern == "prepare_ascend_formation":
            leader = rng.choice([1, 2, 3])
            shape, swords = rng.choice(SHAPES)
            sp = rng.choice([3, 4, 5, 6, 8])
            if v11:
                prefix = rng.choice(["1号机、2号机、3号机", "三机", "全部无人机", "1、2、3号机"])
                conn = rng.choice(["准备然后升高。然后", "准备，接着升高，再", "先准备再升高，随后"])
                text = f"{prefix}{conn}以{leader}号机为基准，进行{rng.choice(swords)}，间距{sp}米"
            else:
                text = f"1号机、2号机、3号机准备然后升高。然后以{leader}号机为基准，进行{rng.choice(swords)}，间距{sp}米"
            others = [i for i in (1, 2, 3) if i != leader]
            return text, [
                {"skill": "flight_prepare", "args": {}, "ids": [1, 2, 3]},
                {"skill": "flight_ascend", "args": {}, "ids": [1, 2, 3]},
                {"op": "formation", "ids": [leader, *others], "leader": leader, "shape": shape, "spacing": sp},
            ]
        if pattern == "takeoff_move_rotate":
            ids = pick_ids(rng)
            h = rng.choice([5, 8, 10, 15])
            d = rng.choice([5, 8, 10, 12, 20])
            ang = rng.choice([45, 90, 120, 180])
            md, mw = rng.choice([("forward", "向前飞"), ("backward", "后退"), ("left", "左移"), ("right", "右移")])
            rd, rw = rng.choice([("left", "向左转"), ("right", "向右转")])
            text = f"{fmt_ids_text(ids, rng)}起飞{h}米，{mw}{d}米，{rw}{ang}度"
            return text, [
                {"action": "takeoff", "ids": ids, "params": {"target_height_m": h}},
                {"action": "relative_move", "ids": ids, "params": {"direction": md, "distance_m": d}},
                {"action": "rotate", "ids": ids, "params": {"direction": rd, "angle_deg": ang}},
            ]
        if pattern == "takeoff_hover_land":
            ids = pick_ids(rng)
            h = rng.choice([3, 5, 8, 10])
            dur = rng.choice([2, 3, 5, 10])
            text = f"{fmt_ids_text(ids, rng)}起飞{fmt_num(h, rng)}米，悬停{fmt_num(dur, rng)}秒，然后降落"
            return text, [
                {"action": "takeoff", "ids": ids, "params": {"target_height_m": h}},
                {"action": "hover", "ids": ids, "params": {"duration_s": dur}},
                {"action": "land", "ids": ids},
            ]
        if pattern == "move_hover_rth":
            ids = pick_ids(rng)
            md, mwords = rng.choice(MOVE_DIRS[:10])
            d = rng.choice([5, 10, 15, 20])
            dur = rng.choice([2, 3, 5])
            text = f"{fmt_ids_text(ids, rng)}{rng.choice(mwords)}飞{d}米，等待{dur}秒，然后返航"
            return text, [
                {"action": "relative_move", "ids": ids, "params": {"direction": md, "distance_m": d}},
                {"action": "wait", "ids": ids, "params": {"duration_s": dur}},
                {"action": "return_home", "ids": ids},
            ]
        if pattern == "takeoff_detect":
            ids = pick_ids(rng)
            h = rng.choice([4, 5, 8, 10])
            text = f"{fmt_ids_text(ids, rng)}起飞{h}米，然后开启人员识别"
            return text, [
                {"action": "takeoff", "ids": ids, "params": {"target_height_m": h}},
                {"skill": "person_detect", "args": {"enabled": True}, "ids": ids},
            ]
        if pattern == "takeoff_recon":
            ids = [rng.choice([1, 2, 3])]
            h = rng.choice([5, 8, 10])
            hl, hd = rng.choice(HEADINGS)
            text = f"{fmt_ids_text(ids, rng)}起飞{h}米，向{hl}侦察人员"
            return text, [
                {"action": "takeoff", "ids": ids, "params": {"target_height_m": h}},
                {"skill": "directional_recon", "args": {"heading_deg": hd}, "ids": ids},
            ]
        if pattern == "takeoff_formation":
            leader = rng.choice([1, 2, 3])
            others = [i for i in (1, 2, 3) if i != leader]
            h = rng.choice([5, 8, 10])
            sp = rng.choice([3, 4, 5, 6])
            shape, swords = rng.choice(SHAPES)
            text = f"三机起飞到{h}米，然后以{leader}号为领机组成间距{sp}米的{rng.choice(swords)}"
            return text, [
                {"action": "takeoff", "ids": [1, 2, 3], "params": {"target_height_m": h}},
                {"op": "formation", "ids": [leader, *others], "leader": leader, "shape": shape, "spacing": sp},
            ]
        if pattern == "formation_then_rth":
            leader = rng.choice([1, 2, 3])
            others = [i for i in (1, 2, 3) if i != leader]
            shape, swords = rng.choice(SHAPES)
            sp = rng.choice([4, 5, 6])
            text = f"三机以{leader}号为领机组成{rng.choice(swords)}，间距{sp}米，然后全部返航"
            return text, [
                {"op": "formation", "ids": [leader, *others], "leader": leader, "shape": shape, "spacing": sp},
                {"action": "return_home", "ids": [1, 2, 3]},
            ]
        if pattern == "formation_then_stop":
            leader = rng.choice([1, 2, 3])
            others = [i for i in (1, 2, 3) if i != leader]
            shape, swords = rng.choice([
                ("line", ["横队", "左右编队"]), ("column", ["纵队", "前后编队"]),
                ("triangle", ["三角队", "三角编队"]), ("v", ["人字队"]),
                ("vertical", ["上下编队"]),
            ])
            sp = rng.choice([3, 4, 5, 6])
            sp_txt = f"，间距{sp}米" if rng.random() < 0.6 else ""
            stop_word = rng.choice(["解散编队", "退出编队", "解除编队", "取消编队", "停止编队"])
            conn = rng.choice(["，然后", "，再", "，随后"])
            text = f"三机以{leader}号为领机组成{rng.choice(swords)}{sp_txt}{conn}{stop_word}"
            return text, [
                {"op": "formation", "ids": [leader, *others], "leader": leader, "shape": shape, "spacing": sp},
                {"skill": "flight_stop", "args": {}, "ids": [1, 2, 3]},
            ]
        if pattern == "stop_track_then_detect_off":
            ids = pick_ids(rng, include_multi=False)
            stop_v = rng.choice(["停止", "结束", "取消", "中止"])
            stop_n = rng.choice(["跟踪", "人员跟踪", "侦察", "定向侦察"])
            off_v = rng.choice(["关闭", "停止", "取消"])
            off_n = rng.choice(["人员识别", "人员检测"])
            conn = rng.choice(["，然后", "，再", "，接着"])
            text = f"{fmt_ids_text(ids, rng)}{stop_v}{stop_n}{conn}{off_v}{off_n}"
            return text, [
                {"skill": "visual_stop", "args": {}, "ids": ids},
                {"skill": "person_detect", "args": {"enabled": False}, "ids": ids},
            ]
        if pattern == "stop_track_then_recon":
            ids = pick_ids(rng, include_multi=False)
            hl, hd = rng.choice(HEADINGS)
            stop_v = rng.choice(["停止", "结束", "取消"])
            conn = rng.choice(["，然后", "，再"])
            text = f"{fmt_ids_text(ids, rng)}{stop_v}跟踪{conn}向{hl}侦察"
            return text, [
                {"skill": "visual_stop", "args": {}, "ids": ids},
                {"skill": "directional_recon", "args": {"heading_deg": hd}, "ids": ids},
            ]
        if pattern == "recon_then_stop":
            ids = [rng.choice([1, 2, 3])]
            hl, hd = rng.choice(HEADINGS)
            text = f"{fmt_ids_text(ids, rng)}向{hl}侦察，然后停止侦察"
            return text, [
                {"skill": "directional_recon", "args": {"heading_deg": hd}, "ids": ids},
                {"skill": "visual_stop", "args": {}, "ids": ids},
            ]
        if pattern == "contrastive_neg":
            a = rng.choice([1, 2, 3])
            neg_text, pos_text, pos_step = rng.choice([
                (f"不要让{a}号机准备，只开启人员识别", "", {"skill": "person_detect", "args": {"enabled": True}, "ids": [a]}),
                (f"不要让{a}号机起飞，只打开人员检测", "", {"skill": "person_detect", "args": {"enabled": True}, "ids": [a]}),
                (f"别降落，{a}号机悬停5秒", "", {"action": "hover", "ids": [a], "params": {"duration_s": 5}}),
                (f"不用返航，让{a}号机向右转90度", "", {"action": "rotate", "ids": [a], "params": {"direction": "right", "angle_deg": 90}}),
                (f"不要停下来，让{a}号机继续跟踪目标编号3", "", {"skill": "person_follow", "args": {"target_id": 3}, "ids": [a]}),
            ])
            return neg_text + pos_text, [pos_step]
        a, b = rng.sample([1, 2, 3], 2)
        h = rng.choice([5, 8, 10])
        text = f"{a}号机起飞{h}米，{b}号机开启人员识别"
        return text, [
            {"action": "takeoff", "ids": [a], "params": {"target_height_m": h}},
            {"skill": "person_detect", "args": {"enabled": True}, "ids": [b]},
        ]

    # negative / unsupported / chitchat -> empty steps
    negatives = [
        "你好", "早上好", "你是谁", "今天天气怎么样", "帮我写一首诗", "现在电量多少",
        "拍一张照片", "让1号机拍照", "让2号机拍三张照片", "录像5秒", "让2号机开始录像",
        "1号机录制10秒视频", "云台下俯45度", "云台上仰30度", "云台回中", "向下偏四十五度",
        "向上仰30度", "飞到东经118度北纬32度", "飞往北纬31.2度东经121.5度",
        "不要起飞", "别返航", "不要降落", "无需准备", "不用升高", "别开启人员识别",
        "不要让1号机准备", "不要跟踪任何人", "禁止返航", "已经起飞了", "1号机已经降落了",
        "2号机已经在空中了", "可以起飞吗？", "现在能返航吗？", "需要降落吗",
        "让4号机起飞", "让5号机开启识别", "让4号机返航", "我说的是起飞", "什么是编队",
        "在空中吗", "帮我检查一下系统", "谢谢", "再见", "查看当前状态", "读取高度",
        "帮我打开摄像头", "切换到广角镜头", "变焦到5倍", "飞到A点", "去检查货架标签",
        "帮我找箱子", "搜一个纸箱", "去看看停车场", "执行任务", "开始工作",
        "向右看", "低头看地面", "保持当前高度", "飞慢一点", "加快速度",
    ]
    if v11:
        negatives.extend([
            "下午好", "晚上好", "嗨", "哈喽", "收到", "辛苦了", "你叫什么名字", "能帮我做什么",
            "电池还剩多少", "现在飞得多高", "当前经纬度是多少", "信号强不强", "GPS颗数多少",
            "1号机现在在哪里", "2号机在线吗", "3号机电量够吗", "三机都连上了吗", "有没有检测到人",
            "让3号机拍照", "拍两张照片", "停一下录像", "结束录制", "开始录音", "打开补光灯",
            "打开喊话器", "切换红外画面", "切换变焦镜头", "放大三倍", "缩小到一倍", "变焦到10倍",
            "对焦一下", "云台向左转30度", "云台向右看", "云台复位", "镜头抬高一点", "镜头往下压",
            "飞到北纬39.9度东经116.4度", "飞往坐标118.7,32.0", "导航到学校门口", "飞去操场",
            "去巡检一号楼", "去看看南门", "飞到B区仓库", "检查一下屋顶", "去北边那栋楼看看",
            "帮我找一辆红色轿车", "搜一下卡车", "识别汽车", "找一个背包", "寻找无人机",
            "让1号机不要起飞", "让2号机别降落", "让3号机不要返航", "不要让三机起飞",
            "先别升高", "不要出发", "别组成编队", "不用伴飞", "禁止起飞", "禁止降落",
            "先不要开启识别", "不要关闭识别", "别往北飞", "不要向右转", "别悬停",
            "别执行预设准备", "不要回到原点", "不用切到竖队形", "别解散编队", "不要停止",
            "刚刚已经返航了", "3号机已经准备好", "三机早就出发了", "刚才已经降落",
            "起飞了吗", "降落了吗", "准备好没", "需要准备吗", "该出发了吗", "能开始跟踪吗",
            "编队怎么用", "伴飞是什么意思", "有哪些技能", "支持拍照吗", "怎么设置航向",
            "让4号机降落", "让5号机向前飞5米", "让6号机悬停", "4号机执行预设出发",
            "执行预设出发", "出发", "定向侦察", "向哪边找人", "跟踪目标", "飞远一点",
            "飞高一点", "再低一点", "往旁边挪一点", "停在那边", "算了", "没事", "取消刚才的想法",
            "打开地图", "保存日志", "重启飞控", "校准罗盘", "切换手动模式", "一键起降",
            "帮我拍个全景", "环绕这栋楼飞一圈", "画一个圆", "沿航线飞行", "执行测绘任务",
            "1号机去A点拍照", "2号机去B点录像", "飞去仓库数箱子", "识别红衣行人", "看看画面里有什么",
            "把画面放大", "调低亮度", "声音大一点", "别说话", "等会儿再说", "我想问个问题",
            "什么是定向侦察", "如何切换编队", "1号机现在什么状态", "2号机云台角度是多少",
            "3号机航向多少度", "今天风大吗", "适合飞行吗", "限高多少米", "最大速度多少",
            "不要去停车场", "别去南门", "不用看箱子", "不要拍照", "别录像",
        ])
    if v12:
        negatives.extend([
            "把1号机云台向下转30度", "把3号机云台向上抬20度", "让2号机云台向下看45度",
            "云台朝下转30度", "让1号机镜头向下转15度", "把2号机相机向上抬30度",
            "让4号机降落", "让5号机返航", "让6号机向右飞5米", "让4号机和5号机起飞",
            "0号机起飞", "10号机悬停", "给2号机拍一张照片", "给3号机录十秒视频",
            "2号机现在电量是多少", "3号机现在什么状态", "1号机现在飞多高",
        ])
    return rng.choice(negatives), []


def build_records(count_map, seed, system_prompt, v11=False, v12=False, exclude_texts=None):
    rng = random.Random(seed)
    seen_texts = set(exclude_texts or ())
    records = []
    for cat, target in count_map.items():
        attempts = 0
        got = 0
        while got < target and attempts < target * 50:
            attempts += 1
            text, steps = sample_one(cat, rng, v11=v11, v12=v12)
            if text in seen_texts:
                continue
            try:
                checked = validate_steps({"steps": steps})
                validate_intent(text, checked)
            except Exception:
                continue
            seen_texts.add(text)
            assistant = json.dumps({"steps": checked}, ensure_ascii=False, separators=(",", ":"))
            prompt = (
                f"<|im_start|>system\n{system_prompt}<|im_end|>\n"
                f"<|im_start|>user\n{text}<|im_end|>\n"
                f"<|im_start|>assistant\n<think>\n\n</think>\n\n"
            )
            records.append({
                "category": cat,
                "text": text,
                "steps": checked,
                "prompt": prompt,
                "completion": assistant + "<|im_end|>\n",
            })
            got += 1
        if got < target:
            print(f"WARN category={cat}: generated {got}/{target}", file=sys.stderr)
    rng.shuffle(records)
    return records


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--system-prompt-file", type=Path, default=None)
    parser.add_argument("--scale", type=int, default=1, help="Multiply category counts")
    parser.add_argument("--v11", action="store_true", help="Use v11 clean labels, expanded negatives, and boosted weak categories")
    parser.add_argument("--v12", action="store_true", help="Build v12 incremental replay dataset targeting visual_stop, 前后编队, colloquial ID follow, formation+stop, and hard negatives (no unnamed positives)")
    parser.add_argument("--exclude-meta", type=Path, action="append", default=[], help="Exclude texts in these *_meta.jsonl files")
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    system_prompt = args.system_prompt_file.read_text(encoding="utf-8").strip() if args.system_prompt_file else execution_prompt()

    if args.v12:
        counts = {
            "person_detect": 30,
            "person_follow": 70,
            "directional_recon": 45,
            "visual_stop": 130,
            "flight_prepare": 25,
            "flight_ascend": 30,
            "flight_depart": 35,
            "formation_front": 30,
            "formation_vertical": 30,
            "formation_origin": 25,
            "flight_stop": 35,
            "formation": 115,
            "escort": 55,
            "takeoff": 25,
            "relative_move": 50,
            "rotate": 35,
            "hover_wait": 25,
            "land_rth": 25,
            "multi_step": 130,
            "negative": 85,
        }
    elif args.v11:
        counts = {
            "person_detect": 80,
            "person_follow": 90,
            "directional_recon": 150,
            "visual_stop": 60,
            "flight_prepare": 60,
            "flight_ascend": 90,
            "flight_depart": 110,
            "formation_front": 60,
            "formation_vertical": 85,
            "formation_origin": 80,
            "flight_stop": 70,
            "formation": 160,
            "escort": 160,
            "takeoff": 70,
            "relative_move": 165,
            "rotate": 120,
            "hover_wait": 70,
            "land_rth": 70,
            "multi_step": 220,
            "negative": 170,
        }
    else:
        counts = {
            "person_detect": 60,
            "person_follow": 65,
            "directional_recon": 65,
            "visual_stop": 45,
            "flight_prepare": 45,
            "flight_ascend": 45,
            "flight_depart": 55,
            "formation_front": 40,
            "formation_vertical": 40,
            "formation_origin": 45,
            "flight_stop": 50,
            "formation": 95,
            "escort": 95,
            "takeoff": 55,
            "relative_move": 90,
            "rotate": 65,
            "hover_wait": 55,
            "land_rth": 50,
            "multi_step": 140,
            "negative": 55,
        }
    if args.scale > 1:
        counts = {k: v * args.scale for k, v in counts.items()}
    exclude_texts = set()
    for path in args.exclude_meta:
        for line in path.read_text(encoding="utf-8").splitlines():
            if line.strip():
                exclude_texts.add(json.loads(line)["text"])
    all_records = build_records(counts, args.seed, system_prompt, v11=args.v11, v12=args.v12, exclude_texts=exclude_texts)
    rng = random.Random(args.seed + 1)
    by_cat = {}
    for rec in all_records:
        by_cat.setdefault(rec["category"], []).append(rec)

    train, valid, test = [], [], []
    for cat, items in by_cat.items():
        rng.shuffle(items)
        n_test = max(2, len(items) // 10)
        n_valid = max(2, len(items) // 10)
        test.extend(items[:n_test])
        valid.extend(items[n_test:n_test + n_valid])
        train.extend(items[n_test + n_valid:])
    rng.shuffle(train)
    rng.shuffle(valid)
    rng.shuffle(test)

    for split_name, split in (("train", train), ("valid", valid), ("test", test)):
        path = args.out / f"{split_name}.jsonl"
        with path.open("w", encoding="utf-8") as f:
            for r in split:
                f.write(json.dumps({"prompt": r["prompt"], "completion": r["completion"]}, ensure_ascii=False) + "\n")
        meta_path = args.out / f"{split_name}_meta.jsonl"
        with meta_path.open("w", encoding="utf-8") as f:
            for r in split:
                f.write(json.dumps({"category": r["category"], "text": r["text"], "steps": r["steps"]}, ensure_ascii=False) + "\n")
    summary = {
        "train": len(train), "valid": len(valid), "test": len(test),
        "system_prompt_chars": len(system_prompt),
        "categories": {k: len(v) for k, v in sorted(by_cat.items())},
    }
    (args.out / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(summary, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
