"""Closed-loop, geometric RGB/point-mass simulator, NOT DJI/PX4 SITL.

Truth is confined to renderer and metrics. Trackers receive RGB plus a first-frame
annotation (standard SOT protocol); controller receives noisy broadcasts and boxes.
Fixed 10 Hz lockstep: measured inference speed is reported separately, not hidden.
"""
import argparse
import csv
import json
import math
import platform
import time
from pathlib import Path

import cv2
import numpy as np

ROOT = Path(__file__).resolve().parents[1]
W, H, DT = 640, 360, .1
FOCAL = W / (2 * math.tan(math.radians(70) / 2))

def iou(a, b):
    if a is None or b is None:
        return 0.0
    a, b = np.asarray(a), np.asarray(b)
    inter = np.maximum(0, np.minimum(a[:2]+a[2:], b[:2]+b[2:]) - np.maximum(a[:2], b[:2]))
    area = float(np.prod(inter))
    return area / max(1e-9, np.prod(a[2:]) + np.prod(b[2:]) - area)

def leader(t, scenario):
    if scenario == 'straight':
        return np.array([4*t, 0., 30.]), np.array([4., 0., 0.])
    return (np.array([4*t, 5*math.sin(.42*t), 30+1.2*math.sin(.3*t)]),
            np.array([4., 2.1*math.cos(.42*t), .36*math.cos(.3*t)]))

def project(rel):
    if rel[0] < 1:
        return None
    return np.array([W/2+FOCAL*rel[1]/rel[0], H/2-FOCAL*rel[2]/rel[0]])

