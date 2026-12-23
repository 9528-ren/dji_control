"""Replay archived and current acquisition logic on public RGB videos at a fixed cadence."""

import argparse
from collections import Counter, defaultdict
import json
from pathlib import Path
from time import perf_counter
from types import SimpleNamespace

import cv2
import numpy as np

from deployment.rc_plus2.board import field_server as board
from scripts.field_engineering_eval import (
    BOARD_MODEL, BOARD_PERSON, FRED_DEVELOPMENT, FRED_HOLDOUT, TRAIN, WORK,
    read_jsonl, sha, write_json,
)
from scripts.field_p2_export import OnnxCpu
from scripts.public_joint_eval import Totals, load_module, predictions, source_canvas

ARCHIVE = TRAIN/"public_joint_20261208/baseline/deployed_field_server.py"
CADENCE = 12
SEQUENCES = {"development": ("8","138","230"), "holdout": ("12","114","223")}


def replay_rows(scope):
    manifest=FRED_DEVELOPMENT if scope=="development" else FRED_HOLDOUT
    groups=defaultdict(list)
    for row in read_jsonl(manifest):
        if row["sequence_id"] in SEQUENCES[scope]:
            groups[row["sequence_id"]].append(row)
    assert set(groups)==set(SEQUENCES[scope])
    for sid,items in groups.items():
        items.sort(key=lambda r:r["frame_index"])
        times=np.array([r["timestamp_s"] for r in items])
        targets=np.arange(times[0],times[-1]+.5/CADENCE,1/CADENCE)
        selected=np.abs(times[:,None]-targets).argmin(axis=0)
        assert len(selected)==len(set(selected))
        yield sid,[items[i] for i in selected]


def directed_roi(full, content):
    small=[item for item in full if item[0]=="uav" and min(item[1][2:])<=32]
    if not small:
        return None
    _,(x,y,w,h),_=max(small,key=lambda item:item[2])
    left,top,right,bottom=content
    cw,ch=round((right-left)*.5),round((bottom-top)*.5)
    a=round(max(left,min(right-cw,x+w/2-cw/2)))
    b=round(max(top,min(bottom-ch,y+h/2-ch/2)))
    return a,b,a+cw,b+ch


