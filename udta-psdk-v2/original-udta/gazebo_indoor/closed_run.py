"""Run a Gazebo RGB-D closed-loop trial and record the independent scorer inputs."""
import argparse
from collections import deque
import json
import hashlib
import os
from pathlib import Path
from threading import Condition
from tempfile import TemporaryDirectory
from uuid import uuid4

import numpy as np
from scipy.spatial.transform import Rotation
from gz.transport13 import Node
from gz.msgs10 import (boolean_pb2, contacts_pb2, image_pb2, odometry_pb2,
                       twist_pb2, world_control_pb2)

from .capture import server
from .closed_world import FPS, scene_solids, target_pose, world
from .guidance import Guidance
from .vehicle import NAMESPACE, ODOMETRY_TOPIC, VELOCITY_TOPIC
from .world import KINDS, HEIGHT, WIDTH

CASES = ("normal","dim","turn","box","rail")


def stamp(msg):
    return msg.header.stamp.sec*10**9 + msg.header.stamp.nsec


def evaluate(rows, contacts):
    judged=[r for r in rows if r["time_s"]>=3.]
    minimum=min(r["clearance_m"] for r in rows)
    metrics=dict(
        contact_messages=contacts, minimum_static_clearance_m=minimum,
        minimum_target_distance_m=min(r["distance_m"] for r in rows),
        scored_frames=len(judged),
        follow_band_fraction=sum(1.3<=r["distance_m"]<=3.2 for r in judged)/len(judged),
        correct_observation_fraction=sum(r["correct_observation"] for r in judged)/len(judged),
        avoid_frames=sum(r["state"]=="AVOID" for r in rows),
        passes_pillar=max(r["vehicle"][0] for r in rows)>5.4,
    )
    metrics["passed"] = (contacts==0 and minimum>=.15 and metrics["passes_pillar"]
                         and metrics["avoid_frames"]>0 and metrics["follow_band_fraction"]>=.75
                         and metrics["correct_observation_fraction"]>=.75)
    return metrics


def clearance(xyz, solids):
    values=[]
    for position,size,_ in solids.values():
        separation=np.maximum(np.abs(xyz-np.array(position))-np.array(size)/2,0)
        # Use a conservative circumscribed sphere for the collision envelope.
        values.append(float(np.linalg.norm(separation)-.48))
    return min(values)


