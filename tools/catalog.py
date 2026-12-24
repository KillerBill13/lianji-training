"""离线生成内置中文动作库 app/src/main/assets/catalog.json。仅使用 Python 3.10+ 标准库，不下载图片。"""
from pathlib import Path
import csv, json, argparse, hashlib, re, urllib.request
ROOT=Path(__file__).resolve().parents[1]
DATA=ROOT/'sources'
DATA.mkdir(exist_ok=True)
TAG='v1.1.0'
REV='583f22e'
URL=f'https://github.com/yuhonas/free-exercise-db/releases/download/{TAG}/exercises.json'
TSV=DATA/'zh.tsv'
RAW=DATA/'exercises.json'
PIN=DATA/'sha256.txt'
OUT=ROOT/'app/src/main/assets/catalog.json'
GEAR={'medicine ball':'药球','dumbbell':'哑铃','body only':'','bands':'弹力带','kettlebells':'壶铃',
'foam roll':'泡沫轴','cable':'龙门架','machine':'固定器械','barbell':'杠铃','exercise ball':'健身球',
'e-z curl bar':'曲杆','other':'其他器材',None:'器材待核'}
MUSCLES=dict(zip('abdominals|abductors|adductors|biceps|calves|chest|forearms|glutes|hamstrings|lats|lower back|middle back|neck|quadriceps|shoulders|traps|triceps'.split('|'),
'腹肌|髋外展肌|髋内收肌|肱二头肌|小腿|胸肌|前臂|臀肌|腘绳肌|背阔肌|下背|中背|颈部|股四头肌|肩部|斜方肌|肱三头肌'.split('|')))
ALIAS={'Pullups':'正握引体向上','Chin-Up':'反握引体向上','Pushups':'俯卧撑','Plank':'平板支撑',
'Barbell Bench Press - Medium Grip':'中握杠铃卧推','Goblet Squat':'高脚杯深蹲','Barbell Squat':'杠铃深蹲',
'Dumbbell Bench Press':'哑铃卧推','Barbell Deadlift':'杠铃硬拉','Burpee':'波比跳'}
FIELDS=['id','original','title','family','mode','gear','risk','step','note','checked']
def parse(raw):
    a=json.loads(raw)
    if not isinstance(a,list) or not a or len(a)>10000:raise ValueError("无效记录数")
    d={}
    for m in a:
        k=m['id']
        if not isinstance(k,str) or not 0<len(k)<160 or k in d:raise ValueError("标识冲突")
        if not isinstance(m.get('name'),str) or not isinstance(m['primaryMuscles'],list):raise ValueError(k)
        d[k]=m
    return d
def prepare(src=None):
    if TSV.exists() or RAW.exists() or PIN.exists():raise SystemExit('已存在校对表或快照。更新请另建工作树并比较差异。')
    if src: raw=Path(src).read_bytes()
    else:
        with urllib.request.urlopen(URL,timeout=45) as f:raw=f.read(12000001)
    if len(raw)>12000000:raise ValueError('文件超过预期')
    data=parse(raw)
    digest=hashlib.sha256(raw).hexdigest()
    RAW.write_bytes(raw)
    PIN.write_text(digest+'\n',encoding='utf-8')
    with TSV.open('w',encoding='utf-8',newline='') as f:
        w=csv.writer(f,delimiter='\t')
        w.writerow(FIELDS)
        for k,m in data.items():
            g=GEAR.get(m.get('equipment'),'器材待核')
            main=(m['primaryMuscles'] or [''])[0]
            family={'chest':'水平推','lats':'上肢拉','middle back':'上肢拉','abdominals':'核心',
                    'quadriceps':'膝主导','hamstrings':'髋主导','glutes':'髋主导','shoulders':'垂直推'}.get(main,'其他')
            mode='CARDIO' if m.get('category')=='cardio' else 'LOAD' if g in ('杠铃','哑铃','固定器械','龙门架','壶铃') else 'BODY'
            w.writerow([k,m['name'],ALIAS.get(m['name'],''),family,mode,g,'','1' if g=='哑铃' else '2.5','','0'])
    print('待校对',len(data),'来源',TAG,REV,'文件校验值',digest)
def build():
    raw=RAW.read_bytes()
    if hashlib.sha256(raw).hexdigest()!=PIN.read_text().strip():raise ValueError("原始快照已变更")
    data=parse(raw);records=[];seen=set();todo=[]
    with TSV.open(encoding='utf-8-sig',newline='') as f:
        for r in csv.DictReader(f,delimiter='\t'):
            k=r['id']
            if k in seen or k not in data or data[k]['name']!=r['original']:raise ValueError(k)
            seen.add(k)
            if r['checked']=='skip':continue
            if r['checked']!='1' or not re.search('[一-龥]',r['title']) or '待核' in r['gear']:
                todo.append(k);continue
            if r['mode'] not in ('LOAD','ASSIST','BODY','HOLD','CARDIO') or not .001<=float(r['step'])<=100:raise ValueError(k)
            muscles=' '.join(MUSCLES.get(x,'') for x in data[k]['primaryMuscles'])
            def tags(k):return [s.strip() for s in re.split('[,，]',r[k]) if s.strip()]
            records.append(dict(id='fed:'+k,title=r['title'],family=r['family'],mode=r['mode'],
                gear=tags('gear'),risk=tags('risk'),step=float(r['step']),note=r['note'],search=r['original']+' '+muscles))
    if todo or seen!=set(data) or not records:raise ValueError('未校对或缺失 '+str(len(todo)+len(set(data)-seen))+' 项 '+str(todo[:4]))
    OUT.parent.mkdir(parents=True,exist_ok=True)
    tmp=OUT.with_suffix('.tmp')
    tmp.write_text(json.dumps(records,ensure_ascii=False),encoding='utf-8');tmp.replace(OUT)
    print('已生成 catalog.json：收录',len(records),'项，跳过',len(data)-len(records),'项（不含图片）')
if __name__=='__main__':
    a=argparse.ArgumentParser()
    a.add_argument('command',choices=['prepare','build'])
    a.add_argument('--source',help='从已核验的发布版 JSON 读取')
    args=a.parse_args()
    if args.command=='prepare':prepare(args.source)
    else:build()
