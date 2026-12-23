"""RGB-D association, persistent occupancy evidence and local flight guidance."""
from collections import deque
from heapq import heappop, heappush
import math

import numpy as np
from scipy import ndimage
from scipy.spatial.transform import Rotation

from .closed_world import ALTITUDE, CAMERA_OFFSET, CAMERA_PITCH, FOV
from .world import HEIGHT, WIDTH

FOCAL = WIDTH / (2 * math.tan(FOV / 2))
CELL = .125
ORIGIN = np.array([-1., -4.75])
GRID_SIZE = (144, 76)
FOLLOW = 1.9
INFLATE = .77
SPEED = .79


def point_image(depth, xyz, attitude):
    v, u = np.indices(depth.shape, dtype=np.float32)
    local = np.stack((np.ones_like(u), ((WIDTH-1)/2-u)/FOCAL,
                      ((HEIGHT-1)/2-v)/FOCAL),axis=-1)
    camera = Rotation.from_euler("y",CAMERA_PITCH).as_matrix()
    with np.errstate(invalid="ignore"):
        return (local * depth[...,None]) @ (attitude @ camera).T + xyz + attitude[:,0]*CAMERA_OFFSET


def identify(rgb, depth, points, kind, prior):
    # Dark chassis and leg/rotor cues provide candidate regions. Metric size,
    # height, depth spread and temporal continuity reject static room surfaces.
    valid = np.isfinite(depth) & (depth > .55) & (depth < 8.)
    light = np.max(rgb, axis=2)
    dark_limit = min(150., np.percentile(light, 75)*.78)
    candidates = (light < dark_limit) & valid
    if kind=="mannequin":
        red,green,blue=np.moveaxis(rgb.astype(np.int16),-1,0)
        candidates = valid & (blue-red>11)&(green-red>4)
        candidates=ndimage.binary_closing(candidates,structure=np.ones((5,3),bool))
    elif kind=="drone":
        background=ndimage.maximum_filter(np.where(valid,depth,18.),size=(11,15))
        candidates&=(background-depth)>.48
        candidates = ndimage.binary_closing(candidates, structure=np.ones((3,11),bool))
        candidates = ndimage.binary_dilation(candidates, iterations=1)&valid
    else:
        candidates = ndimage.binary_closing(candidates, iterations=2)
    labels,_ = ndimage.label(candidates)
    ranked = []
    w_range,h_range,z_range={
        "drone":((.16,1.12),(.055,.42),(.92,2.05)),
        "cart":((.22,1.05),(.13,.80),(.12,.78)),
        "mannequin":((.14,.78),(.23,1.20),(.69,1.66)),
    }[kind]
    for i, window in enumerate(ndimage.find_objects(labels),1):
        if window is None:
            continue
        sy,sx=window
        y,x=np.nonzero((labels[window]==i)&valid[window])
        if len(x)<17:
            continue
        d=depth[y+sy.start,x+sx.start]
        segments=[np.arange(len(d))]
        if kind=="drone" and np.ptp(d)>.8:
            # Overlapping optical-depth bands separate the foreground from
            # background pixels when their silhouettes touch in the image.
            segments=[np.flatnonzero((d>=edge)&(d<edge+.65))
                      for edge in np.arange(float(d.min()),float(d.max()),.30)]
        for group in segments:
            if len(group)<17:
                continue
            xx,yy=x[group]+sx.start,y[group]+sy.start
            cloud=points[yy,xx]
            center=np.median(cloud,axis=0)
            if np.ptp(cloud[:,0])>.85 or np.ptp(d[group])>.8:
                continue
            width_px,height_px=int(np.ptp(xx)+1),int(np.ptp(yy)+1)
            scale=np.median(d[group])/FOCAL
            width,height=width_px*scale,height_px*scale
            if not (w_range[0]<=width<=w_range[1] and h_range[0]<=height<=h_range[1]
                    and z_range[0]<=center[2]<=z_range[1]):
                continue
            delta=np.linalg.norm(center[:2]-prior[:2]) if prior is not None else 0
            if delta>.75:
                continue
            ranked.append((len(group)/(1+3*delta),center,
                           (int(xx.min()),int(yy.min()),width_px,height_px)))
    if ranked:
        _,center,box=max(ranked,key=lambda item:item[0])
        return center,box
    if prior is None:
        return None,None
    rgba=rgb.astype(np.int16)
    neutral=rgba[:,:,0] <= rgba[:,:,2]+15
    local=np.linalg.norm(points[:,:,:2]-prior[:2],axis=2)<.59
    dz=np.abs(points[:,:,2]-prior[2])
    height=.23 if kind!="mannequin" else .58
    foreground=valid & neutral & local & (dz<height) & (light < np.percentile(light,75)*.95)
    y,x=np.nonzero(foreground)
    if len(x)<16:
        return None,None
    cloud=points[foreground]
    if np.ptp(cloud[:,0])>.92 or np.ptp(cloud[:,1])>1.10:
        return None,None
    center=np.median(cloud,axis=0)
    return center,(int(x.min()),int(y.min()),int(np.ptp(x)+1),int(np.ptp(y)+1))


