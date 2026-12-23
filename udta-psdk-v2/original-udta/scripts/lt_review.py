"""Standalone visual audit of each labeled timestamp."""
import base64,cv2,csv,json
from pathlib import Path
out=Path('output/yolo_lt_compare')
data={}
for name in ['wide','zoom','Clip_24','Clip_44']:
    rows=json.loads((out/f'{name}.json').read_text())
    data[name]=[]
    for r,p in zip(rows,csv.DictReader((out/f'{name}_paired.csv').open()),strict=True):
        if r['truth'] is None:continue
        assert int(p['frame'])==r['frame']
        image=cv2.imread(r['file'])
        jpg=base64.b64encode(cv2.imencode('.jpg',image,[cv2.IMWRITE_JPEG_QUALITY,90])[1]).decode()
        data[name].append(dict(frame=r['frame'],gt=r['truth'],pic=jpg,**{k:json.loads(v or 'null') for k,v in p.items() if '_' in k}))
doc="""<!doctype html><html lang="zh"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>空对空视觉回放 ｜ UDTA 与 YOLO_LT</title>
<style>
body{background:#11181e;color:#eaf2f5;font:16px system-ui;margin:2% auto;max-width:1200px;padding:0 18px}
h1{font-size:25px}p,small{color:#b3c3ce}select,button{font:inherit;color:inherit;background:#263844;border:1px solid #526272;padding:7px;border-radius:6px}
div{display:flex;gap:12px;align-items:center;flex-wrap:wrap;margin:12px 0}input{flex:1;accent-color:#71e8ce;min-width:110px}canvas{width:100%;display:block}b{font-weight:500}
</style>
<h1>空对空视觉回放　·　同帧复核</h1>
<div><select id="clip"><option value="wide">项目广角 1×</option><option value="zoom">项目 3×</option><option>Clip_24</option><option>Clip_44</option></select>
<select id="mode"><option value="ours,seed">相同首框跟踪</option><option value="ours,glad_seed">相同首框跟踪 · GLAD</option><option value="verified,glad_detect">单帧自动检测 · GLAD</option><option value="glad_auto,glad_seed">GLAD 自动搜索与首框跟踪</option><option value="verified,detect">单帧自动检测</option><option value="raw,detect">单帧首候选</option><option value="auto,seed">YOLO_LT 自动搜索与首框跟踪</option></select>
<button id="prev">←</button><input type="range" min="0" value="0" id="bar"><button id="next">→</button><span id="info"></span></div>
<div><b style="color:#fff">白色虚线 · 人工参考框</b><b id="left" style="color:#5ff8d4"></b><b id="right" style="color:#ffb346"></b></div>
<canvas width="1800" height="890" id="canvas"></canvas>
<p>左图显示全画面，右侧依次放大两条输出。放大区域以人工框为中心，无目标时以输出框或画面中心为准。仅显示标注时刻，首帧不计跟踪分。3× 使用人工估框。图片仅用于查看，评分使用无损输入。</p>
<script>
const data=DATASET, $=id=>document.getElementById(id), ctx=$('canvas').getContext('2d'), bar=$('bar'),clip=$('clip'),mode=$('mode');
const title={glad_seed:'GLAD 首框',glad_auto:'GLAD 自动',glad_detect:'GLAD 单帧',ours:'UDTA',seed:'YOLO_LT 首框',auto:'YOLO_LT 自动',verified:'UDTA 复核',raw:'UDTA 候选',detect:'YOLO_LT 单帧'};
let serial=0;
function draw(){
 let n=++serial,a=data[clip.value],keys=mode.value.split(','),init=['ours','auto','glad_auto'].includes(keys[0]);
 bar.min=init?1:0;bar.max=a.length-1;
 let r=a[+bar.value],gt=r.gt[0],img=new Image();
 $('info').textContent='帧 '+r.frame+'　'+(+bar.value+1)+' / '+a.length;
 img.onload=()=>{
 if(n!==serial)return;
 ctx.fillStyle='#0a1014';ctx.fillRect(0,0,1800,890);
 function pane(x,y,w,h,cx,cy,z,which){
 ctx.save();ctx.beginPath();ctx.rect(x,y,w,h);ctx.clip();ctx.translate(x+w/2,y+h/2);ctx.scale(z,z);ctx.translate(-cx,-cy);ctx.drawImage(img,0,0);
 function rect(b,color,dash){if(!b)return;ctx.strokeStyle=color;ctx.lineWidth=2.5/z;ctx.setLineDash(dash?[6/z,5/z]:[]);ctx.strokeRect(b[0],b[1],b[2]-b[0],b[3]-b[1])}
 keys.forEach((k,i)=>{if(which<0||which===i)rect(r[k+'_box'],i?'#ffb346':'#5ff8d4',false)});
 rect(gt,'white',true);ctx.restore()}
 pane(0,0,1180,890,640,480,1180/1280,-1);
 keys.forEach((k,i)=>{
 let b=r[k+'_box'],v=r[k+'_iou'],q=gt||b||[590,430,690,530];
 let label=title[k]+' · '+(gt?(b?'IoU '+v.toFixed(3):'未输出'):(b?'空画面有框':'空画面无框'));
 $(i?'right':'left').textContent=label;
 ctx.fillStyle=i?'#ffb346':'#5ff8d4';ctx.font='24px sans-serif';ctx.fillText(label,1205,32+445*i);
 pane(1200,45+445*i,600,394,(q[0]+q[2])/2,(q[1]+q[3])/2,Math.min(9,260/(q[2]-q[0]),175/(q[3]-q[1])),i)
 })};img.src='data:image/jpeg;base64,'+r.pic}
clip.onchange=()=>{bar.value=0;draw()};mode.onchange=bar.oninput=draw;
$('prev').onclick=()=>{bar.stepDown();draw()};$('next').onclick=()=>{bar.stepUp();draw()};draw()
</script></html>"""
(out/'review.html').write_text(doc.replace('DATASET',json.dumps(data)))
