import hashlib
import json
from pathlib import Path
import unittest

from skill import execution_prompt, execution_schema
from skill import prompts

ROOT = Path(__file__).resolve().parents[2] / 'prompts'


class TestPromptFiles(unittest.TestCase):
    def test_live_exports_load_from_project_prompt_files(self):
        for path in ROOT.glob('*.txt'):
            if path.name == 'skill-system.txt':
                continue
            name=path.stem.upper().replace('-','_')
            self.assertEqual(getattr(prompts,name),path.read_text(encoding='utf-8'))

    def test_reference_files_match_original_migration_checksums(self):
        reference=ROOT/'reference'
        manifest=json.loads((reference/'manifest.json').read_text())
        for name,spec in manifest['references'].items():
            data=(reference/name).read_bytes()
            self.assertEqual(len(data),spec['bytes'])
            self.assertEqual(hashlib.sha256(data).hexdigest(),spec['sha256'])

    def test_execution_schema_exposes_only_thirteen_executable_skills(self):
        nodes=execution_schema()['properties']['steps']['items']['anyOf']
        skills,actions=set(),set()
        for node in nodes:
            props=node['properties']
            if 'action' in props:
                actions.update(props['action']['enum'])
                self.assertIn('ids',node['required'])
            elif 'skill' in props:
                skills.update(props['skill']['enum'])
                self.assertIn('ids',node['required'])
                max_ids=1 if props['skill']['enum']==['flight_depart'] else 3
                self.assertEqual(props['ids']['maxItems'],max_ids)
            else:
                skills.add(props['op']['const'])
        self.assertEqual(len(skills),13)
        self.assertEqual(actions,{'takeoff','land','return_home','relative_move','rotate','hover','wait'})
        prompt=execution_prompt()
        self.assertTrue(prompt.startswith(prompts.SWARM_BASIC_PROMPT))
        self.assertTrue(prompt.endswith((ROOT/'skill-system.txt').read_text()))
        self.assertTrue(all(name in prompt for name in skills|actions))


if __name__=='__main__':
    unittest.main()