def render(target, ego, t, scenario, seed, rotation=None):
    # Camera optical axis is world +X, right +Y, up +Z. No privileged target aiming.
    frame = np.zeros((H, W, 3), np.uint8)
    for y in range(H):
        frame[y] = (min(245, 175+y//5), min(245, 145+y//5), min(245, 115+y//5))
    cv2.rectangle(frame, (0, 300), (W, H), (83, 104, 92), -1)
    for k in range(7):
        cx = int((k*121 + seed*31 - ego[1]*8) % (W+150) - 75)
        cy = 40+(k*31)%130
        cv2.ellipse(frame, (cx, cy), (45+k*3, 9), 0, 0, 360, (211,207,196), -1)
    def relative(pos):
        return pos-ego if rotation is None else rotation @ (pos-ego)
    def drone(pos, scale=1.):
        rel = relative(pos)
        uv = project(rel)
        if uv is None:
            return None
        bw = FOCAL*1.2*scale/rel[0]
        bh = bw*.42
        bbox = [float(uv[0]-bw/2), float(uv[1]-bh/2), float(bw), float(bh)]
        if not (0 <= uv[0] < W and 0 <= uv[1] < H):
            return None
        x,y = map(int,uv)
        r = max(1,int(bw*.12))
        span = max(2,int(bw*.36))
        rise = max(1,int(bh*.23))
        col = (38,40,42)
        cv2.line(frame,(x-span,y-rise),(x+span,y+rise),col,2)
        cv2.line(frame,(x-span,y+rise),(x+span,y-rise),col,2)
        for sx in [-1,1]:
            for sy in [-1,1]:
                cv2.ellipse(frame,(x+sx*span,y+sy*rise),(r,max(1,r//3)),0,0,360,col,-1)
        cv2.rectangle(frame,(x-max(1,r//2),y-rise),(x+max(1,r//2),y+rise),col,-1)
        return bbox
    hidden = scenario == 'occlusion' and 5 <= t < 6.5
    # Save target geometry for evaluation even when not drawn, never to controller.
    rel=relative(target); uv=project(rel)
    gt=None if uv is None else [uv[0]-FOCAL*.6/rel[0],uv[1]-FOCAL*.252/rel[0],FOCAL*1.2/rel[0],FOCAL*.504/rel[0]]
    if not hidden:
        drone(target)
    distractor = None
    if scenario == 'distractor':
        distractor = drone(target+np.array([1., 4*math.cos(.55*t), .8]))
    if scenario == 'blur':
        frame = cv2.GaussianBlur(frame,(5,5),1.4)
    # Actual RGB pixels go through pretrained neural network, not simulated boxes.
    return frame, gt, not hidden and gt is not None and 0 <= gt[0]+gt[2]/2 < W and 0 <= gt[1]+gt[3]/2 < H, distractor

def normcap(v, limit):
    return v * min(1., limit/max(1e-9, np.linalg.norm(v)))

def run(args):
    import torch
    from model_adapter import create_tracker
    rng=np.random.default_rng(args.seed)
    torch.manual_seed(args.seed)
    cv2.setNumThreads(1)
    n=args.followers
    target,vel=leader(0,args.scenario)
    offsets=np.array([[-args.distance,(j-(n-1)/2)*8.,0.] for j in range(n)])
    positions=target+offsets
    velocities=np.tile(vel,(n,1))
    estimates=np.tile(target,(n,1))
    v_est=np.tile(vel,(n,1))
    trackers=[]
    for j in range(n):
        if args.model=='broadcast':
            trackers.append(None)
        else:
            tracker=create_tracker(args.model)
            frame,gt,_,_=render(target,positions[j],0,args.scenario,args.seed)
            tracker.initialize(cv2.cvtColor(frame,cv2.COLOR_BGR2RGB),{'init_bbox':list(gt)})
            trackers.append(tracker)
    out=ROOT/'results'/args.run_id
    out.mkdir(parents=True,exist_ok=True)
    writer=None
    if args.video:
        writer=cv2.VideoWriter(str(out/'preview.mp4'),cv2.VideoWriter_fourcc(*'mp4v'),10,(1280,720))
        if not writer.isOpened():raise RuntimeError('Video writer failed')
    rows=[]; last_boxes=[None]*n
    bias=rng.normal(0,.8,(n,3))
    # Shared state packet has 200 ms timestamped delay. Velocity extrapolates it.
    for step in range(int(args.seconds/DT)):
        t=step*DT
        target,vel=leader(t,args.scenario)
        frames=[]; accelerations=np.zeros_like(velocities)
        for j in range(n):
            estimates[j]+=v_est[j]*DT
            dropout=args.scenario=='comm_loss' and 5<=t<9
            if not dropout and rng.random()>.05:
                past,pv=leader(max(0,t-.2),args.scenario)
                measurement=past+pv*min(t,.2)+bias[j]+rng.normal(0,.35,3)
                estimates[j]=.55*estimates[j]+.45*measurement
                v_est[j]=.7*v_est[j]+.3*(pv+rng.normal(0,.05,3))
            frame,gt,visible,other=render(target,positions[j],t,args.scenario,args.seed)
            pred=None;latency=0.; accepted=False
            if trackers[j] is not None:
                torch.cuda.synchronize(); start=time.perf_counter()
                pred=trackers[j].track(cv2.cvtColor(frame,cv2.COLOR_BGR2RGB))['target_bbox']
                torch.cuda.synchronize();latency=(time.perf_counter()-start)*1000
                last_boxes[j]=pred
                if np.all(np.isfinite(pred)) and min(pred[2:])>0:
                    uv=np.array([pred[0]+pred[2]/2,pred[1]+pred[3]/2])
                    prior=project(estimates[j]-positions[j])
                    # Gate uses broadcast estimate, never target truth or visibility.
                    accepted=prior is not None and np.linalg.norm(uv-prior)<60
                    if accepted:
                        depth=max(2.,estimates[j,0]-positions[j,0])
                        lateral=np.array([(uv[0]-W/2)*depth/FOCAL,-(uv[1]-H/2)*depth/FOCAL])
                        estimates[j,1:]=.35*estimates[j,1:]+.65*(positions[j,1:]+lateral)
            desired=estimates[j]+offsets[j]
            command=normcap(v_est[j]+.9*(desired-positions[j]),8.)
            accel=normcap((command-velocities[j])/.45,3.)
            # Evaluate at the image timestamp, before integrating to next timestep.
            err=float(np.linalg.norm(positions[j]-(target+offsets[j])))
            overlap=iou(pred,gt) if visible else None
            rows.append(dict(t=t,follower=j,visible=int(visible),iou=overlap,
                error_m=err,latency_ms=latency,accepted=int(accepted),
                target_switch=int(pred is not None and other is not None and iou(pred,other)>.3 and iou(pred,other)>iou(pred,gt)),
                clearance_m=float(min(np.linalg.norm(positions[j]-target),*(np.linalg.norm(positions[j]-positions[k]) for k in range(n) if k!=j))),
                x=float(positions[j,0]),y=float(positions[j,1]),z=float(positions[j,2]),
                leader_x=float(target[0]),leader_y=float(target[1]),leader_z=float(target[2])))
            if args.video:
                if gt is not None and visible:
                    x,y,w,h=map(int,gt);cv2.rectangle(frame,(x,y),(x+w,y+h),(40,220,40),1)
                if pred is not None:
                    x,y,w,h=map(int,pred);cv2.rectangle(frame,(x,y),(x+w,y+h),(0,170,255),1)
                cv2.putText(frame,f'Follower {j+1}  error {err:.2f}m  {latency:.1f}ms',(15,25),0,.6,(250,250,250),1)
                frames.append(frame)
            accelerations[j]=accel
        velocities+=accelerations*DT
        positions+=velocities*DT
        if writer:
            panel=np.zeros((720,1280,3),np.uint8)
            for j,f in enumerate(frames):panel[(j//2)*360:(j//2+1)*360,(j%2)*640:(j%2+1)*640]=f
            x0,y0=655,395
            for k,s in enumerate([f'{args.model} | {args.scenario}',f't={t:.1f}s  seed={args.seed}',
                'GEOMETRIC RGB SIMULATION', 'NOT DJI / PX4 SITL', 'Green: truth (metrics only)',
                'Orange: real model prediction', 'First frame: annotated initialization', 'Shared noisy state + visual bearing']):
                cv2.putText(panel,s,(x0,y0+k*34),0,.65,(230,230,230),1)
            writer.write(panel)
    if writer:writer.release()
    with (out/'frames.csv').open('w') as f:
        w=csv.DictWriter(f,fieldnames=list(rows[0]));w.writeheader();w.writerows(rows)
    warm=[r for r in rows if r['t']>=2]
    vis=[r for r in warm if r['visible']]
    lat=[r['latency_ms'] for r in warm] if args.model!='broadcast' else []
    maxgap=0
    for j in range(n):
        gap=0
        for r in warm:
            if r['follower']!=j:continue
            # Absence is counted as unavailable vision, not an incorrect visible box.
            gap=gap+DT if not r['visible'] or r['iou'] is None or r['iou']<.3 else 0
            maxgap=max(maxgap,gap)
    compliant=np.mean([r['error_m']<=3 for r in warm])
    clearance=min(r['clearance_m'] for r in warm)
    summary=dict(model=args.model,scenario=args.scenario,seed=args.seed,followers=n,
        seconds=args.seconds,distance=args.distance,run_id=args.run_id,
        visible_iou_mean=float(np.mean([r['iou'] for r in vis])) if vis and lat else None,
        visible_success_iou50=float(np.mean([r['iou']>=.5 for r in vis])) if vis and lat else None,
        unavailable_max_s=maxgap if lat else None,
        formation_rmse_m=float(np.sqrt(np.mean([r['error_m']**2 for r in warm]))),
        formation_p95_m=float(np.percentile([r['error_m'] for r in warm],95)),
        within3m_ratio=float(compliant),clearance_min_m=clearance,
        # Trial success is joint formation compliance and minimum inter-vehicle separation.
        follow_success=bool(compliant>=.95 and clearance>=4),
        latency_median_ms=float(np.median(lat)) if lat else None,
        latency_p95_ms=float(np.percentile(lat,95)) if lat else None,
        single_stream_fps=1000/float(np.mean(lat)) if lat else None,
        over100ms_ratio=float(np.mean(np.array(lat)>100)) if lat else None,
        switch_frame_ratio=float(np.mean([r['target_switch'] for r in warm])) if lat else None,
        device=torch.cuda.get_device_name() if torch.cuda.is_available() else 'CPU',
        torch=torch.__version__,python=platform.python_version(),
        evidence='geometric RGB synthetic / point mass / lockstep 10 Hz / annotated first frame')
    (out/'summary.json').write_text(json.dumps(summary,indent=2))
    print(json.dumps(summary),flush=True)

if __name__=='__main__':
    p=argparse.ArgumentParser()
    p.add_argument('--model',choices=['LETrack','SGLATrack','AVTrack','broadcast'],required=True)
    p.add_argument('--scenario',choices=['straight','turn','occlusion','comm_loss','distractor','blur'],default='turn')
    p.add_argument('--seed',type=int,default=0)
    p.add_argument('--followers',type=int,choices=[2,3],default=3)
    p.add_argument('--distance',type=float,default=20)
    p.add_argument('--seconds',type=float,default=15)
    p.add_argument('--run-id',required=True)
    p.add_argument('--video',action='store_true')
    args=p.parse_args()
    if args.seconds<=2: p.error('--seconds must exceed 2 for warmup exclusion')
    run(args)
