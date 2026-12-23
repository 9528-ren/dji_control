"""Validate independent replay outputs against both author annotation archives."""
import hashlib
import json
import zipfile
from collections import Counter
import cv2
from scripts.plan_a_external_clips import CLIPS,OUT
from scripts.plan_a_label_audit import original
from scripts.plan_a_independent import add


def main():
    entries={}
    total=Counter()
    hashes=json.loads((OUT/"independent/sha256.json").read_text())
    for n in CLIPS:
        file=OUT/f"independent/Clip_{n}.mov"
        if hashes[file.name]!=hashlib.sha256(file.read_bytes()).hexdigest():
            raise ValueError(file)
        with zipfile.ZipFile(OUT/"Video_Annotation-v1.zip") as z:
            original_rows=original(z.read(f"Video_Annotation-v1/Clip_{n}_gt.txt").decode().splitlines())
        cap=cv2.VideoCapture(str(file))
        fps=cap.get(cv2.CAP_PROP_FPS)
        length=int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
        cap.release()
        prev=json.loads((OUT/f"Clip_{n}_rows.json").read_text())
        current=json.loads((OUT/f"Clip_{n}_strong.json").read_text())
        if round(len(current)*fps/12)<length:
            raise ValueError("Incomplete grid")
        stats=Counter()
        for j,(a,b) in enumerate(zip(prev,current,strict=True)):
            if b["index"]!=round(j*fps/12) or any(a[k]!=b[k] for k in ('index','base','gt','status')):
                raise ValueError("Mismatched baseline")
            add(stats,b['gt'],b["base"],b["new"])
            if b["index"] in original_rows and not original_rows[b["index"]] and not b["gt"]:
                stats.update(both_negative=1,both_before=int(bool(b["base"])),both_after=int(bool(b["new"])))
        entries[str(n)]=stats
        total.update(stats)
    entries["total"]=total
    (OUT/"check.json").write_text(json.dumps(entries,indent=2))
    print(total)


if __name__=='__main__':
    main()
