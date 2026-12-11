"""Pure candidate checks. No controller imports, Android tools, builds, or device I/O."""
import ast
import hashlib
import json
from pathlib import Path
import re
from types import SimpleNamespace

BASE = Path(__file__).parent
receipt = json.loads((BASE / 'receipt.json').read_text(encoding='utf-8'))
worktree = Path(receipt['worktree'])
checks = []


def passed(name):
    checks.append(name)


candidate_names = ('Editors.kt', 'TalkBackKeyboardPhase.kt', 'run_talkback_qa.py', 'F18GoalsPhase.kt')
for name in candidate_names:
    data = (BASE / name).read_bytes()
    assert not data.startswith(b'\xef\xbb\xbf')
    text = data.decode('utf-8')
    assert not re.search(r'^(<<<<<<<|=======|>>>>>>>)', text, re.M), name
passed('Four candidates are UTF-8 without BOM or conflict markers')

for destination, row in receipt['files'].items():
    assert hashlib.sha256((worktree / destination).read_bytes()).hexdigest() == row['working_sha256'], destination
    if 'stage1_sha256' in row:
        for stage in (1, 2, 3):
            original = BASE / (Path(destination).name + '.stage' + str(stage))
            assert hashlib.sha256(original.read_bytes()).hexdigest() == row[f'stage{stage}_sha256']
passed('All five scoped worktree originals and conflict-stage byte pins remain unchanged')

driver = (BASE / 'run_talkback_qa.py').read_text(encoding='utf-8')
tree = ast.parse(driver)
compile(tree, 'scripts/run_talkback_qa.py', 'exec')
root_tree = ast.parse((BASE / 'run_talkback_qa.py.stage2').read_text(encoding='utf-8'))
incoming_tree = ast.parse((BASE / 'run_talkback_qa.py.stage3').read_text(encoding='utf-8'))


def assignment(tree, name):
    return next(n.value for n in ast.walk(tree) if isinstance(n, ast.Assign) and any(isinstance(t, ast.Name) and t.id == name for t in n.targets))


methods = ast.literal_eval(assignment(tree, 'METHODS'))
method_keys = [ast.literal_eval(k) for k in assignment(tree, 'METHODS').keys]
assert len(method_keys) == len(set(method_keys)) == 17
assert methods == (ast.literal_eval(assignment(root_tree, 'METHODS')) | ast.literal_eval(assignment(incoming_tree, 'METHODS')))
passed('METHODS is the exact 17-phase union without duplicate keys')
arguments = [n.args[0].value for n in ast.walk(tree) if isinstance(n, ast.Call) and isinstance(n.func, ast.Attribute) and n.func.attr == 'add_argument' and n.args and isinstance(n.args[0], ast.Constant)]
assert len(arguments) == len(set(arguments))
avd_call = next(n for n in ast.walk(tree) if isinstance(n, ast.Call) and isinstance(n.func, ast.Attribute) and n.func.attr == 'add_argument' and n.args and isinstance(n.args[0], ast.Constant) and n.args[0].value == '--avd')
avd_choices = next(k.value for k in avd_call.keywords if k.arg == 'choices')
assert {'SaldoVault_CompactEntry_API36', 'SaldoVault_Budgets_API36_20261029', 'SaldoVault_UX01_Audit_API36'} <= {n.value for n in avd_choices.elts if isinstance(n, ast.Constant)}
passed('CLI options are unique and retain CompactEntry, budget, and audit AVD choices')

producer = (BASE / 'TalkBackKeyboardPhase.kt').read_text(encoding='utf-8')
root_producer = (BASE / 'TalkBackKeyboardPhase.kt.stage2').read_text(encoding='utf-8')
incoming_producer = (BASE / 'TalkBackKeyboardPhase.kt.stage3').read_text(encoding='utf-8')
assert producer.startswith(root_producer.rstrip()[:-1])
budget_method = incoming_producer[incoming_producer.index('    @Test fun budgetsSummarySourceAndBackUseActualTalkBackKeyboardInFourModes()'):].rstrip()[:-1].rstrip()
assert budget_method in producer
assert len(re.findall(r'@Test\s+fun\s+budgetsSummarySourceAndBackUseActualTalkBackKeyboardInFourModes', producer)) == 1
assert set(methods.values()) <= set(re.findall(r'@Test\s+fun\s+(\w+)', producer))
passed('Entire root TalkBack producer and exact incoming budget method are retained once; every phase resolves')

root_defs = {n.name: n for n in root_tree.body if isinstance(n, ast.FunctionDef)}
merged_defs = {n.name: n for n in tree.body if isinstance(n, ast.FunctionDef)}
changed = {'request_key', 'shortcut_script', 'main'}
for name, node in root_defs.items():
    if name not in changed:
        assert ast.dump(node, include_attributes=False) == ast.dump(merged_defs[name], include_attributes=False), name
passed('All root top-level functions except the three enumerated integration changes retain identical ASTs')

