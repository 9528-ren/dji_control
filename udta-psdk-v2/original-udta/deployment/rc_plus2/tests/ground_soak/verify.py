"""Rebuild the tested ground variant and check recovery constraints without hardware."""
from pathlib import Path
import sys, tempfile
here=Path(__file__).resolve().parent
sys.path.insert(0,str(here.parent))
from ground_priority.verify import sources,run,apply
from report import analyse,root

def validate():
    sources()
    with tempfile.TemporaryDirectory() as tmp:
        for f in ('FieldVision.java','MsdkRuntime.java','field_vision.py','burst.c'):
            target=Path(tmp)/f
            target.write_bytes((run/f).read_bytes())
            apply(target,here/(f+'.patch'))
            assert target.read_bytes()==(root/f).read_bytes()
            if f.endswith('.java'):
                apply(target,here/('retry-'+f+'.patch'))
                assert target.read_bytes()==(root/'retry'/f).read_bytes()
                if f=='MsdkRuntime.java':
                    apply(target,here/'test-only-closed.patch')
                assert target.read_bytes()==(root/'inject'/f).read_bytes()
            if f.endswith('.py'):
                compile(target.read_text(),f,'exec')

if __name__=='__main__':
    validate()
    analyse(root/'drain')
    analyse(root/'soak',True)
    for name,expected in [('inject',2),('retry',0)]:
        analyse(root/name)
        from report import read
        events=list(read(root/(name+'.jsonl')))
        flags=[e['detail']['retry'] for e in events if e['event']=='clear_parts']
        assert len(flags)==4 and sum(flags)==expected
        assert not any(e['event']=='clear_error' for e in events)
