"""Check one RC ZIP and its actual A20 archive before leaving the site. No truth required."""
import argparse
import json
import math
from pathlib import Path
import subprocess
import tempfile
import zipfile
from scripts.check_plan_a_board import replay_environment
from scripts.plan_a_field_batch import paired_capture


def decode(z, video):
    name=next(iter(video['sizes']))
    fmt={'H264':'h264','H265':'hevc'}[video['formats'][0][0]]
    cmd=[replay_environment()['UDTA_REPLAY_FFMPEG'],'-nostdin','-v','error','-threads','3',
         '-f',fmt,'-i','pipe:0','-vsync','0','-progress','pipe:1','-f','null','-']
    with z.open(video['folder']+'/'+name) as src, tempfile.TemporaryFile() as log, tempfile.TemporaryFile() as progress:
        with subprocess.Popen(cmd,stdin=subprocess.PIPE,stdout=progress,stderr=log) as proc:
            with proc.stdin:
                while chunk:=src.read(1024*1024):
                    proc.stdin.write(chunk)
            code=proc.wait()
        progress.seek(0)
        counts=[int(row[6:]) for row in progress if row.startswith(b'frame=')]
        log.seek(0)
        return dict(decoded=counts[-1] if counts else 0,exit_code=code,error_lines=sum(1 for _ in log))


def assess(video, decoded, minimum):
    if not math.isfinite(minimum) or minimum<=0:
        raise ValueError('Expected a positive minimum duration')
    span=(video['end_ns']-video['start_ns'])/1e9
    failures=[]
    if span<minimum:
        failures.append('short_recording')
    if decoded['exit_code'] or decoded['error_lines'] or decoded['decoded']!=video['frames']:
        failures.append('rc_decode')
    return dict(decoded,arrival_hz=round((video['frames']-1)/span,3) if span>0 else None,
                failures=failures)


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    for key in ('rc_zip','field_log','archive'):
        parser.add_argument(key,type=Path)
    parser.add_argument('--min-seconds',type=float,required=True,help='Required first-to-last arrival span per recording')
    a=parser.parse_args()
    try:
        report=paired_capture(a.rc_zip,a.field_log,a.archive)
        with zipfile.ZipFile(a.rc_zip) as z:
            for v in report['rc']['recordings']:
                v['decode_check']=assess(v,decode(z,v),a.min_seconds)
        review=bool(report['board']['decoding_errors'] or report['board']['decoder_log_lines'])
        failed=any(v['decode_check']['failures'] for v in report['rc']['recordings'])
        report['status']='FAIL' if failed else 'REVIEW' if review else 'PASS'
        print(json.dumps(report,indent=2,allow_nan=False))
        return 2 if failed else int(review)
    except (ValueError,OSError,KeyError,TypeError,zipfile.BadZipFile,EOFError) as exc:
        print(json.dumps(dict(status='FAIL',error=str(exc))))
        return 2


if __name__=='__main__':
    raise SystemExit(main())