def trial(directory, kind, case, seconds, record_replay=False):
    path=directory/"world.sdf"
    path.write_text(world(kind,case))
    os.environ["GZ_PARTITION"]="udta_"+uuid4().hex
    root=str(Path(__file__).resolve().parents[1])
    os.environ["PYTHONPATH"] = os.pathsep.join(filter(None,(root,os.environ.get("PYTHONPATH"))))
    node=Node()
    condition=Condition()
    frames={}
    odometry=deque(maxlen=100)
    contacts=[]
    guidance=Guidance()
    solids=scene_solids(case)

    def sensor(key):
        def read(message):
            with condition:
                frames.setdefault(stamp(message),{})[key]=message.data
                condition.notify_all()
        return read

    def odom(message):
        with condition:
            odometry.append((stamp(message),message.pose))
            condition.notify_all()

    def contact(message):
        if message.contact:
            with condition:
                contacts.append(stamp(message))

    for key in ("rgb","depth"):
        node.subscribe(image_pb2.Image,f"/closed/{key}",sensor(key))
    node.subscribe(odometry_pb2.Odometry,ODOMETRY_TOPIC,odom)
    node.subscribe(contacts_pb2.Contacts,f"/{NAMESPACE}/contacts",contact)
    node.subscribe(contacts_pb2.Contacts,
                   f"/world/indoor/model/{NAMESPACE}/link/base_link/sensor/contact/contact",contact)
    pub=node.advertise(VELOCITY_TOPIC,twist_pb2.Twist)

    def request(name,msg,timeout=2000):
        ok,result=node.request("/world/indoor/"+name,msg,type(msg),boolean_pb2.Boolean,timeout)
        return ok and result.data

    rows, imagery, maps = [], [], []
    depth_frames, sensor_stamps, pose_stamps, positions, orientations, reference = [], [], [], [], [], []
    with server(path) as proc:
        for _ in range(25):
            if proc.poll() is not None:
                raise RuntimeError("Gazebo server exited")
            if request("control",world_control_pb2.WorldControl(pause=True),500) and pub.has_connections():
                break
        else:
            raise TimeoutError("Unable to connect to Gazebo")
        pub.publish(twist_pb2.Twist())
        if not request("control",world_control_pb2.WorldControl(pause=False),5000):
            raise RuntimeError("Unable to start simulation")
        prev=-1
        for i in range(round(seconds*FPS)+20):

            def ready():
                return next((s for s in sorted(frames) if s>prev and len(frames[s])==2
                             and odometry and odometry[-1][0]>=s-20_000_000),None)

            with condition:
                if not condition.wait_for(lambda:ready() is not None,timeout=10):
                    raise TimeoutError(f"Sensor pair or odometry missing at frame {i}")
                now=ready()
                sample=frames.pop(now)
                for old in list(frames):
                    if old<=now:
                        del frames[old]
                odom_stamp,pose=min(odometry,key=lambda item:abs(item[0]-now))
                if abs(odom_stamp-now)>20_000_000:
                    raise ValueError("Sensor/odometry offset exceeds 20 ms")
            prev=now
            t=now/1e9
            if t>=seconds:
                break
            actual=target_pose(kind,t,case)
            q=pose.orientation
            xyz=np.array((pose.position.x,pose.position.y,pose.position.z))
            orientation=(q.x,q.y,q.z,q.w)
            rotation=Rotation.from_quat(orientation).as_matrix()
            rgb=np.frombuffer(sample["rgb"],np.uint8).reshape(HEIGHT,WIDTH,3)
            depth=np.frombuffer(sample["depth"],"<f4").reshape(HEIGHT,WIDTH)
            vel,yaw,box,state,estimated=guidance.update(rgb,depth,xyz,rotation,t,kind)
            command=twist_pb2.Twist()
            command.linear.x,command.linear.y,command.linear.z=rotation.T@vel
            command.angular.z=yaw
            pub.publish(command)
            error=(float(np.linalg.norm(guidance.history[-1][:2]-np.array(actual[:2])))
                   if box is not None else None)
            rows.append(dict(time_s=t,vehicle=xyz.tolist(),target=actual,distance_m=float(np.linalg.norm(xyz[:2]-actual[:2])),
                             clearance_m=clearance(xyz,solids),correct_observation=error is not None and error<=.65,
                             observed_error_m=error,estimate=None if estimated is None else estimated.tolist(),
                             box=box,state=state,velocity=vel.tolist()))
            imagery.append(rgb)
            maps.append(guidance.evidence>=2)
            if record_replay:
                depth_frames.append(depth)
                sensor_stamps.append(now)
                pose_stamps.append(odom_stamp)
                positions.append(xyz)
                orientations.append(orientation)
                reference.append(dict(state=state, box=box, velocity_world_mps=vel.tolist(),
                                      yaw_rate_rad_s=yaw,
                                      observed_target_world_m=(guidance.history[-1].tolist()
                                                               if box is not None else None),
                                      tracked_target_world_xy_m=(None if estimated is None
                                                                 else estimated.tolist())))
            if i%30==0:
                print(f"{kind}/{case} {t:4.1f}s {state} xyz={xyz.round(2)} box={box}",flush=True)
    (directory/"trace.jsonl").write_text("".join(json.dumps(r)+"\n" for r in rows))
    np.savez_compressed(directory/"visual.npz",rgb=imagery,occupied=maps)
    metrics=evaluate(rows,len(contacts))
    source=Path(__file__).resolve().parent
    manifest=dict(target=kind,case=case,duration_s=seconds,frame_count=len(rows),
                  sha256={name:hashlib.sha256((source/name).read_bytes()).hexdigest()
                          for name in ("closed_world.py","closed_run.py","guidance.py","target_motion.py","vehicle.py")})
    if record_replay:
        np.savez_compressed(directory/"replay_inputs.npz", rgb=imagery, depth=depth_frames,
                            sensor_stamp_ns=sensor_stamps, pose_stamp_ns=pose_stamps,
                            position_world_m=positions, orientation_xyzw=orientations)
        (directory/"replay_reference.jsonl").write_text("".join(json.dumps(r)+"\n" for r in reference))
        manifest["replay_format_version"] = 1
    (directory/"manifest.json").write_text(json.dumps(manifest,indent=2)+"\n")
    (directory/"metrics.json").write_text(json.dumps(metrics,indent=2)+"\n")
    print(json.dumps(metrics),flush=True)


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out",type=Path,required=True)
    parser.add_argument("--target",choices=KINDS,required=True)
    parser.add_argument("--case",choices=CASES,default="normal")
    parser.add_argument("--seconds",type=float,default=20)
    parser.add_argument("--record-replay", action="store_true",
                        help="Save synchronized sensor inputs and the matching guidance outputs")
    args=parser.parse_args()
    if args.out.exists() or not 4<=args.seconds<=35:
        parser.error("Select a new output directory and a run length between 4 and 35 seconds")
    args.out.parent.mkdir(parents=True,exist_ok=True)
    with TemporaryDirectory(dir=args.out.parent,prefix=".trial-") as tmp:
        stage=Path(tmp).resolve()
        try:
            trial(stage,args.target,args.case,args.seconds,args.record_replay)
        except Exception:
            log=stage/"world.log"
            if log.is_file():
                print(log.read_text()[-4000:],flush=True)
            raise
        stage.rename(args.out)


if __name__=="__main__":
    main()
