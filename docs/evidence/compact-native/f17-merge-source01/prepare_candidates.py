from pathlib import Path
import hashlib
import json
import re

BASE = Path(__file__).parent


def replace_once(source, old, new):
    assert source.count(old) == 1, (old[:100], source.count(old))
    return source.replace(old, new, 1)


def resolve(name, choices):
    source = (BASE / (name + '.conflicted')).read_text(encoding='utf-8')
    matches = list(re.finditer(r'^<<<<<<< HEAD\n(.*?)^=======\n(.*?)^>>>>>>> origin/main\n', source, re.M | re.S))
    assert len(matches) == len(choices), (name, len(matches))
    for match, choice in reversed(list(zip(matches, choices))):
        ours, theirs = match.group(1, 2)
        replacement = ours if choice == 'ours' else theirs if choice == 'theirs' else ours + theirs if choice == 'both' else choice
        source = source[:match.start()] + replacement + source[match.end():]
    return source


editors = resolve('Editors.kt', ['both'])
editors = replace_once(editors, '''        SurfaceCard {
            Text(j.getString("name"));if(j.optBoolean("archived",false))Caption(tr("Archived · history retained","مؤرشفة · التاريخ محفوظ"))
            if(kind=="goals") {''', '''        if(kind=="goals") {''')
editors = replace_once(editors, '''            }else Text(money(current,currency)+" / "+money(allowance,currency))
        val historyLabel''', '''            }
        }
        val historyLabel''')
# Move the unchanged goal presentation into the shared card's successful calculation branch.
start = editors.index('        if(kind=="goals") {\n', editors.index('@Composable fun PlansPage'))
end = editors.index('        val historyLabel', start)
goal = editors[start:end]
assert goal.endswith('            }\n        }\n')
goal = goal[:-len('        }\n')]
goal = '\n'.join('    ' + line for line in goal.splitlines()).replace('            if(kind=="goals") {', '                if(kind=="goals") {', 1) + '\n'
editors = editors[:start] + editors[end:]
old = '            Text(if(kind=="budgets")tr("Spent: ","الإنفاق: ")+money(current,currency)else money(current,currency)+" / "+money(allowance,currency))\n'
editors = replace_once(editors, old, goal.rstrip() + 'else Text(tr("Spent: ","الإنفاق: ")+money(current,currency))\n')
# F17 qualifies budget buttons; keep the existing goal semantics and visible labels.
editors = replace_once(editors, 'modifier=Modifier.semantics { contentDescription=editLabel }', 'modifier=if(kind=="budgets")Modifier.semantics { contentDescription=editLabel }else Modifier')
editors = replace_once(editors, 'modifier=Modifier.semantics { contentDescription=archiveAction+": "+j.getString("name") }', 'modifier=if(kind=="budgets")Modifier.semantics { contentDescription=archiveAction+": "+j.getString("name") }else Modifier')
(BASE / 'Editors.kt').write_text(editors, encoding='utf-8', newline='\n')

producer = resolve('TalkBackKeyboardPhase.kt', ['both'])
(BASE / 'TalkBackKeyboardPhase.kt').write_text(producer, encoding='utf-8', newline='\n')

driver = resolve('run_talkback_qa.py', ['theirs', 'ours', 'ours', 'both', 'ours'])
driver = replace_once(driver, '    "budgets": "budgetsSummarySourceAndBackUseActualTalkBackKeyboardInFourModes",\n    "accessibility-rates": "ratesBodyAndBackUseActualReaderInFourModes",\n', '    "budgets": "budgetsSummarySourceAndBackUseActualTalkBackKeyboardInFourModes",\n')
driver = replace_once(driver, '"SaldoVault_FX_API36_20261028", "SaldoVault_UX01_Audit_API36"]', '"SaldoVault_FX_API36_20261028", "SaldoVault_Budgets_API36_20261029", "SaldoVault_UX01_Audit_API36"]')
driver = replace_once(driver, 'or control and code != 105:', 'or control and code not in (105, 106):')
driver = replace_once(driver, '*COMPACT_PHASES, \'accessibility-rates\'', '*COMPACT_PHASES, \'budgets\', \'accessibility-rates\'')
driver = replace_once(driver, 'len(METHODS) == 16 and len(set(METHODS.values())) == 16', 'len(METHODS) == 17 and len(set(METHODS.values())) == 17')
driver = replace_once(driver, '((106,True),(28,True),(1,False)', '((28,True),(1,False)')
# The merged producer uses Ctrl+Right for F17's last-item shortcut. Exercise it in the existing transaction tests.
driver = replace_once(driver, 'for code,control in ((106,False),(105,True)):', 'for code,control in ((106,False),(105,True),(106,True)):')
driver = replace_once(driver, '            script=transport.call_args.args[2]\n', '            assert transport.call_args.args[2] == "sh"\n            script=transport.call_args.kwargs["data"].decode("ascii")\n')
driver = replace_once(driver, '"languages", "categories", "fx") or args.phase.startswith', '"languages", "categories", "fx", "budgets") or args.phase.startswith')
old = '            # F15 covers two route origins and three quote dialogs per mode, with aggregate headroom for shared hosts.\n            limit = 3600 if args.phase == "accessibility" else 1800 if args.phase in ("compact-rates", "accessibility-secondary-dialogs") else 480 if args.phase in ("credit", "first-launch", "languages", "categories", "accessibility-focus", "accessibility-dialogs", "accessibility-rates", "accessibility-statistics", *COMPACT_PHASES) else 300\n'
assert driver.count(old) == 1
driver = driver.replace(old, '', 1)
limit = '    # Aggregate phase headroom is separate from the native 45s acknowledgement guard.\n    limit = 720 if args.phase == "budgets" else 3600 if args.phase == "accessibility" else 1800 if args.phase in ("compact-rates", "accessibility-secondary-dialogs") else 480 if args.phase in ("credit", "first-launch", "languages", "categories", "accessibility-focus", "accessibility-dialogs", "accessibility-rates", "accessibility-statistics", *COMPACT_PHASES) else 300\n'
driver = replace_once(driver, '    args.output_dir.mkdir(parents=True, exist_ok=False)\n', limit + '    args.output_dir.mkdir(parents=True, exist_ok=False)\n')
driver = replace_once(driver, '"serverSocket": (ADB_ENV or os.environ).get("ADB_SERVER_SOCKET"), "hardware": hardware.decode().strip(),', '"serverSocket": (ADB_ENV or os.environ).get("ADB_SERVER_SOCKET"), "phase": args.phase, "limitSeconds": limit, "hardware": hardware.decode().strip(),')
(BASE / 'run_talkback_qa.py').write_text(driver, encoding='utf-8', newline='\n')

receipt = json.loads((BASE / 'receipt.json').read_text(encoding='utf-8'))
goals_path = 'app/src/androidTest/java/com/saldovault/app/F18GoalsPhase.kt'
goals_raw = (Path(receipt['worktree']) / goals_path).read_bytes()
assert hashlib.sha256(goals_raw).hexdigest() == receipt['files'][goals_path]['working_sha256']
goals = goals_raw.decode('utf-8')
goals = replace_once(goals, 'onEdit={error("Presentation probe must not edit a goal")})', 'onEdit={error("Presentation probe must not edit a goal")},onEntry={error("Presentation probe must not open an entry")})')
(BASE / 'F18GoalsPhase.kt').write_text(goals, encoding='utf-8', newline='\n')
print('Prepared four merged source candidates; Ui.kt retained as caller reference')
