import os,runpy,sys
from pathlib import Path
kind=sys.argv[1]
root=Path(r"C:\asr") if kind=="web" else Path(r"C:\frp")
log=Path(r"C:\m3-runtime\logs")
log.mkdir(parents=True,exist_ok=True)
sys.stdout=open(str(log/(kind+".out.log")),"a",encoding="utf-8",buffering=1)
sys.stderr=open(str(log/(kind+".err.log")),"a",encoding="utf-8",buffering=1)
os.environ["M3_V5_MODEL_URL"]="http://127.0.0.1:18715/v1/plan"
os.environ["M3_AI_MODEL_URL"]="http://127.0.0.1:18714"
os.chdir(str(root));sys.path.insert(0,str(root))
runpy.run_path(str(root/("m3_web_tls.py" if kind=="web" else "m3_relay.py")),run_name="__main__")
