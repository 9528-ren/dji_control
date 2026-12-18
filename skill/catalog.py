"""Closed-schema helpers shared by planning and execution."""
import math


def call_nodes_for(catalog):
    return [
        {'type': 'object', 'properties': {
            'skill': {'type': 'string', 'enum': [name]},
            'args': {'type': 'object', 'properties': spec['fields'],
                     'required': spec.get('required', []), 'additionalProperties': False},
        }, 'required': ['skill', 'args'], 'additionalProperties': False}
        for name, spec in catalog.items()
    ]


def valid_catalog_call(catalog, step):
    if (not isinstance(step, dict) or step.keys() != {'skill', 'args'}
            or not isinstance(step['skill'], str) or step['skill'] not in catalog):
        return False
    args, spec = step['args'], catalog[step['skill']]
    if (not isinstance(args, dict) or not args.keys() <= spec['fields'].keys()
            or not set(spec.get('required', [])) <= args.keys()):
        return False
    for key, value in args.items():
        field = spec['fields'][key]
        kind = field['type']
        if kind == 'boolean':
            if type(value) is not bool:
                return False
        elif kind in ('integer', 'number'):
            if type(value) not in ((int,) if kind == 'integer' else (int, float)):
                return False
            try:
                if not math.isfinite(value):
                    return False
            except OverflowError:
                return False
            if ('minimum' in field and value < field['minimum']
                    or 'maximum' in field and value > field['maximum']
                    or 'exclusiveMaximum' in field and value >= field['exclusiveMaximum']):
                return False
        else:
            return False
        if 'enum' in field and value not in field['enum']:
            return False
    return True