def grid(point):
    return tuple(np.floor((np.asarray(point)-ORIGIN)/CELL).astype(int))


def center(index):
    return ORIGIN + (np.asarray(index)+.5)*CELL


def in_grid(index):
    return 0 <= index[0] < GRID_SIZE[0] and 0 <= index[1] < GRID_SIZE[1]


def line_clear(array, start, end):
    indices=(grid(start+a*(end-start)) for a in np.linspace(0,1,34))
    return all(in_grid(i) and not array[i] for i in indices)


def astar(blocked, start, goal):
    if not in_grid(start) or not in_grid(goal):
        return []
    if blocked[start]:
        blocked=blocked.copy()
        blocked[start]=False
    if blocked[goal]:
        nearby=[(goal[0]+i,goal[1]+j) for i in range(-7,8) for j in range(-7,8)]
        options=[p for p in nearby if in_grid(p) and not blocked[p]]
        if not options:
            return []
        goal=min(options,key=lambda p:math.dist(p,goal))
    queue=[(math.dist(start,goal),0.,start)]
    seen={start:0.}
    parent={}
    while queue:
        _,cost,node=heappop(queue)
        if cost != seen[node]:
            continue
        if node==goal:
            path=[node]
            while path[-1]!=start:
                path.append(parent[path[-1]])
            return path[::-1]
        for dx,dy in ((1,0),(-1,0),(0,1),(0,-1),(1,1),(1,-1),(-1,1),(-1,-1)):
            x,y=node
            nxt=(x+dx,y+dy)
            if not in_grid(nxt) or blocked[nxt]:
                continue
            if dx and dy and (blocked[x+dx,y] or blocked[x,y+dy]):
                continue
            new=cost+math.hypot(dx,dy)
            if new<seen.get(nxt,math.inf):
                seen[nxt]=new
                parent[nxt]=node
                heappush(queue,(new+math.dist(nxt,goal),new,nxt))
    return []


