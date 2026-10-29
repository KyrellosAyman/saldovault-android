"""Pure recurring switch-proof controls; actual old recording remains a retained RED."""
import copy
import hashlib
import json
from pathlib import Path
import sys

if sys.flags.optimize:
    raise SystemExit("Run without -O: role-proof controls must remain enabled")

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / "scripts"))
import run_talkback_qa as reader


def observation(values, editable=False):
    node = dict(parent=-1, depth=0, window=7, bounds="10 20 210 80", text=values[0], description=None,
        hint=None, state=None, error=None, **{"class": "android.widget.EditText" if editable else "android.widget.TextView"},
        role=None, enabled=True, clickable=editable, editable=editable, checkable=False, checked=False,
        selected=False, package=reader.PACKAGE, visible=True, accessibilityFocused=True)
    children = [dict(node, parent=0, depth=1, text=value, editable=False, clickable=False, accessibilityFocused=False)
                for value in values[1:]]
    return dict(node, native="synthetic control", focusedSubtree=[node, *children], subtreeComplete=True, expectedContent=list(values))


def proof(label, checked, actual, native_class=False):
    if native_class:
        row = observation([label]); node = row["focusedSubtree"][0]
        node.update({"class": "android.widget.Switch", "clickable": True, "checkable": True, "checked": checked})
        row.update(node); index = 0
    else:
        # Missing fields in the old recorder are synthetic new-schema controls, never retrospective native proof.
        row = copy.deepcopy(actual)
        for index, node in enumerate(row["focusedSubtree"]):
            node.update(package=reader.PACKAGE, visible=True, accessibilityFocused=index == 0)
        row["focusedSubtree"][0]["checked"] = checked
        row["focusedSubtree"][1]["text"] = label
        row.update(row["focusedSubtree"][0]); index = 4
        row["expectedContent"] = [label]
    row["switchProof"] = {"kind": "native-class" if native_class else "direct-role-proxy", "proxyIndex": index,
                          "label": label, "checked": checked}
    return row


def mode(actual, language="en", native_class=False):
    ar = language == "ar"
    values = [("المبلغ المسدد من القسط · EGP" if ar else "Actual installment paid · EGP", "75.00"),
              ("الفائدة الفعلية · EGP" if ar else "Actual interest · EGP", "0"),
              ("الرسوم الفعلية · EGP" if ar else "Actual fees · EGP", "0")]
    values += [(value,) for value in ["سداد جزئي · متأخر" if ar else "Partially paid · overdue",
               ("المتبقي: " if ar else "Remaining: ") + "\u206675 EGP\u2069",
               ("إجمالي النقد المسدد: " if ar else "Total cash paid: ") + "\u206675 EGP\u2069",
               "مطابقة مصروف بنكي" if ar else "Match a bank expense", "خيارات الجدول المتقدمة" if ar else "Advanced schedule",
               "موسع" if ar else "Expanded", "سبب التصحيح" if ar else "Correction reason",
               "اكتب سبب التصحيح، حتى ٥٠٠ حرف." if ar else "Enter a correction reason, up to 500 characters."]]
    rows = [observation(value, index < 3) for index, value in enumerate(values)]
    separate = "هذه معاملة أخرى مستقلة" if ar else "This was a separate payment"
    pause = "تجهيز الاستحقاقات القادمة" if ar else "Prepare future occurrences"
    sequence = [(separate, False), (separate, True), (separate, False), ("الاثنين" if ar else "Monday", True),
                ("الأربعاء" if ar else "Wednesday", True), (pause, True), (pause, False), (pause, True)]
    rows += [proof(label, checked, actual, native_class) for label, checked in sequence]
    return {"language": language, "observations": rows}


def run():
    source = ROOT / "docs/evidence/f16-recurring/recurring-reader-m10r01/normal/focus.json"
    actual = json.loads(source.read_bytes())[-1]
    assert actual["class"] == "android.view.View" and actual["class"] != "android.widget.Switch"
    assert actual["checkable"] and not actual["checked"]
    assert actual["focusedSubtree"][4]["role"] == "Switch"
    for language in ("en", "ar"):
        for native_class in (False, True): reader.validate_recurring_observations(mode(actual, language, native_class))
    base = mode(actual); failures = []
    def mutate(name, change):
        value = copy.deepcopy(base); row = value["observations"][-8]; change(value, row, row["focusedSubtree"])
        try: reader.validate_recurring_observations(value)
        except (AssertionError, KeyError, ValueError): failures.append(name)
        else: raise AssertionError("Invalid role proof admitted: " + name)
    mutate("wrong-role", lambda v,r,n:n[4].update(role="Button"))
    mutate("missing-proxy", lambda v,r,n:n.pop())
    mutate("nested-proxy", lambda v,r,n:n[4].update(parent=2,depth=2))
    mutate("duplicate-proxy", lambda v,r,n:n.append(copy.deepcopy(n[4])))
    mutate("foreign-window", lambda v,r,n:n[4].update(window=8))
    mutate("wrong-bounds", lambda v,r,n:n[4].update(bounds="0 0 1 1"))
    mutate("wrong-parent-state", lambda v,r,n:(n[0].update(checked=True),r.update(checked=True)))
    mutate("wrong-label", lambda v,r,n:n[1].update(text="Another control"))
    mutate("wrong-proxy-package", lambda v,r,n:n[4].update(package="foreign"))
    mutate("wrong-parent-package", lambda v,r,n:(n[0].update(package="foreign"),r.update(package="foreign")))
    mutate("wrong-parent-class", lambda v,r,n:(n[0].update({"class":"android.widget.Button"}),r.update({"class":"android.widget.Button"})))
    mutate("lost-focus", lambda v,r,n:(n[0].update(accessibilityFocused=False),r.update(accessibilityFocused=False)))
    mutate("hidden-parent", lambda v,r,n:(n[0].update(visible=False),r.update(visible=False)))
    for field, wrong in (("clickable",True),("editable",True),("checkable",True),("checked",True),("visible",False),("enabled",False)):
        mutate("proxy-"+field, lambda v,r,n,field=field,wrong=wrong:n[4].update({field:wrong}))
    mutate("nonleaf-proxy", lambda v,r,n:n.append(dict(n[1],parent=4,depth=2)))
    mutate("wrong-proof-kind", lambda v,r,n:r["switchProof"].update(kind="native-class"))
    mutate("wrong-proof-index", lambda v,r,n:r["switchProof"].update(proxyIndex=2))
    mutate("missing-state", lambda v,r,n:v["observations"].pop())
    mutate("wrong-state-sequence", lambda v,r,n:v["observations"].__setitem__(-1,copy.deepcopy(v["observations"][-2])))
    print(json.dumps({"passed":True,"actualOldClassRed":True,"actualFocusSha256":hashlib.sha256(source.read_bytes()).hexdigest(),
        "newSchemaPositiveControls":4,"refusedControls":failures,"retrospectiveNativeAcceptance":False,"deviceActions":0}))


if __name__ == "__main__": run()
