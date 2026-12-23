"""Rebuild each incremental source variant without touching the project or device."""
from pathlib import Path
import tempfile,subprocess,shutil
q=Path(__file__).resolve().parent
base=q.parents[3]/'output'
prev=base/'ground_v11'
out=base/'ground_v12'
with tempfile.TemporaryDirectory() as temp:
    work=Path(temp)
    for name in ['FieldVision.java','MsdkRuntime.java','burst.c','G/field_vision.py']:
        shutil.copy(prev/name,work)
    for group in 'IJKL':
        for patch in q.glob(group+'-*.patch'):
            subprocess.run(['patch','-s','-d',work,'-p1'],input=patch.read_bytes(),check=True)
        for file in work.iterdir():
            src=out/group if group!='I' and file.suffix=='.java' else out
            assert (src/file.name).read_bytes()==file.read_bytes(),file
print('Verified I, J, K, L')
