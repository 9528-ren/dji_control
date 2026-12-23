"""Reconcile pacing trials using the same frame age as the V12 audit."""
import sys
from pathlib import Path
import analyse12 as audit
from report import quant,read
root=Path(__file__).resolve().parents[4]/'output/ground_v13'
audit.root=audit.overlap.root=root

def run(name):
    audit.verify(name)
    base=root/name
    rows=list(read(base.with_suffix('.jsonl')))
    ages={r['detail']['seq']:r['detail']['age_ms'] for r in rows if r['event']=='frame_consumed'}
    frames=[r['detail'] for r in rows if r['event']=='frame' and r['detail'].get('track_id')]
    spans={int(p[2]):float(p[5])-float(p[4]) for p in map(str.split,base.with_suffix('.trace').read_text().splitlines()) if p[:2]==['trace6','5']}
    assert len(spans)==sum(line.startswith("trace6 5 ") for line in base.with_suffix(".trace").read_text().splitlines()), "ambiguous ticket"
    # Residual contains clock uncertainty as well as transport. The return from
    # board Send and RC receipt can overlap, so do not subtract Send duration.
    for label,subset in [('all',frames),('slow',[f for f in frames if ages.get(f['seq'],0)>300])]:
        samples=[(f['source_age_ms'],f['ground_age_ms']-f['source_age_ms'],ages[f['seq']]-f['ground_age_ms'],
                  spans[f['ticket']],f['paced_ms']) for f in subset if f['seq'] in ages]
        print('components',label,len(samples),'source residual UI send paced',*[quant(v) for v in zip(*samples)])
    trace={int(p[2]):int(p[-1]) for p in map(str.split,base.with_suffix('.trace').read_text().splitlines()) if p[:2]==['trace6','5']}
    clock_samples={}
    omitted=0
    for r in rows:
        if r['event']!='frame': continue
        f=r['detail']
        if f['batch_index']==0:
            offset=f['ground_request_ns']-f['served_ns']
            clock_samples[offset]=f['ground_rx_ns']
        if not f.get('track_id'): continue
        prev_offset=round(f['ground_rx_ns']-f['decoded_at_monotonic_ns']-(f['ground_age_ms']-5)*1e6)
        f['sample_received']=clock_samples.get(prev_offset)
    prev=None
    sections={'first':[], 'middle':[]}
    for f in frames:
        if prev and f['track_id']==prev['track_id']:
            assert prev['ticket']<f['ticket'], 'short runs must not wrap'
            holes=range(prev['ticket']+1,f['ticket'])
            if holes:
                emitted=sum(trace.get(t)==200 for t in holes)
                omitted+=emitted
                stamp=prev['sample_received']
                print('ticket gap',prev['ticket'],f['ticket'],'missing',len(holes),'board_200',emitted,
                      'previous_sample_age_ms',round((prev['ground_rx_ns']-stamp)/1e6,2) if stamp else None,
                      'next_index',f['batch_index'])
            if f['seq'] in ages:
                sections['first' if f['batch_index']==0 else 'middle'].append((
                    (f['ground_rx_ns']-prev['ground_rx_ns'])/1e6,ages[f['seq']],spans[f['ticket']],f['paced_ms']))
        prev=f
    for key,values in sections.items():
        print('section',key,len(values),'gap age send paced',*[quant(v) for v in zip(*values)])
    print('board_200_skipped',omitted)
    print('width',audit.Counter(f['ground_width'] for f in frames))

if __name__=='__main__':
    for name in sys.argv[1:] or ['M','N','O','P']:run(name)
