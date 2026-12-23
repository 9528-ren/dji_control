"""Freeze the precision reference from internal validation, before field scoring."""
import json
from scripts.compare_small_eval import WORK


def main():
    frozen=json.loads((WORK/'frozen_selection.json').read_text());choices=[]
    for choice in frozen['choices']:
        threshold,metrics=max([(float(t),m) for t,m in choice['curve'].items() if m['precision']>=.9],
                              key=lambda item:item[1]['small_f2'])
        choices.append(dict(name=choice['name'],mode=choice['mode'],threshold=threshold,
                            metrics=metrics,weights_sha256=choice['weights_sha256']))
    path=WORK/'strict_selection.json'
    if path.exists():
        assert json.loads(path.read_text())['choices']==choices
    else:
        path.write_text(json.dumps(dict(policy='Internal validation precision>=0.90, maximum small-target F2, same frozen mode and weights.',choices=choices),indent=2))


if __name__=='__main__':
    main()
