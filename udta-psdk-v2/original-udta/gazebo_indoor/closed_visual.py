"""Render the synchronized RGB and overhead trajectory from one Gazebo trial."""
import argparse
import json
from pathlib import Path

import cv2
import numpy as np

from .closed_world import FPS, scene_solids
from .guidance import CELL, ORIGIN

COLORS = {"follower": (245,170,68), "target": (77,212,136), "avoid": (48,183,250)}


def text(img, value, xy, color=(235,239,246), size=.58):
    cv2.putText(img,value,xy,cv2.FONT_HERSHEY_SIMPLEX,size,color,1,cv2.LINE_AA)


def render(directory):
    rows=[json.loads(line) for line in (directory/"trace.jsonl").read_text().splitlines()]
    metric=json.loads((directory/"metrics.json").read_text())
    manifest=directory/"manifest.json"
    case=json.loads(manifest.read_text())["case"] if manifest.is_file() else "normal"
    solids=scene_solids(case)
    with np.load(directory/"visual.npz") as visual:
        images, maps=visual["rgb"],visual["occupied"]
    if len(rows)!=len(images) or len(rows)!=len(maps):
        raise ValueError("Frame counts differ")
    out=directory/"closed_loop.mp4"
    writer=cv2.VideoWriter(str(out),cv2.VideoWriter_fourcc(*"mp4v"),FPS,(1152,494))
    if not writer.isOpened():
        raise RuntimeError("Unable to open preview encoder")

    def pixel(world):
        return (607+round(44*world[0]),250-round(44*world[1]))

    past_vehicle,past_target=[],[]
    try:
        for row,rgb,occupied in zip(rows,images,maps):
            canvas=np.full((494,1152,3),(30,24,19),np.uint8)
            text(canvas,"ONBOARD RGB / TARGET OBSERVATION",(20,35))
            text(canvas,"OVERHEAD / SIMULATION REFERENCE AND OBSERVED MAP",(565,35))
            camera=cv2.cvtColor(rgb,cv2.COLOR_RGB2BGR)
            if row["box"] is not None:
                x,y,w,h=row["box"]
                cv2.rectangle(camera,(x,y),(x+w,y+h),COLORS["target"],2)
            canvas[56:353,20:548]=cv2.resize(camera,(528,297))
            for y in range(-4,5):
                cv2.line(canvas,pixel((-1,y)),pixel((12,y)),(52,42,34),1)
            for x in range(13):
                cv2.line(canvas,pixel((x,-4.1)),pixel((x,4.1)),(52,42,34),1)
            for idx in np.argwhere(occupied):
                pos=ORIGIN+(idx+.5)*CELL
                if -4.1<pos[1]<4.1 and -.9<pos[0]<12.3:
                    cv2.circle(canvas,pixel(pos),2,(83,105,139),-1)
            for name in ("pillar","crate","rail"):
                pos,size,_=solids[name]
                x,y=pos[:2]
                w,h=size[:2]
                a,b=pixel((x-w/2,y+h/2)),pixel((x+w/2,y-h/2))
                cv2.rectangle(canvas,a,b,(95,98,104),2)
                text(canvas,name,(a[0],a[1]-6),(178,182,190),.42)
            past_vehicle.append(pixel(row["vehicle"]))
            past_target.append(pixel(row["target"]))
            for trail,name in ((past_vehicle,"follower"),(past_target,"target")):
                cv2.polylines(canvas,[np.asarray(trail,np.int32)],False,COLORS[name],2,cv2.LINE_AA)
                cv2.circle(canvas,trail[-1],6,COLORS[name],-1,cv2.LINE_AA)
            if row["estimate"] is not None:
                cv2.circle(canvas,pixel(row["estimate"]),8,COLORS["target"],1)
            status=row["state"]
            text(canvas,f"{row['time_s']:05.1f}s    {status}",(20,392),COLORS["avoid"] if status=="AVOID" else (235,239,246),.8)
            text(canvas,f"Target distance {row['distance_m']:.2f} m   Static clearance {row['clearance_m']:.2f} m",(20,426))
            text(canvas,"Follower",(570,463),COLORS["follower"])
            text(canvas,"Target reference",(691,463),COLORS["target"])
            text(canvas,"Occupied depth cells",(881,463),(156,172,209))
            text(canvas,"TRIAL " + ("PASS" if metric["passed"] else "BELOW THRESHOLD"),(20,464),
                 COLORS["target"] if metric["passed"] else COLORS["avoid"])
            writer.write(canvas)
    finally:
        writer.release()
    print(out)


if __name__=="__main__":
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("directory",type=Path)
    render(cli.parse_args().directory)
