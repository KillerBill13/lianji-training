"""不依赖 Android 的检查。它不能代替 Kotlin 编译或 Android 设备测试。"""
from pathlib import Path
import ast, json, re, subprocess, sys, xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[1]
def read(p):return p.read_text(encoding="utf-8")
def decode(p):return json.loads(read(p))
for p in (root/'tools').glob('*.py'):ast.parse(read(p))
for p in (root/'app/src').rglob('*.xml'):ET.parse(p)
for p in list((root/'app/src').rglob("*.kt"))+list(root.rglob("*.kts")):
    if 'build' in p.relative_to(root).parts:continue
    src=read(p)
    # 仅做静态括号检查，去掉字符串与注释
    q=re.sub(r'"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|//[^\n]*|/\*[\s\S]*?\*/','',src)
    stack=[]
    for pos,char in enumerate(q):
        if char in '([{':stack.append(char)
        elif char in ')]}':
            assert stack and '([{'.index(stack.pop())==')]}'.index(char),(p,pos)
    assert not stack,(p,stack)
    assert 'TODO(' not in src and 'NotImplementedError(' not in src,p
a=root/'app/src/main/assets'
b=decode(a/'example.json')
extras=decode(a/'initial_templates.json')
def verify(pack,extra=()):
    ids={m['id'] for m in pack['moves']}
    assert len(ids)==len(pack['moves'])
    plan=pack['plan']
    for d in list(extra)+plan['days']+list(plan.get('patches',{}).values()):
        for x in d.get('items',[]):
            assert x['id'] in ids and 1<=x['sets']<=100 and 1<=x['lo']<=x['hi']<=86400 and 0<=x['rest']<=86400,x
    for x in plan.get('goals',[]):assert x['id'] in ids
    assert not set(pack)&{'logs','live','profiles'}
verify(b,extras)
assert len(b['plan']['days'])==4 and len(extras)==3
import tempfile, shutil
with tempfile.TemporaryDirectory() as tmp:
    tools=Path(tmp)/'tools'
    tools.mkdir()
    shutil.copy2(root/'tools/plan.py',tools)
    subprocess.run([sys.executable,str(tools/'plan.py')],check=True)
    x=decode(Path(tmp)/'lite24.json')
    verify(x)
    p=x['plan']
    days=[p['patches'].get(str(i),p['days'][i%len(p['days'])]) for i in range(168)]
    assert sum(h['rounds'] for h in p['phases'])*len(p['days'])==168
    assert [(i+1,d['test']) for i,d in enumerate(days) if d['test']]==[(151,1),(167,2)]
    assert all(not {v['id'] for v in d['items']}&{'ex40','ex45','ex46','ex47','ex48','ex49'} for d in days)
    assert [x['value'] for x in p['goals']]==[12,45,26,150,23]
    assert days[2]['title']=='体能与有氧' and days[4]['title']=='上肢容量'
    assert [d['title'] for d in days[:8]][3::4]==['休息日','休息日']
if (a/'catalog.json').exists():
    catalog=decode(a/'catalog.json')
    assert len(catalog)==len({m['id'] for m in catalog})>0
    assert all(m['id'].startswith('fed:') and 'images' not in m for m in catalog)
else:print('提示：未检测到 catalog.json，可运行 python3 tools/catalog.py build 生成。')
manifest=read(root/'app/src/main/AndroidManifest.xml')
assert 'foregroundServiceType="health"' in manifest and 'SYSTEM_ALERT_WINDOW' not in manifest
assert 'mediaPlayback' not in manifest
print('通过文本结构、XML、示例引用和 168 天日历检查。仍须运行 Gradle 和真机测试。')
