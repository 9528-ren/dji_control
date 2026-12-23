"""Wait for verified export, then finish continuous replay and the final report."""
import subprocess
import sys
import time
from scripts.field_p2_prepare import WORK,ROOT

while not (WORK/'export/verification.json').exists():
    time.sleep(20)
for module in ['scripts.field_p2_video','scripts.field_p2_report']:
    with (WORK/(module.rsplit('.',1)[1]+'.log')).open('a') as log:
        subprocess.run([sys.executable,'-m',module],cwd=ROOT,stdout=log,stderr=subprocess.STDOUT,check=True)
    print('COMPLETE',module,flush=True)
