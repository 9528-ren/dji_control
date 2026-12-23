"""Standalone offline inspection page. Ground truth is used only for display and scoring."""
import base64
import json
import cv2
from scripts.plan_a_box_eval import ROOT, records, MANIFEST, source_canvas, pairs
from scripts.plan_a_motion_probe import FRED

HTML = """<!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>UDTA 广角候选复核</title>
<style>
*{box-sizing:border-box}body{font:16px/1.7 system-ui;margin:auto;max-width:1100px;color:#173849;background:#f0f5f6;padding:26px}header{color:#076965;font-size:13px;font-weight:700;letter-spacing:2px}
h1{margin:0;font-size:28px}p{margin:6px 0}button,select{background:white;color:#073549;border:1px solid #b5cbd2;border-radius:6px;padding:8px;margin:3px;font-size:15px}button{cursor:pointer}main{margin-top:16px;background:#112733;border-radius:10px;color:white;padding:18px}canvas{display:block;width:100%;height:auto;background:#061a25}strong{color:#95efdc}small{color:#52727f}label{margin:0 14px 0 0}b{font-size:15px}#foot{font-size:14px;margin:10px 0}
</style>
<header>UDTA　/　A20　　2026.12.15</header>
<h1>广角小目标逐帧复核</h1>
<p>筛选新增命中和未匹配提示。每行左侧为候选所在的整帧，右侧为所选区域的放大图。框按工作画布坐标绘制。</p>
<select id="filter"></select><button id="prev">上一帧</button><button id="next">下一帧</button> <b id="counter"></b>
<main>
<strong id="title"></strong>
<p><label style="color:#61dbff"><input checked id="gt" type="checkbox">人工标注</label>
<label style="color:#ffad53"><input checked id="old" type="checkbox">原始候选</label>
<label style="color:#65f8a3"><input checked id="fresh" type="checkbox">修正或补充</label></p>
<canvas id="canvas" width="1380" height="620"></canvas><p id="foot"></p>
</main>
<small>所有图片都来自本地公开素材，JPEG 仅用于浏览。以 IoU ≥ 0.5 一对一匹配。未匹配可能包括定位误差、无标注物体或误提示。页面展示变化案例及部分漏检，不用于计算总体召回。方向键可切换帧。</small>
<script>
const rows=DATA,$=id=>document.getElementById(id),filter=$('filter'),ctx=$('canvas').getContext('2d');
let index=0,subset=rows,serial=0;
for(const label of ['全部',...new Set(rows.map(r=>r.label))])filter.add(new Option(label,label));
function display(step=0){
const id=++serial;index=(index+step+subset.length)%subset.length;
const r=subset[index],im=new Image();
$('title').textContent=r.id+'　·　'+r.label;$('counter').textContent=(index+1)+' / '+subset.length;
$('foot').textContent='目标 '+r.gt.length+'　原候选 '+r.before.length+'　原命中 '+r.base+'　调整后命中 '+r.new+'　放大位置 '+r.point;
im.onload=()=>{if(id!==serial)return;ctx.clearRect(0,0,1380,620);
function pane(x,y,w,h,dest,width){
ctx.drawImage(im,x,y,w,h,dest,10,width,600);ctx.save();ctx.beginPath();ctx.rect(dest,10,width,600);ctx.clip();
for(const [key,color,boxes] of [['gt','#61dbff',r.gt],['old','#ffad53',r.before],['fresh','#65f8a3',r.changed]]){
if(!$(key).checked)continue;ctx.strokeStyle=color;ctx.lineWidth=2;ctx.setLineDash(key==='old'?[5,3]:[]);
for(const [a,b,c,d] of boxes)ctx.strokeRect(dest+(a-x)*width/w,10+(b-y)*600/h,(c-a)*width/w,(d-b)*600/h);
}ctx.restore()}
pane(0,0,1280,960,0,800);
let [x,y]=r.point;x=Math.max(0,Math.min(1140,x-70));y=Math.max(0,Math.min(810,y-75));
ctx.strokeStyle='white';ctx.lineWidth=1;ctx.strokeRect(x*.625,10+y*.625,87.5,93.75);pane(x,y,140,150,820,560)};
im.src='data:image/jpeg;base64,'+r.img}
filter.onchange=()=>{index=0;subset=rows.filter(r=>filter.value==='全部'||filter.value===r.label);display()};
$('prev').onclick=()=>display(-1);$('next').onclick=()=>display(1);
for(const k of ['gt','old','fresh'])$(k).onchange=()=>display();
document.onkeydown=e=>{if(e.target.tagName!=='SELECT'&&['ArrowLeft','ArrowRight'].includes(e.key))display(e.key==='ArrowLeft'?-1:1)};
display()</script></html>"""


def main():
    images={r["id"]:r["image"] for p in [MANIFEST,FRED] for r in records(p)}
    images.update({r["id"]:r["image"] for r in records(ROOT.parent/"field_adapt_20261209_r3/public_guard.jsonl")})
    examples=[]
    missed={}
    for name,kind in [("offset_residual","错帧复测"),("residual","相邻帧"),("development_local","局部修框"),
                      ("check_holdout_extra_strict","FRED"),("check_remaining_strict","FRED")]:
        for row in records(ROOT/(name+".jsonl")):
            if row["group"]=="far":
                continue
            src,dst,gt=row["before"],row["after"],row["gt"]
            changes=[b[:4] for j,b in enumerate(dst) if j>=len(src) or b!=src[j]]
            a,b=pairs(src,gt),pairs(dst,gt)
            key=(kind,row["group"])
            if not changes and len(b)<len(gt) and missed.get(key,0)<2:
                missed[key]=missed.get(key,0)+1
                focus=gt[min(set(range(len(gt)))-b.keys())]
                label=kind+" · 仍漏检"
            elif len(b)>len(a):
                focus=dst[b[next(iter(b.keys()-a.keys()))]]
                label=kind+" · 新增命中"
            elif len(src)<len(dst):
                focus=dst[-1]
                label=kind+" · 未增加命中"
            else:
                continue
            im,_,_=source_canvas(cv2.imread(images[row["id"]]),[])
            ok,jpg=cv2.imencode(".jpg",im,[cv2.IMWRITE_JPEG_QUALITY,91])
            if not ok:
                raise ValueError(row["id"])
            examples.append(dict(id=row["id"],label=label,img=base64.b64encode(jpg).decode(),gt=gt,
                                 before=[x[:4] for x in src],changed=changes,base=len(a),new=len(b),
                                 point=[round((focus[i]+focus[i+2])/2) for i in (0,1)]))
    examples.sort(key=lambda item:item["new"]<=item["base"])
    (ROOT/"review.html").write_text(HTML.replace("DATA",json.dumps(examples,allow_nan=False)))
    print(len(examples),"examples")


if __name__=="__main__":
    main()
