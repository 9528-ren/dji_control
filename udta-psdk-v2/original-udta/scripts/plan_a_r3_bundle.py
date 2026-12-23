"""Build and bind a candidate-specific TensorRT plan for independent replay only."""
import argparse
import base64
import hashlib
import json
from pathlib import Path
from scripts.plan_a_r3_dataset import ROOT,digest

OUT=ROOT/'output'


def candidate(folder):
    spec=json.loads((folder/'candidate.json').read_text())
    required={'primary','secondary','features','backbone','aux','head','half_features'}
    if set(spec['files'])!={name+'.onnx' for name in required}:
        raise ValueError('Incomplete R3 model set')
    for name,sha in spec['files'].items():
        if digest(folder/name)!=sha:
            raise ValueError('Corrupt file '+name)
    return digest(folder/'candidate.json')


def builder(folder,destination):
    key=candidate(folder)
    pre=(OUT/'plan_a_m3_20261215/payload.py').read_text().split('class LatestInput:')[0]
    code=(OUT/'r3_20261216/build.py').read_text().replace('emit(seconds=', 'emit(candidate=candidate,seconds=')
    with destination.open('x') as f:
        print(pre,'import base64', (OUT/'afod_20261215/common.py').read_text(),sep='\n',file=f)
        print('candidate=',repr(key),file=f)
        print("models={'backbone':base64.b64decode(%r)}"%base64.b64encode((folder/'backbone.onnx').read_bytes()),file=f)
        print(code,file=f)


def bind(folder,log):
    key=candidate(folder)
    with log.open() as f:
        rows=list(map(json.loads,f))
    row=rows[-1]
    if row.get('candidate')!=key or not row.get('engine'):
        raise ValueError('Build output does not belong to this candidate')
    raw=base64.b64decode(row['engine'],validate=True)
    if hashlib.sha256(raw).hexdigest()!=row['sha']:
        raise ValueError('Invalid plan digest')
    version=next(r['trt'] for r in rows if 'trt' in r)
    with (folder/'engine.plan').open('xb') as f:
        f.write(raw)
    with (folder/'binding.json').open('x') as f:
        json.dump(dict(candidate=key,engine=row['sha'],trt=version,offline_only=True),f)


def verify(folder):
    binding=json.loads((folder/'binding.json').read_text())
    if binding['candidate']!=candidate(folder) or digest(folder/'engine.plan')!=binding['engine']:
        raise ValueError('Model and engine mismatch')
    return binding


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('folder',type=Path)
    action=parser.add_mutually_exclusive_group()
    action.add_argument('--builder',type=Path)
    action.add_argument('--bind',type=Path)
    args=parser.parse_args()
    if args.builder:
        builder(args.folder,args.builder)
    else:
        if args.bind:
            bind(args.folder,args.bind)
        print(verify(args.folder))
