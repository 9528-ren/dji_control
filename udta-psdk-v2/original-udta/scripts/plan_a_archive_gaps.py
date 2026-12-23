"""Local H.264 replay for the five-frame buffer. No device access or flight outputs."""
import argparse
import json
from pathlib import Path
import subprocess
from time import perf_counter
import cv2
import numpy as np
from deployment.rc_plus2.board.field_server import clear_preview_padding
from scripts.plan_a_gap_replay import OUT
from scripts.plan_a_window_cache import Window
from scripts.plan_a_range_check import stats


def check(path):
    if not path.is_file():
        raise ValueError("Local recording required")
    launcher=Path("deployment/rc_plus2/board/live_mop_source.sh")
    plans=json.loads((OUT/"traces.json").read_text())
    states={k:Window() for k in ("search","search2")}
    times={k:[] for k in states}
    prep=[]
    size=1280*960*3
    previous=None
    resets=0
    with path.open("rb") as f, subprocess.Popen(["bash",str(launcher),"--capture-stdin"],
                                                stdin=f,stdout=subprocess.PIPE) as proc:
        try:
            while True:
                buf=proc.stdout.read(size)
                if not buf:
                    break
                if len(buf)!=size:
                    raise ValueError("Short frame")
                start=perf_counter()
                im,area=clear_preview_padding(np.frombuffer(buf,np.uint8).reshape(960,1280,3))
                if previous is not None and previous!=area:
                    resets+=1
                    states={k:Window() for k in states}
                previous=area
                l,t,r,b=area
                gray=cv2.cvtColor(im[t:b,l:r],cv2.COLOR_BGR2GRAY)
                i=len(prep)
                prep.append((perf_counter()-start)*1000)
                for name,state in states.items():
                    query=i%36 in plans[name]
                    start=perf_counter()
                    state.push(i,gray,query)
                    if query:
                        times[name].append((perf_counter()-start)*1000)
        except BaseException:
            proc.kill()
            raise
        if proc.wait() or len(prep)<36:
            raise ValueError("Incomplete stream")
    return dict(source=path.name,geometry_resets=resets,preparation_ms=stats(prep),
                queries_ms={key:stats(values) for key,values in times.items()})


if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("recording",type=Path)
    cv2.setNumThreads(1)
    print(json.dumps(check(p.parse_args().recording),indent=2))
