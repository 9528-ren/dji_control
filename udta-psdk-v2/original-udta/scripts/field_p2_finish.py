"""Resume sequential evaluation and export after the authorized training finishes."""
import subprocess
import sys
import time
from scripts.field_p2_prepare import WORK,ROOT


def main():
    while not (WORK/'training_complete.json').exists():
        time.sleep(20)
    for module in ['scripts.field_p2_evaluate','scripts.field_p2_export','scripts.field_p2_video']:
        log=WORK/(module.rsplit('.',1)[1]+'.log')
        with log.open('a') as output:
            subprocess.run([sys.executable,'-m',module],cwd=ROOT,stdout=output,stderr=subprocess.STDOUT,check=True)
        print('COMPLETED',module,flush=True)

if __name__=='__main__':main()
