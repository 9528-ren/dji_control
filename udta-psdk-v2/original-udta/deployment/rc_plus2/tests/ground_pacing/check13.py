"""Apply the transport experiments to the verified L sources, without installing them."""
from pathlib import Path
import tempfile,shutil,subprocess
q=Path(__file__).resolve().parent
out=q.parents[3]/'output'
base=out/'ground_v12'
test=out/'ground_v13'
with tempfile.TemporaryDirectory() as folder:
    work=Path(folder)
    for src in [base/'L/MsdkRuntime.java',base/'L/FieldVision.java',base/'burst.c',base/'field_vision.py']:
        shutil.copy(src,work)
    for group in 'MNOP':
        for patch in sorted(q.glob(group+'-*.patch')):
            subprocess.run(['patch','-s','-d',work,'-p1'],input=patch.read_bytes(),check=True)
        for src in work.iterdir():
            candidate=test/group/src.name if src.suffix=='.java' or (group in 'OP' and src.suffix=='.c') else test/src.name
            if group=="P" and src.suffix==".c": candidate=test/"O"/src.name
            assert src.read_bytes()==candidate.read_bytes(),candidate
        sdk=(work/'MsdkRuntime.java').read_text()
        assert 'trackingWindow?'+dict(M='10',N='12',O='24',P='24')[group]+':2' in sdk
        limit=24 if group in 'OP' else 12
        assert 'item >= 1 && item <= '+str(limit)+')' in (work/'burst.c').read_text()
        assert 2000009900+limit<2000010000
print('M N O P source and batch bounds verified')