class Guidance:
    def __init__(self):
        self.evidence = np.zeros(GRID_SIZE, np.uint8)
        self.history = deque(maxlen=3)
        self.target=None
        self.last_seen=-math.inf
        self.motion=np.zeros(3)

    def update(self, rgb, depth, xyz, attitude, t, kind):
        points=point_image(depth,xyz,attitude)
        age=t-self.last_seen
        prior=self.target+self.motion*min(age,.8) if age<1.1 else None
        proposal, box=identify(rgb,depth,points,kind,prior)
        if proposal is not None:
            if t-self.last_seen>.4:
                self.history.clear()
            if self.history and .06<=age<=.5:
                measured=np.clip((proposal-self.history[-1])/age,-.75,.75)
                self.motion=.85*self.motion+.15*measured
            else:
                self.motion.fill(0.)
            self.history.append(proposal)
            self.target=np.mean(self.history,axis=0)
            self.last_seen=t
        d=depth[::2,::2]
        p=points[::2,::2]
        mask=np.isfinite(d)&(d>.15)&(d<8)&(p[:,:,2]>ALTITUDE-.47)&(p[:,:,2]<ALTITUDE+.55)
        # Remove only points geometrically close to an actually observed target.
        if proposal is not None:
            mask &= np.linalg.norm(p[:,:,:2]-proposal[:2],axis=2)>.52
        samples=p[mask]
        indices=np.floor((samples[:,:2]-ORIGIN)/CELL).astype(int)
        keep=np.all((indices>=0)&(indices<GRID_SIZE),axis=1)
        if keep.any():
            x,y=indices[keep].T
            low=np.full(GRID_SIZE,np.inf)
            high=np.full(GRID_SIZE,-np.inf)
            np.minimum.at(low,(x,y),samples[keep,2])
            np.maximum.at(high,(x,y),samples[keep,2])
            # Plan against vertically extended surfaces. Thin returns remain
            # in a separate near-field check, before sending any command.
            extended=high-low>.22
            self.evidence[extended]=np.minimum(self.evidence[extended]+1,4)
        occupied=self.evidence>=2
        blocked=(ndimage.distance_transform_edt(~occupied)*CELL < INFLATE
                 if occupied.any() else occupied.copy())
        velocity=np.zeros(3)
        velocity[2]=np.clip(.85*(ALTITUDE-xyz[2]),-.40,.40)
        if len(self.history)<2 or self.target is None:
            return velocity, 0., box, "SEARCH", None
        age=t-self.last_seen
        estimate=self.target[:2] + self.motion[:2]*min(age,1.)
        delta=estimate-xyz[:2]
        yaw=math.atan2(attitude[1,0],attitude[0,0])
        error=math.atan2(math.sin(math.atan2(delta[1],delta[0])-yaw),
                         math.cos(math.atan2(delta[1],delta[0])-yaw))
        yaw_speed=float(np.clip(1.25*error,-.55,.55))
        goal=estimate-np.array([FOLLOW,0.])
        state="FOLLOW"
        if age>.48:
            # Shift viewpoint only when depth actually shows a blocker on the
            # sightline, with a strict timeout and no forward pursuit on stale data.
            if age>2.5 or line_clear(occupied,xyz[:2],estimate):
                return velocity, yaw_speed if age<2.5 else 0., box, "SEARCH", None
            state="REACQUIRE"
            side=np.array([0.,1.])
            viewpoints=[xyz[:2]+sign*offset*side for offset in (.50,.85,1.20) for sign in (1,-1)]
            options=[p for p in viewpoints if line_clear(blocked,xyz[:2],p)
                     and line_clear(occupied,p,estimate)]
            if not options:
                return velocity, yaw_speed, box, "SEARCH", None
            goal=options[0]
        path=astar(blocked,grid(xyz[:2]),grid(goal))
        if len(path)<2:
            return velocity, yaw_speed, box, "HOLD", self.target
        look=center(path[min(len(path)-1,4)])
        offset=look-xyz[:2]
        velocity[:2]=offset * min(1.5,SPEED/max(.01,np.linalg.norm(offset)))
        direction=velocity[:2]/max(.01,np.linalg.norm(velocity[:2]))
        if samples.size:
            relative=samples[:,:2]-xyz[:2]
            forward=relative@direction
            lateral=np.abs(relative[:,0]*direction[1]-relative[:,1]*direction[0])
            if np.count_nonzero((forward>.2)&(forward<.74)&(lateral<.36))>=5:
                velocity[:2]=0.
                return velocity, yaw_speed, box, "BRAKE", self.target
        if state=="FOLLOW" and not line_clear(blocked,xyz[:2],goal):
            state="AVOID"
        return velocity, yaw_speed, box, state, self.target
