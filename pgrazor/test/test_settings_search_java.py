"""Exercise the production settings-search catalogue without requiring an Android runtime."""
from pathlib import Path
import json, os, re, shutil, subprocess, tempfile, unittest

ROOT = Path(__file__).resolve().parents[1]


class SettingsSearchTests(unittest.TestCase):
    def source(self, *names):
        return '\n'.join((ROOT / f'src/dev/pgrazor/{name}.java').read_text(encoding='utf-8') for name in names)

    def test_every_automation_can_be_found(self):
        """The Automations tab is the only task list, and search explains each task."""
        tasks = [t.rstrip('*') for t in re.findall(r'^ +task\("[^"]+", (?:true|false), "([^"]+)"', self.source('AutomationPanel'), re.M)]
        self.assertEqual(len(tasks), len(set(tasks)))
        self.assertIn('new AutomationPanel.TaskList(', self.source('SettingsPanel'))
        for title in tasks:
            self.assertIn(f'put(DESCRIPTIONS, "{title}"', self.source('SettingsSearch'))

    def test_no_row_was_lost(self):
        """settings-rows.json lists the rows of the old settings screen, Automation popup and dock. Each must stay in the sheet.

        Remove a name there only when its feature goes, and change it only when the row gets a new name."""
        old = json.loads((ROOT / 'test/settings-rows.json').read_text(encoding='utf-8'))
        for group, names in (('settings', ('SettingsPanel', 'AutomationPanel')), ('tasks', ('AutomationPanel',)), ('home', ('QuickMenu',))):
            words = [w.rstrip('*') for w in re.findall(r'"((?:[^"\\]|\\.)*)"', self.source(*names))]
            words = set(words) | {w.split(': ')[0].rstrip(':') for w in words}
            self.assertEqual([row for row in old[group] if row not in words], [], group)

    def test_search_catalogue(self):
        home = Path(os.environ.get('JAVA_HOME', '')) / 'bin'
        suffix = '.exe' if os.name == 'nt' else ''
        javac = str(home / ('javac' + suffix)) if (home / ('javac' + suffix)).is_file() else shutil.which('javac')
        java = str(home / ('java' + suffix)) if (home / ('java' + suffix)).is_file() else shutil.which('java')
        if not javac or not java:
            self.skipTest('JDK required')
        with tempfile.TemporaryDirectory(prefix='pgrazor-settings-search-') as work:
            subprocess.run(
                [javac, '-encoding', 'UTF-8', '-d', work,
                 str(ROOT / 'src/dev/pgrazor/SettingsSearch.java'),
                 str(ROOT / 'test/SettingsSearchTest.java')],
                check=True, timeout=45)
            result = subprocess.run([java, '-cp', work, 'dev.pgrazor.SettingsSearchTest'],
                                    capture_output=True, text=True, timeout=20)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            self.assertIn('SettingsSearch', result.stdout)
            print(result.stdout.strip())
