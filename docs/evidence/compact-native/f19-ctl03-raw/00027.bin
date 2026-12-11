"""Pure actual-current More oracle and CLI entry controls, with SDK/process denial."""
import sys
if sys.flags.optimize: raise SystemExit('QA assertions require normal Python')
sys.dont_write_bytecode = True
from pathlib import Path
from contextlib import ExitStack, redirect_stdout
from unittest.mock import patch
from copy import deepcopy
import importlib.util
import io
import json
import runpy
import subprocess
import xml.etree.ElementTree as ET

HOME = Path(__file__).parent
SOURCE = HOME.parent / 'compact-f19-baseline02.py'
CALLS = []


def deny(*args, **kwargs):
    CALLS.append(repr(args));raise AssertionError('No SDK/process action allowed')


with ExitStack() as stack:
    for name in ('Popen', 'run', 'call', 'check_call', 'check_output', 'getoutput', 'getstatusoutput'): stack.enter_context(patch.object(subprocess, name, side_effect=deny))
    spec = importlib.util.spec_from_file_location('f19_extra_target', SOURCE);m = importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
    start = ET.fromstring((m.c.BASE_EV / 'f03-gui07/start.xml').read_bytes())
    scroll = next(n for n in start.iter('node') if n.get('class') == 'android.widget.ScrollView')
    scroll.clear();scroll.attrib.update({'class': 'android.widget.ScrollView', 'package': m.PACKAGE, 'enabled': 'true'})
    for group, rows in m.GROUPS:
        for label in [group, *rows]: ET.SubElement(scroll, 'node', {'text': label, 'package': m.PACKAGE, 'enabled': 'true'})
    positive = ET.tostring(start);assert m.baseline(positive)['absentDestinations'] == m.ABSENT
    checks = []
    for name in ['missing-row', 'duplicate-row', 'row-order', 'foreign-content', *m.ABSENT]:
        tree = deepcopy(start);body = next(n for n in tree.iter('node') if n.get('class') == 'android.widget.ScrollView')
        if name == 'missing-row': body.remove(body[-1])
        elif name == 'duplicate-row': body.append(deepcopy(body[-1]))
        elif name == 'row-order': first = body[0];body.remove(first);body.append(first)
        elif name == 'foreign-content': body[-1].set('package', 'evil.app')
        else: ET.SubElement(tree, 'node', {'text': name, 'package': m.PACKAGE, 'enabled': 'true'})
        mutated = ET.tostring(tree);assert mutated != positive
        try: m.baseline(mutated)
        except AssertionError as error: checks.append({'name': name, 'failure': repr(error), 'intendedBytesChanged': True})
        else: raise AssertionError('Oracle admitted mutation: ' + name)
    with patch.object(sys, 'argv', [str(SOURCE), '--help']), redirect_stdout(io.StringIO()) as output:
        try: runpy.run_path(str(SOURCE), run_name='__main__')
        except SystemExit as error: assert error.code == 0
        else: raise AssertionError('Help did not exit')
    assert '--run-uuid' in output.getvalue() and not CALLS
    result = {'status': 'pass', 'controllerSha256': m.c.digest(SOURCE.read_bytes()), 'negativeChecks': checks,
        'importAndHelpExternalCalls': len(CALLS), 'helpExitCode': 0, 'syntheticMoreFixture': True, 'nativeAcceptance': False}
    with (HOME / 'extra-controls01.json').open('xb') as stream: stream.write((json.dumps(result, indent=2) + '\n').encode('utf-8'))
    print(json.dumps({'status': 'pass', 'negativeChecks': len(checks), 'externalCalls': 0, 'help': 'pass'}))
