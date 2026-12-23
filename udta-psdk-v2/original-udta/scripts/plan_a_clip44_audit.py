"""Native 520–555 diagnostic and HTML inspection of candidate/annotation geometry."""
import base64
import json
import cv2
from scripts.plan_a_gap_score import OUT,spot_box,center,dist,pairs
from scripts.plan_a_gap_replay import ROOT,PRIOR
from scripts.plan_a_spot import spots


def main():
    cv2.setNumThreads(1)
    old={r["index"]:r for r in map(json.loads,(PRIOR/"Clip_44.jsonl").read_text().splitlines())}
    frames=json.loads((OUT/"Clip_44_520.json").read_text())
    decisions=json.loads((OUT/"timeline.json").read_text())["Clip_44_520"]["uniform_limited"]["frames"]
    later={r["index"]:(r["gt"][0],d["box"]) for r,d in zip(frames,decisions,strict=True)}
    cap=cv2.VideoCapture(str(ROOT/"videos/Clip_44.mov"))
    data=[]
    images=[]
    try:
        for i in range(max(later)+1):
            if not cap.grab():
                raise ValueError("Truncated stream")
            if i not in old and i not in later:
                continue
            ok,image=cap.retrieve()
            if not ok:
                raise ValueError("Decode failure")
            if i in old:
                gt=old[i]["gt"][0]
                box=spot_box(spots(image))
                if old[i]["before"] and pairs(old[i]["before"],[gt]):
                    raise ValueError("Baseline mismatch")
            else:
                gt,box=later[i]
            hit=bool(box and pairs([box],[gt]))
            gap=dist(center(box),center(gt)) if box else None
            data.append(dict(index=i,gt=gt,box=box,hit=hit,center_error=gap))
            cx,cy=center(gt)
            left,top=int(cx)-70,max(0,int(cy)-54)
            crop=image[top:top+110,left:left+140]
            ok,jpg=cv2.imencode(".jpg",crop,[cv2.IMWRITE_JPEG_QUALITY,97])
            if not ok:
                raise ValueError("Encoding failure")
            images.append(dict(**data[-1],x=left,y=top,img=base64.b64encode(jpg).decode()))
    finally:
        cap.release()
    (OUT/"native44.json").write_text(json.dumps(data[:36],indent=2))
    print("native",sum(r["hit"] for r in data[:36]),sum(bool(r["box"]) for r in data[:36]))
    html="""<!DOCTYPE html><html lang="zh-CN"><meta charset="utf-8"><title>Clip 44 原图核对</title>
<style>body{font:16px/1.6 system-ui;color:#18394b;background:#f6fafb;margin:3%}main{display:grid;grid-template-columns:repeat(auto-fit,minmax(280px,1fr));gap:12px}article{background:white;padding:10px}canvas{width:100%;display:block}label{margin-right:1em}header{background:#f6fafb;position:sticky;top:0;padding:12px 0}</style>
<h1>Clip 44 ｜ 原帧与复核提示</h1>
<p>以标注 ID 4 为中心裁切。520–555 为原有 36 帧的单帧补检，556 起为延长窗口的 12 fps 抽样。蓝色为原始标注，橙色为复核提示。框外提示保留在统计中。</p>
<header><label><input type=checkbox checked id=g>原始标注</label><label><input type=checkbox checked id=b>复核提示</label></header><main></main>
<script>const rows=DATA;for(const r of rows){const elem=document.createElement('article'),c=document.createElement('canvas'),im=new Image();
c.width=420;c.height=330;elem.textContent='帧 '+r.index+' · '+(r.hit?'命中':!r.box?'无提示':r.center_error>90?'远处提示':'未命中');elem.append(c);document.querySelector('main').append(elem);
function draw(){if(!im.naturalWidth)return;let ctx=c.getContext('2d');ctx.drawImage(im,0,0,420,330);
for(let [id,a,color] of [['g',r.gt,'#52f1ff'],['b',r.box,'#ff9f34']]){
if(!a||!document.getElementById(id).checked)continue;ctx.strokeStyle=color;ctx.lineWidth=2;
ctx.strokeRect(3*(a[0]-r.x),3*(a[1]-r.y),3*(a[2]-a[0]),3*(a[3]-a[1]))}}
im.onload=draw;im.src='data:image/jpeg;base64,'+r.img;document.addEventListener('change',draw)}</script></html>"""
    (OUT/"review.html").write_text(html.replace("DATA",json.dumps(images)))


if __name__=="__main__":
    main()
