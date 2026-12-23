"""Score the independently frozen precision reference using cached predictions."""
import json
from scripts.compare_small_eval import WORK,summarize


def main():
    choices=json.loads((WORK/'strict_selection.json').read_text())['choices']
    for choice in choices:
        name=choice['name'];mode=choice['mode'];threshold=choice['threshold']
        for dataset in ('field','independent'):
            folder=WORK/dataset/name
            rows=json.loads((folder/'frames.json').read_text())[mode]
            summary=json.loads((folder/'summary.json').read_text())
            result=dict(selection=choice,metrics=summarize(rows,threshold,mode))
            if dataset=='independent':
                result['outdoor']=summarize([r for r in rows if r['sequence']!='187'],threshold,mode)
            summary['strict_precision_reference']=result
            (folder/'summary.json').write_text(json.dumps(summary,indent=2))


if __name__=='__main__':
    main()
