"""Wide sequence at native frame cadence, same pixels at the common timestamps."""
import tempfile,json
from scripts.lt_compare import cv2,Path,out,data,baseline,tmp
import numpy as np
import subprocess
cv2.setNumThreads(1)
reference={r['frame']:r for r in json.loads((out/'wide.json').read_text())}
cap=cv2.VideoCapture(str(next((data.parent/'UDTA_field/20261208_1034/raw').glob('*0007*.MP4'))))
cap.set(1,min(reference))
rows=[]
with tempfile.TemporaryDirectory(dir=tmp) as folder:
    for i in range(min(reference),max(reference)+1):
        ok,im=cap.read()
        assert ok and round(cap.get(1))==i+1
        frame=cv2.copyMakeBorder(cv2.resize(im,(1280,720)),120,120,0,0,cv2.BORDER_CONSTANT)
        if i in reference:
            path=reference[i]['file']
            assert np.array_equal(frame,cv2.imread(path)),i
        else:
            path=f'{folder}/{i}.png'
            assert cv2.imwrite(path,frame,[cv2.IMWRITE_PNG_COMPRESSION,1])
        rows.append(dict(file=path,frame=i,time_s=i/cap.get(5),content=[0,120,1280,840],truth=reference.get(i,{}).get('truth')))
    name='native'
    (out/'native.json').write_text(json.dumps(rows))
    index=tmp/'native.txt'
    index.write_text(''.join(r['file']+'\n' for r in rows))
    x,y,u,v=map(round,rows[0]['truth'][0])
    process=subprocess.Popen([tmp/'replay','third_party/YOLO_LT/inference_cpp/model/GDUT_UAV.onnx',index,out/'native_seed.txt','seed',*map(str,[x,y,u-x,v-y])])
    glad=subprocess.Popen([tmp/'replay',tmp/'glad/glad.onnx',index,out/'glad/native_seed.txt','seed',*map(str,[x,y,u-x,v-y])])
    baseline(name,detect=False)
    assert glad.wait()==0
    assert process.wait()==0
