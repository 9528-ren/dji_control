"""Capture synchronized Gazebo sensors using Ubuntu's Gazebo Python bindings."""
import argparse
from contextlib import contextmanager
import os
from pathlib import Path
import signal
import subprocess
from threading import Condition
import time
from uuid import uuid4

from gz.msgs10 import boolean_pb2, image_pb2, pose_pb2, world_control_pb2
from gz.transport13 import Node
import numpy as np

from .world import CASES, FPS, KINDS, positions, world


@contextmanager
def server(path):
    with path.with_suffix(".log").open("w") as log:
        proc = subprocess.Popen(["gz", "sim", "-s", "--headless-rendering", "-v", "3", str(path)],
                                stdout=log, stderr=subprocess.STDOUT, start_new_session=True)
        try:
            yield proc
        finally:
            if proc.poll() is None:
                os.killpg(proc.pid, signal.SIGINT)
                try:
                    proc.wait(timeout=5)
                except subprocess.TimeoutExpired:
                    os.killpg(proc.pid, signal.SIGKILL)
                    proc.wait()


def capture(directory, kind, case, frames, amodal):
    path=directory/("amodal.sdf" if amodal else "world.sdf")
    path.write_text(world(kind,case,amodal))
    os.environ["GZ_PARTITION"]="udta_"+uuid4().hex
    node=Node()
    condition=Condition()
    messages={}
    topics={"labels":"/indoor/labels/labels_map"}
    if not amodal:
        topics.update(rgb="/indoor/rgb",depth="/indoor/depth")

    def receiver(key):
        def handle(msg):
            stamp=msg.header.stamp.sec*10**9+msg.header.stamp.nsec
            with condition:
                messages.setdefault(stamp,{})[key]=msg
                condition.notify()
        return handle

    for key,topic in topics.items():
        node.subscribe(image_pb2.Image,topic,receiver(key))

    def request(name,msg,timeout=2000):
        ok, result=node.request("/world/indoor/"+name,msg,type(msg),boolean_pb2.Boolean,timeout)
        return ok and result.data

    output={k:[] for k in topics}
    stamps=[]
    with server(path) as proc:
        for _ in range(20):
            if proc.poll() is not None:
                raise RuntimeError(f"Gazebo exited. See {path.with_suffix('.log')}")
            if request("control",world_control_pb2.WorldControl(pause=True),500):
                break
        else:
            raise TimeoutError(f"Gazebo control unavailable. See {path.with_suffix('.log')}")
        for index in range(frames):
            for name,(x,y,z) in positions(kind,case,index).items():
                if name=="target" and case=="empty":
                    continue
                pose=pose_pb2.Pose(name=name)
                pose.position.x,pose.position.y,pose.position.z=x,y,z
                pose.orientation.w=1
                if not request("set_pose",pose):
                    raise RuntimeError(f"set_pose failed for {name}")
            control=world_control_pb2.WorldControl(pause=True,multi_step=1000//FPS)
            if not request("control",control):
                raise RuntimeError("Gazebo step failed")
            with condition:
                def ready():
                    return next((s for s,m in sorted(messages.items())
                                 if (not stamps or s>stamps[-1]) and m.keys()==topics.keys()),None)
                if not condition.wait_for(lambda:ready() is not None,timeout=12):
                    raise TimeoutError(f"No synchronized frame {index}. See {path.with_suffix('.log')}")
                stamp=ready()
                stamps.append(stamp)
                data=messages[stamp]
                for s in list(messages):
                    if s<=stamp:
                        del messages[s]
            for key,msg in data.items():
                dtype=np.dtype("<f4") if key=="depth" else np.uint8
                row=np.frombuffer(msg.data,dtype).reshape(msg.height,-1)
                channels=row.shape[1]//msg.width
                expected={"labels":3,"rgb":3,"depth":1}[key]
                if channels!=expected or row.shape[1]!=msg.width*expected:
                    raise ValueError(f"{key} format={msg.pixel_format_type}, step={msg.step}, shape={row.shape}")
                output[key].append(row.reshape(msg.height,msg.width,*([channels] if channels>1 else [])))
    for topic in topics.values():
        node.unsubscribe(topic)
    np.savez_compressed(directory/("amodal.npz" if amodal else "capture.npz"),
                        stamp_ns=stamps,**output)


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory",type=Path)
    parser.add_argument("--target",choices=KINDS,required=True)
    parser.add_argument("--case",choices=CASES,required=True)
    parser.add_argument("--frames",type=int,default=40)
    parser.add_argument("--amodal",action="store_true")
    args=parser.parse_args()
    capture(args.directory,args.target,args.case,args.frames,args.amodal)


if __name__=="__main__":
    main()