def replay(work, scope):
    cv2.setNumThreads(2)
    models=board.Detectors.__new__(board.Detectors)
    models.options=SimpleNamespace(uav_model=BOARD_MODEL)
    models.uav=OnnxCpu(BOARD_MODEL)
    models.person=OnnxCpu(BOARD_PERSON)
    legacy=load_module(ARCHIVE,"field_engineering_archive")
    stages=("full", "legacy_crop", "legacy_temporal", "legacy_motion",
            "rotating_crop", "rotating_confirmed", "directed_crop", "directed_confirmed")
    totals={stage:Totals() for stage in stages}
    losses=Counter()
    counts=Counter()
    times=defaultdict(list)
    sequences={}
    manifest=[]
    path=work/f"acquisition_{scope}.jsonl"
    partial=path.with_suffix(".partial")
    models.detect(np.zeros((960,1280,3),np.uint8))
    with partial.open("w") as output:
        for sid,rows in replay_rows(scope):
            old_search,motion=legacy.UavSearch(),legacy.UavMotionGate()
            rotate,focus=board.UavSearch(),board.UavSearch()
            per_stage={name:Totals() for name in stages}
            start=rows[0]["timestamp_s"]
            first_visible=None
            first_hit={}
            for index,row in enumerate(rows):
                image=cv2.imread(row["image"])
                if image is None:
                    raise FileNotFoundError(row["image"])
                frame,truth,content=source_canvas(image,row["boxes"])
                now=row["timestamp_s"]-start
                if truth and first_visible is None:
                    first_visible=now
                tick=perf_counter()
                full=models.detect(frame)
                full_ms=(perf_counter()-tick)*1000
                archived=[item for item in full if item[0]!="uav" or item[2]>=.25]
                old_roi=rotate_roi=focus_roi=None
                old_crop=rotate_crop=focus_crop=()
                if index%board.UAV_SCAN_INTERVAL==2:
                    scan=index//board.UAV_SCAN_INTERVAL
                    old_roi=legacy.center_roi(content,.65 if scan%2 else .50)
                    rotate_roi=board.uav_search_roi(content,scan)
                    directed=directed_roi(full,content) if scan%2 else None
                    focus_roi=directed or rotate_roi
                    counts["scan_frames"]+=1
                    counts["directed_scans"]+=int(directed is not None and focus_roi!=rotate_roi)
                    local={}
                    for roi in dict.fromkeys((old_roi,rotate_roi,focus_roi)):
                        tick=perf_counter()
                        local[roi]=models.detect(frame,"uav",roi)
                        times["unique_crop"].append((perf_counter()-tick)*1000)
                    old_crop=[item for item in local[old_roi] if item[2]>=.25]
                    rotate_crop,focus_crop=local[rotate_roi],local[focus_roi]
                old_merged=legacy.merge_uav_views(archived,old_crop)
                old_temporal=old_search.candidates(old_merged,now)
                old_final=motion.apply(frame,old_temporal,now)
                rotate_final=rotate.candidates(full,now,rotate_crop,rotate_roi)
                focus_final=focus.candidates(full,now,focus_crop,focus_roi)
                signals={"full":full, "legacy_crop":old_merged, "legacy_temporal":old_temporal,
                         "legacy_motion":old_final,"rotating_crop":board.merge_uav_views(full,rotate_crop),
                         "rotating_confirmed":rotate_final,"directed_crop":board.merge_uav_views(full,focus_crop),
                         "directed_confirmed":focus_final}
                scored={}
                for name,objects in signals.items():
                    boxes=predictions(objects)
                    hits,used=totals[name].add(truth,boxes,640,content)
                    per_stage[name].add(truth,boxes,640,content)
                    if hits and name not in first_hit:
                        first_hit[name]=now
                    scored[name]=dict(boxes=boxes,hits=sorted(hits),unmatched=len(boxes)-len(used))
                for before,after in (("legacy_temporal","legacy_motion"),("rotating_crop","rotating_confirmed"),
                                     ("directed_crop","directed_confirmed")):
                    losses[after]+=len(set(scored[before]["hits"])-set(scored[after]["hits"]))
                record=dict(id=row["id"],sequence=sid,image=row["image"],timestamp_s=row["timestamp_s"],
                            truth=row["boxes"],truth_1280x960=truth,content_box=content)
                output.write(json.dumps({**record,"rois":[old_roi,rotate_roi,focus_roi],"stages":scored,
                                         "full_cpu_ms":full_ms})+"\n")
                manifest.append(record)
                times["full"].append(full_ms)
            sequences[sid]=dict(frames=len(rows),duration_s=rows[-1]["timestamp_s"]-start+1/CADENCE,
                first_visible_s=first_visible,first_hit_s=first_hit,
                stages={name:dict(tp=s.tp,fp=s.fp,fn=s.gt-s.tp) for name,s in per_stage.items()})
            print("PUBLIC_REPLAY",scope,sid,len(rows),sequences[sid]["stages"],flush=True)
    partial.replace(path)
    write_json(work/f"acquisition_{scope}_manifest.json",manifest)
    write_json(work/f"acquisition_{scope}.json",dict(
        scope=scope,nominal_fps=CADENCE,frames=len(manifest),match_iou=.5,sequences=sequences,
        assets={str(p):sha(p) for p in (BOARD_MODEL,BOARD_PERSON,ARCHIVE,Path(board.__file__))},
        stages={name:{**total.result(),"fn":total.gt-total.tp} for name,total in totals.items()},
        truth_lost_at_confirmation=dict(losses),scans=counts,
        desktop_onnx_cpu_timing={name:dict(median_ms=float(np.median(values)),p95_ms=float(np.percentile(values,95)))
                                 for name,values in times.items()},
        notes="Actual archive temporal and motion gating compared with the source-tree two-view gate. "
              "The directed schedule only replaces some crop positions and uses the same gate. "
              "No target lock, tracker initialization, control commands, or live capture. "
              "Timestamp cadence is nominal; laptop ONNX CPU timings are separate from Manifold 3."))
    models.uav.close()
    models.person.close()


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work",type=Path,default=WORK)
    parser.add_argument("--scope",choices=tuple(SEQUENCES),required=True)
    args=parser.parse_args()
    replay(args.work,args.scope)
