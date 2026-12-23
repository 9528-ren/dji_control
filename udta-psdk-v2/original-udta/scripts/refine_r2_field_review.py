"""Prepare a model-blind 40-frame native-resolution field review task."""
from pathlib import Path
import json,hashlib,shutil,subprocess
import cv2,numpy as np,imageio_ffmpeg


def main():
    root=Path('/media/stafff/data2/UDTA_field/20261208_1034');w=root/'blind_review40'
    if (w/'batch.json').exists():raise ValueError('Preserve existing review task')
    for name in ('images','clips','annotations','tools','exports','inventory'):(w/name).mkdir(parents=True,exist_ok=True)
    media=json.loads((root/'media_manifest.json').read_text());items=[]
    for r in media:
        path=Path(r['file']);fps=r['fps'];count=r['frame_count'];n=6 if count<1000 else 34
        selected=set(np.linspace(round(.5*fps),min(count-1,round((r['duration_s']-.5)*fps)),n,dtype=int).tolist())
        proxy=w/'clips'/(path.stem+'_preview.mp4')
        subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(),'-v','error','-i',str(path),'-map','0:v:0','-vf','scale=1280:-2','-an','-c:v','libx264','-threads','4','-preset','fast','-crf','23','-movflags','+faststart',str(proxy)],check=True)
        cap=cv2.VideoCapture(str(path))
        for index in range(count):
            if not cap.grab():raise ValueError('Truncated original')
            if index not in selected:continue
            ok,image=cap.retrieve();assert ok
            identity=f'field_{path.stem}_{index:06d}';dest=w/'images'/(identity+'.png')
            cv2.imwrite(str(dest),image,[cv2.IMWRITE_PNG_COMPRESSION,3])
            items.append(dict(id=identity,source_id=path.name,source_path=str(path),source_sha256=r['sha256'],frame=index,time_s=index/fps,
                width=r['width'],height=r['height'],split='test',group=r['group'],sample_reason='temporal_scene',image=str(dest.relative_to(w)),
                image_sha256=hashlib.sha256(dest.read_bytes()).hexdigest(),clip=str(proxy.relative_to(w)),clip_start_s=0.,clip_target_s=index/fps,proposals=[]))
        cap.release();print('FIELD_REVIEW_SOURCE',path.name,n,flush=True)
    assert len(items)==40
    (w/'batch.json').write_text(json.dumps(items,indent=2))
    (w/'annotations/reviews.json').write_text(json.dumps({r['id']:dict(status='unreviewed',boxes=[],note='',revision=0) for r in items},indent=2))
    old=Path('/home/stafff/my_work/UDTA/output/field_finetune_20261207/tools')
    server=(old/'serve_review.py').read_text();(w/'tools/serve_review.py').write_text(server)
    original=(old/'review_data.py').read_text();validation=original[original.index('def validate'):original.index('\ndef export')]
    export='''
def export():
    batch=json.loads((WORK/'batch.json').read_text());reviews=json.loads((WORK/'annotations/reviews.json').read_text())
    accepted=[];counts=collections.Counter();errors=[];seen=set()
    for item in batch:
        try:
            if item['split']!='test':raise ValueError('This task is field holdout only')
            record=reviews[item['id']];validate(item,record);counts[record['status']]+=1
            image=WORK/item['image']
            if Image.open(image).size!=(item['width'],item['height']):raise ValueError('Image dimensions changed')
            digest=hashlib.sha256(image.read_bytes()).hexdigest()
            if digest!=item['image_sha256'] or digest in seen:raise ValueError('Image changed or duplicated')
            seen.add(digest)
            if record['status'] in ('reviewed_positive','reviewed_negative'):accepted.append((item,record))
        except (ValueError,KeyError,OSError) as error:errors.append(dict(id=item['id'],error=str(error)))
    report=dict(counts=dict(counts),errors=errors,accepted=len(accepted),policy='Test only; never appended to this round training')
    (WORK/'annotations/quality_report.json').write_text(json.dumps(report,ensure_ascii=False,indent=2))
    if errors:raise ValueError('Quality checks failed')
    if not accepted:raise ValueError('请先人工复核并保存画面')
    destination=WORK/'exports'/('field_test_'+__import__('datetime').datetime.now().strftime('%Y%m%d_%H%M%S'))
    for name in ('images/test','labels/test','overlays'):(destination/name).mkdir(parents=True,exist_ok=True)
    manifest=[]
    for item,record in accepted:
        image=WORK/item['image'];dest=destination/'images/test'/image.name;dest.symlink_to(image)
        lines=[];overlay=Image.open(image).convert('RGB');draw=ImageDraw.Draw(overlay)
        for x1,y1,x2,y2 in record['boxes']:
            width,height=item['width'],item['height']
            lines.append(f'0 {(x1+x2)/2/width:.9f} {(y1+y2)/2/height:.9f} {(x2-x1)/width:.9f} {(y2-y1)/height:.9f}')
            draw.rectangle((x1,y1,x2,y2),outline='lime',width=3)
        (destination/'labels/test'/(image.stem+'.txt')).write_text('\\n'.join(lines)+('\\n' if lines else ''))
        overlay.thumbnail((1600,1000));overlay.save(destination/'overlays'/(image.stem+'.jpg'))
        manifest.append(dict(item,review=record))
    (destination/'manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2))
    (destination/'data.yaml').write_text('path: '+str(destination)+'\\ntest: images/test\\nnames:\\n  0: UAV\\n')
    (destination/'quality_report.json').write_text(json.dumps(report,ensure_ascii=False,indent=2))
    return str(destination)
'''
    header="import json,math,collections,hashlib\nfrom pathlib import Path\nfrom PIL import Image,ImageDraw\nWORK=Path(__file__).resolve().parents[1]\nSTATES=('unreviewed','reviewed_positive','reviewed_negative','uncertain')\n\n"
    (w/'tools/review_data.py').write_text(header+validation+export)
    page=(old/'review.html').read_text()
    page=page.replace('UDTA 第一批人工复核','UDTA 实飞独立盲审').replace('UDTA · 第一批人工复核','UDTA · 实飞独立盲审')
    page=page.replace('这批室内素材已按要求标记为不采纳。新数据集正在查找室外实飞原片。','现场独立测试：这40张不参与本轮训练，不显示模型预测。请先独立确认真机位置；不确定时选“待确认”。')
    page=page.replace('空白处拖动新建框。点击框内可选中并拖动，拖动四角调整大小。绿色实线为待保存人工框，黄色虚线为模型候选。','空白处拖动画无人机框；点击框内拖动，拖动四角调大小。请框住全部可见机体。绿色框是人工编辑框。')
    page=page.replace('<label><input type="checkbox" id="proposals" checked> 显示训练帧候选</label><button id="import">将候选放入编辑区</button>','<div hidden><input type="checkbox" id="proposals"><button id="import"></button></div>')
    page=page.replace('前后各约 3 秒','整段回看（低分辨率预览辅助身份；在原分辨率图片上画框）').replace('训练仅读取两种“已复核”状态。','本任务仅导出已复核的测试标签，不加入本轮训练。')
    start=page.index('<a href="/inventory/example_previous_human_box.png"');end=page.index('</details>',start)
    page=page[:start]+page[end:]
    page=page.replace('质检并导出 YOLO 数据集','质检并导出现场测试标签').replace('最终测试素材在单独的盲审任务中确认。','这两段同架次素材整组保留为现场测试。')
    page=page.replace("r.split==='train'?'训练':'验证'","r.split==='test'?'现场独立测试':r.split")
    (w/'tools/review.html').write_text(page)
    launcher=Path('/home/stafff/my_work/UDTA/output/field_review_20261208_r2')
    if not launcher.exists():launcher.symlink_to(w,target_is_directory=True)
    (w/'start_review.sh').write_text('#!/usr/bin/env bash\nset -euo pipefail\nexec /home/stafff/my_work/UDTA/.venv/bin/python '+str(w/'tools/serve_review.py')+' --port 8878\n')
    (w/'操作说明.txt').write_text('打开 http://127.0.0.1:8878 。类别只有UAV(0)。拖动画框，调四角，按需要放大2或3倍，回看原视频确认。真机逐一标全；整帧确定无机才标已复核无目标；无法确认选待确认。每张选状态后点保存并下一张。40张完成后点质检并导出现场测试标签，回复“第一批已复核”。保存位置：'+str(w/'annotations/reviews.json')+'。不显示模型预测，不参与本轮训练。\n')
    print('FIELD_REVIEW_READY',w,flush=True)


if __name__=='__main__':cv2.setNumThreads(2);main()
