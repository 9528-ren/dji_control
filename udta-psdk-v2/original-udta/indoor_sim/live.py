"""Interactive synthetic RGB perception, rendered and inferred frame by frame."""
import time
import tkinter as tk
from tkinter import ttk

import cv2
from PIL import Image, ImageTk
import torch

from .fallback import Fallback
from .final_eval import predict, configure_delivery
from .temporal import ShortTrack
from .final_model import Segmenter, WEIGHTS
from .components import FILTER
from .imaging import apply_imaging
from .scene import IndoorScene


def main():
    torch.set_num_threads(2)
    model = Segmenter().eval()
    model.load_state_dict(torch.load(WEIGHTS,map_location="cpu",weights_only=True))
    configure_delivery(model)
    root=tk.Tk()
    root.title("室内感知实验台 · 实时仿真")
    controls=ttk.Frame(root,padding=8)
    controls.pack()
    def field(title, choices):
        ttk.Label(controls,text=title).pack(side="left")
        combo=ttk.Combobox(controls,values=list(choices),state="readonly",width=8)
        combo.current(0)
        combo.pack(side="left",padx=4)
        return lambda: choices[combo.get()]
    target=field("目标",{"小车":"cart","无人机":"drone","假人":"mannequin"})
    layout=field("环境",{"堆箱横栏":"clutter","柱体":"aisle","空旷":"open"})
    motion=field("轨迹",{"横移":"crossing","转弯":"turn","停走":"stop_start","出画":"exit"})
    lighting=field("光照",{"正常":"clean","低照":"low_light","眩光":"glare","频闪":"led_banding","拖影":"motion_blur"})
    camera=field("相机",{"固定":"fixed","平移":"translate","转动":"pan"})
    speed=tk.DoubleVar(value=1)
    ttk.Label(controls,text="运动倍率").pack(side="left")
    tk.Spinbox(controls,values=(.5,1,1.5,2,3),state="readonly",width=4,textvariable=speed).pack(side="left")
    picture=ttk.Label(root)
    picture.pack()
    status=ttk.Label(root)
    status.pack()
    running=False
    timer=None
    def toggle():
        nonlocal running,timer
        running=not running
        if running:
            button.configure(text="停止")
            run()
        else:
            if timer is not None:
                root.after_cancel(timer)
            button.configure(text="开始仿真")
    def run():
        scene=IndoorScene(480,270,layout=layout())
        kind=target()
        trajectory,preset,observer,factor=motion(),lighting(),camera(),speed.get()
        index=0
        previous=None
        missed=0
        bridge=ShortTrack() if kind!="drone" else None
        @torch.inference_mode()
        def frame():
            nonlocal index,timer,previous,missed
            start=time.perf_counter()
            t=index/12
            data=scene.render(t*factor,target_type=kind,motion=trajectory,camera=observer)
            rgb=apply_imaging(data["bgr"],preset,t_s=t,seed=42,frame_index=index)
            rgb=rgb.copy()
            _,_,objects,match=predict(model,rgb,kind,scene.f,previous)
            tracked=match[0] if match else None
            state="observed" if match else "search"
            if bridge:
                tracked,state=bridge.update(rgb,tracked,12)
            if match:
                box,previous=match
                missed=0
            else:
                missed+=1
                if missed>=4:
                    previous=None
            if tracked:
                x,y,w,h=tracked
                cv2.rectangle(rgb,(x,y),(x+w,y+h),(55,230,90) if state=="observed" else (30,180,250),2)
            for obj in objects:
                x,y,w,h=obj["bbox_xywh"]
                z=obj.get("distance_m")
                name={4:"column",5:"crate",8:"barrier"}[obj["class_id"]]
                cv2.rectangle(rgb,(x,y),(x+w,y+h),(240,160,40),1)
                cv2.putText(rgb,name+(f" {z:.1f}m" if z else " ?"),(x,max(12,y)),
                            cv2.FONT_HERSHEY_SIMPLEX,.38,(255,225,125),1)
            picture.photo=ImageTk.PhotoImage(Image.fromarray(cv2.cvtColor(rgb,cv2.COLOR_BGR2RGB)).resize((768,432)))
            picture.configure(image=picture.photo)
            status.configure(text=f"仿真时间 {t:.1f} 秒    目标{ {'observed':'已检出','search':'未定位','flow':'短时光流补跟','partial_flow':'部分遮挡补跟'}[state] }    蓝框为障碍物，距离为估计值    参数在开始时生效")
            index+=1
            timer=root.after(max(1,round(1000*(1/12-(time.perf_counter()-start)))),frame)
        frame()
    button=ttk.Button(root,text="开始仿真",command=toggle)
    button.pack(pady=6)
    toggle()
    root.mainloop()


if __name__=="__main__":
    main()
