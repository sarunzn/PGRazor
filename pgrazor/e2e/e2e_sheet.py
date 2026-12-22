"""The sheet: its tabs and header, every row of the old screens, and its shape in landscape and with large text."""
import json
import re
import time
from pathlib import Path
from case import DialogCase
from e2e_buttons import R

ROWS = json.loads((Path(__file__).resolve().parents[1] / 'test/settings-rows.json').read_text(encoding='utf-8'))
PAGES = ('Move & map', 'Catch', 'Keep & transfer', 'Explore & items', 'Battle', 'Buddy, eggs & friends', 'Autopilot', 'App')
SECTIONS = {'Keep & transfer': ('More to keep', 'Keep for PvP', 'Evolve, then transfer'), 'Autopilot': ('Timer, alerts & more targets',),
            'App': ('Map buttons', 'Quick menu entries', 'Diagnostics')}
# Only a build with diagnostics shows these; test_no_row_was_lost checks them in the source.
DIAGNOSTIC = {'Sample camera (10s)', 'Capture catch/spin (60s)'}
CLOSE, BACK = 'Close PGRazor settings', 'Back to all settings'
SEARCH = re.compile('^Search settings by')


class SheetTests(DialogCase):
    def open(self, **flags):
        self.app.launch(openSettings=True, **flags); self.app.wait(SEARCH)

    def read(self):
        """All words of the open page, from top to bottom."""
        words, last = set(), None
        for _ in range(30):
            nodes = self.app.nodes()
            words |= {part.split(': ')[0].rstrip(':') for n in nodes for text in (n.text, n.desc) if text for part in text.split('\n')}
            seen = [(n.text, n.desc, n.box) for n in nodes]
            if seen == last:
                break
            last = seen
            self.app.swipe()
        return words

    # ---- basic
    def test_tabs(self):
        self.app.launch(); self.app.hold(R); self.app.wait('Quick switches')
        self.app.tap('Automations tab'); self.app.wait('Daily plan'); self.assertIsNone(self.app.find('Quick switches'))
        self.app.tap('Settings tab'); self.app.wait(SEARCH); self.assertIsNone(self.app.find('Daily plan'))
        self.app.tap('Home tab'); self.app.wait('Quick switches'); self.assertIsNone(self.app.find(SEARCH))

    def test_location_is_on_every_tab(self):
        self.open()
        for tab in ('Home tab', 'Automations tab', 'Settings tab'):
            with self.subTest(tab):
                self.app.tap(tab); time.sleep(.4)
                self.assertTrue(self.app.find(re.compile(r'^-?\d+\.\d+, -?\d+\.\d+$|^Location spoofing is off$')))

    def test_every_old_row_is_there(self):
        self.open(allGroups=True); found = self.read()
        for page in PAGES:
            self.app.tap('Settings tab'); self.app.tap(self.app.scroll_to(page)); self.app.wait(BACK)
            for section in SECTIONS.get(page, ()):
                self.app.tap(self.app.scroll_to(section)); time.sleep(.3)
            for _ in range(12):
                self.app.swipe(up=False)
            found |= self.read()
        self.app.tap('Automations tab'); found |= self.read()
        self.assertEqual([row for row in ROWS['settings'] + ROWS['tasks'] if row not in DIAGNOSTIC and row not in found and not any(w.startswith(row) for w in found)], [])

    def test_close_outside_and_reopen(self):
        self.open(); self.app.tap(CLOSE); self.app.wait_gone(SEARCH); self.app.wait(R)
        self.app.hold(R); self.app.wait('Quick switches'); self.app.press(450, 90); self.app.wait_gone('Quick switches')

    # ---- advanced
    def test_back_from_each_place(self):
        back = lambda: self.app.shell('input keyevent KEYCODE_BACK')
        self.open(); self.app.tap('Automations tab'); self.app.wait('Daily plan'); back(); self.app.wait_gone('Daily plan')
        self.open(); self.app.tap(self.app.scroll_to('Catch')); self.app.wait(BACK); back(); self.app.wait(SEARCH); back(); self.app.wait_gone(SEARCH)

    def test_task_search_goes_to_the_automations_tab(self):
        self.open(); self.app.tap(SEARCH); self.app.shell("input text 'medal'"); time.sleep(1)
        self.app.tap('Medal planner'); time.sleep(.8)
        self.assertTrue(self.app.find('Medal planner') and self.app.find('Shiny Sniper')); self.assertIsNone(self.app.find(BACK)); self.assertIsNone(self.app.find(SEARCH))

    def test_results_stay_above_the_keyboard(self):
        self.open(); self.app.tap(SEARCH); self.app.shell("input text 'cooldown'"); time.sleep(1)
        self.assertGreater(len([n for n in self.app.nodes() if n.has(re.compile('ooldown'))]), 1)

    def inside(self):
        """The close button and all tabs are on screen and the list still scrolls."""
        width, height = self.size
        self.app.launch(openSettings=True); self.app.wait(CLOSE); time.sleep(.5)
        for tab in ('Home tab', 'Automations tab', 'Settings tab'):
            with self.subTest(tab):
                for name in (tab, CLOSE):
                    left, top, right, bottom = self.app.find(name).box
                    self.assertTrue(left >= 0 and top >= 0 and right <= width and bottom <= height, (name, left, top, right, bottom))
                self.app.tap(tab); time.sleep(.4)
        self.app.tap(self.app.scroll_to('App')); self.app.wait(BACK); self.app.scroll_to('Join our Discord')

    def test_landscape(self):
        sensor = self.app.shell('settings get system accelerometer_rotation').strip()
        self.addCleanup(self.app.shell, f'settings put system user_rotation 0; sleep 2; settings put system accelerometer_rotation {sensor}')
        self.app.shell('settings put system accelerometer_rotation 0; settings put system user_rotation 1')
        time.sleep(2); self.size = (1600, 900); self.inside()

    def test_large_text(self):
        old = self.app.shell('settings get system font_scale').strip()
        self.addCleanup(self.app.shell, 'settings put system font_scale ' + (old if old != 'null' else '1.0'))
        self.app.shell('settings put system font_scale 1.5'); time.sleep(1); self.size = (900, 1600); self.inside()
