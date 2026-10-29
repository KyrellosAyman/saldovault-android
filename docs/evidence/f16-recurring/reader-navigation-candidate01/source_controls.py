"""Host-only source-contract controls; no Kotlin/native navigation execution."""
import hashlib,json,re,sys
from pathlib import Path
if sys.flags.optimize:raise SystemExit('Run without -O: navigation source guards must remain enabled')
P=Path(__file__).resolve().parent
BASE=(P/'preimages/RecurringTalkBackPhase.kt').read_text(encoding='utf8')
PAIRS=json.loads((P/'replacements.json').read_bytes())

def validate(candidate):
    restored=candidate
    for old,new in reversed(PAIRS):
        assert restored.count(new)==1, 'Declared navigation delta differs'
        restored=restored.replace(new,old)
    assert restored==BASE, 'Undeclared native code changed'
    old_walk=BASE.split('    private fun walk(',1)[1].split('    private fun action(',1)[0]
    new_walk=candidate.split('    private fun walk(',1)[1].split('    private fun action(',1)[0]
    new_walk=new_walk.replace('goal:String,startBackwards:Boolean=false,predicate:','goal:String,predicate:').replace('var backwards=startBackwards','var backwards=false')
    assert old_walk==new_walk, 'Existing movement/event/deadline/origin logic changed'
    assert re.findall(r'walk\((\w+),startBackwards=true\)',candidate)==['advanced','pause']
    assert candidate.count('row.put("navigationRoutes",routes)')==1
    assert candidate.count('routes.put(collapseRoute)')==candidate.count('routes.put(pauseRoute)')==1
    assert 'val collapseStart=requireNotNull(focus())' in candidate and 'val pauseStart=requireNotNull(focus())' in candidate
    assert 'collapse.windowId==collapseStart.windowId&&collapse.stateDescription?.toString()==tr("Expanded","موسع")' in candidate
    assert 'pauseTarget.windowId==pauseStart.windowId' in candidate
    assert '},5000)' in new_walk and 'repeat(90)' in new_walk and '+180000' in new_walk

def run():
    candidate=(P/'RecurringTalkBackPhase.kt').read_text(encoding='utf8');validate(candidate)
    changes=[('default-forward','startBackwards:Boolean=false','startBackwards:Boolean=true'),
      ('optional-direction-used','var backwards=startBackwards','var backwards=false'),
      ('third-backward-caller','walk(dayLabel) {','walk(dayLabel,startBackwards=true) {'),
      ('finite-steps','repeat(90)','repeat(91)'),('finite-deadline','+180000','+360000'),
      ('event-budget','},5000)','},10000)'),('actual-event','source!=current&&source==focus()','source==focus()'),
      ('fresh-known-origin','val collapseStart=requireNotNull(focus())','val collapseStart=disclosure'),
      ('target-window','collapse.windowId==collapseStart.windowId&&',''),
      ('pause-target-window','pauseTarget.windowId==pauseStart.windowId','true'),
      ('role-state-oracle','node.isChecked==checked&&named(node,label)','named(node,label)'),
      ('manufactured-focus','trace.put(observation(next)','trace.put(observation(current!!)')]
    refused=[]
    for name,old,new in changes:
        assert old in candidate
        try:validate(candidate.replace(old,new,1))
        except AssertionError:refused.append(name)
        else:raise AssertionError('Invalid source mutation accepted: '+name)
    hashes=json.loads((P/'preimages-sha256.json').read_bytes())
    for name,digest in hashes.items():assert hashlib.sha256((P/'preimages'/name).read_bytes()).hexdigest()==digest
    root=P.parents[3]
    normal=json.loads((root/'docs/evidence/f16-recurring/recurring-reader-m10r02/normal/focus.json').read_bytes())
    large=json.loads((root/'docs/evidence/f16-recurring/recurring-reader-m10r02/large/focus.json').read_bytes())
    assert any(r.get('sequence')==111 and r['window']==16999 and any(n.get('text')=='Prepare future occurrences' for n in r['focusedSubtree']) for r in normal)
    assert any(r.get('sequence')==112 and r['window']==16999 and any(n.get('text')=='Edit schedule' for n in r['focusedSubtree']) for r in normal)
    assert any(r.get('sequence')==121 and any(n.get('text')=='Advanced schedule' for n in r['focusedSubtree']) for r in large)
    assert any(r.get('sequence')==125 and any(n.get('text')=='09:15' for n in r['focusedSubtree']) for r in large)
    print(json.dumps({'hostOnly':True,'sourceContractPass':True,'refusedMutations':refused,'declaredBackwardCallers':['advanced','pause'],'nativeNavigationExecution':False,'normalFourModeScopeUnchanged':'c92 reader /4b test /2c production'}))

if __name__=='__main__':run()
