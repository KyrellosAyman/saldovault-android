import ast,json,subprocess,sys,unicodedata
from pathlib import Path
if sys.flags.optimize:raise SystemExit('Refusing optimized validation')
r=Path.cwd();driver=r.parent/'toolchains/qa_ui_features.py';ev=r/'docs/evidence/acc03-reconciliation'
mode=sys.argv[1];assert mode in ['en-dark','en-light','ar-dark','ar-light']
call=lambda *a:subprocess.check_output([sys.executable,'-X','utf8',str(driver),*a],text=True,encoding='utf-8')
normal=lambda s:''.join(c for c in s if unicodedata.category(c)!='Cf')
for name,amount,key in [('ACC01 Cash','123.45 EGP','cash'),('ACC01 Euro','100.25 EUR','euro')]:
 stem=ev/f'row-{mode}-{key}-01';receipt=stem.with_suffix('.json');tree=stem.with_suffix('.txt');png=stem.with_suffix('.png')
 if receipt.exists():
  assert mode=='en-dark' and key=='cash' and tree.is_file() and png.is_file()
 else:
  receipt.write_text(call('tap-row',name),encoding='utf-8');tree.write_text(call('tree'),encoding='utf-8');call('screenshot',str(png))
 rows=[ast.literal_eval(s) for s in tree.read_text(encoding='utf-8-sig').splitlines()]
 texts=[normal(n['text']) for n in rows];assert name in texts and amount in texts,texts
 action=('استعادة الحساب' if mode.startswith('ar') else 'Restore account') if key=='euro' else ('أرشفة الحساب' if mode.startswith('ar') else 'Archive account')
 assert action in texts,texts
 assert json.loads(receipt.read_text(encoding='utf-8-sig'))['outsideAllText'] is True
 call('tap','تم' if mode.startswith('ar') else 'Done')
 print(json.dumps({'mode':mode,'account':name,'nativeAmount':amount,'rowOutsideAllText':True,'detailAction':action},ensure_ascii=False))
