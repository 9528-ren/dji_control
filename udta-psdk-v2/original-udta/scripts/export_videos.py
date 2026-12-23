from pathlib import Path
import subprocess
import imageio_ffmpeg
import cv2

ROOT=Path(__file__).resolve().parents[1]
out=ROOT/'output/videos';out.mkdir(parents=True,exist_ok=True)
ffmpeg=imageio_ffmpeg.get_ffmpeg_exe()
inputs=[ROOT/'results'/f'{name}_occlusion_n3_s0'/'preview.mp4' for name in ['LETrack','SGLATrack','AVTrack']]
listing=out/'concat.txt'
listing.write_text(''.join("file '"+str(p)+"'\n" for p in inputs))
jobs=[(['-f','concat','-safe','0','-i',str(listing)],out/'three_trackers_occlusion.mp4'),
      (['-i',str(ROOT/'results/review_SGLATrack_occlusion_seed2/preview.mp4')],out/'sglatrack_failure_case.mp4')]
for args,dest in jobs:
    subprocess.run([ffmpeg,'-y','-v','error',*args,'-c:v','libx264','-crf','20','-pix_fmt','yuv420p','-movflags','+faststart',str(dest)],check=True)
    cap=cv2.VideoCapture(str(dest));frames=int(cap.get(cv2.CAP_PROP_FRAME_COUNT));fps=cap.get(cv2.CAP_PROP_FPS)
    assert frames>0 and fps>0
    for t in [0,frames//2,frames-1]:
        cap.set(cv2.CAP_PROP_POS_FRAMES,t);ok,img=cap.read();assert ok
    cap.release()
    print(dest.name,frames,'frames',frames/fps,'seconds')