# Extract only the pure request parser. No imports or controller module execution.
namespace = {'KEYS': {21: 105, 22: 106, 66: 28}}
exec(compile(ast.Module(body=[merged_defs['request_key']], type_ignores=[]), '<pure request_key>', 'exec'), namespace)
parse = namespace['request_key']
assert parse(dict(runId='r', sequence=1, key=22, control=True), 'r', 0) == 106
for key, modifier in ((66, True), (22, 'yes'), (22, 1), (22, None)):
    try:
        parse(dict(runId='r', sequence=1, key=key, control=modifier), 'r', 0)
    except ValueError:
        pass
    else:
        raise AssertionError((key, modifier))
passed('Ctrl+Right is admitted; Ctrl+Enter and malformed modifiers refuse in the exact request parser')

limit_expr = assignment(tree, 'limit')
kernel_expr = assignment(tree, 'kernel_name')
for phase in methods:
    scope = {'args': SimpleNamespace(phase=phase), 'COMPACT_PHASES': ('compact', 'compact-privacy', 'compact-rates')}
    limit = eval(compile(ast.Expression(limit_expr), '<phase limit>', 'eval'), scope)
    expected = 720 if phase == 'budgets' else 3600 if phase == 'accessibility' else 1800 if phase in ('compact-rates', 'accessibility-secondary-dialogs') else 480 if phase in ('credit', 'first-launch', 'languages', 'categories', 'accessibility-focus', 'accessibility-dialogs', 'accessibility-rates', 'accessibility-statistics', *scope['COMPACT_PHASES']) else 300
    assert limit == expected, phase
    kernel = eval(compile(ast.Expression(kernel_expr), '<kernel name>', 'eval'), scope)
    expected_kernel = 'kernel-keys.log' if phase in ('languages', 'categories', 'fx', 'budgets') or phase.startswith('accessibility') else 'kernel-events.txt'
    assert kernel == expected_kernel, phase
assert sum(isinstance(n, ast.Assign) and any(isinstance(t, ast.Name) and t.id == 'limit' for t in n.targets) for n in ast.walk(tree)) == 1
passed('All 17 phase deadlines and trace names match their consumers, with one deadline assignment')

editors = (BASE / 'Editors.kt').read_text(encoding='utf-8')
root_editors = (BASE / 'Editors.kt.stage2').read_text(encoding='utf-8')
funding_start = root_editors.index('        val reviewFunding=')
funding_end = root_editors.index('        SurfaceCard', funding_start)
assert root_editors[funding_start:funding_end] in editors
for line in root_editors[root_editors.index('            if(kind=="goals") {', funding_end):root_editors.index('            LinearProgressIndicator', funding_end)].splitlines()[:-1]:
    assert line.strip() in editors, line
assert 'Math.subtractExact(allowance,current)' in editors
assert 'BudgetDetails(s,it,onEntry){details=null}' in editors
assert 'if(kind=="budgets")Modifier.semantics { contentDescription=editLabel }else Modifier' in editors
assert 'if(kind=="budgets")Modifier.semantics { contentDescription=archiveAction+": "+j.getString("name") }else Modifier' in editors
start = lambda text: text.index('@Composable fun PlansPage(')
end = lambda text: text.index('@Composable fun PlanEditor(')
without_plans = lambda text: text[:start(text)] + text[end(text):]
assert without_plans(editors).replace('import androidx.compose.ui.semantics.contentDescription\n', '') == without_plans(root_editors)
passed('Root funding guard, goal labels/accountless status and all source outside PlansPage are preserved')

callers = []
for parent in ('app', 'core'):
    for path in (worktree / parent).rglob('*.kt'):
        if 'build' in path.parts:
            continue
        if re.search(r'\bPlansPage\(', path.read_text(encoding='utf-8')):
            callers.append(path.relative_to(worktree).as_posix())
assert sorted(callers) == sorted(['app/src/main/java/com/saldovault/app/Editors.kt', 'app/src/main/java/com/saldovault/app/Ui.kt', 'app/src/androidTest/java/com/saldovault/app/F18GoalsPhase.kt'])
ui = (BASE / 'Ui.kt').read_text(encoding='utf-8')
assert 'PlansPage(state,model,route,{selectedId=null;editor=route},{selectedId=it;editor=route},{selectedId=it;editor="detail"})' in ui
goals = (BASE / 'F18GoalsPhase.kt').read_text(encoding='utf-8')
new_callback = ',onEntry={error("Presentation probe must not open an entry")}'
assert goals.count(new_callback) == 1
assert goals.replace(new_callback, '') == (worktree / 'app/src/androidTest/java/com/saldovault/app/F18GoalsPhase.kt').read_text(encoding='utf-8')
passed('Every PlansPage definition/caller is enumerated; copied-goal unexpected entry navigation fails explicitly')

result = {'status': 'passed', 'checks': checks, 'check_count': len(checks), 'candidate_sha256': {name: hashlib.sha256((BASE / name).read_bytes()).hexdigest() for name in candidate_names}, 'native_build_or_device_checks': 'not_run; coordinator-owned admission remains required'}
(BASE / 'static-checks.json').write_text(json.dumps(result, indent=2) + '\n', encoding='utf-8', newline='\n')
print(json.dumps(result, indent=2))
