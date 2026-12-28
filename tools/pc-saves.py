# Makes app/src/main/assets/pc-saves.tsv from Ludusavi's manifest.yaml: python3 -I tools/pc-saves.py manifest.yaml out.tsv
import yaml,json,sys,re,gzip
d=yaml.load(open(sys.argv[1],encoding='utf-8'),Loader=yaml.CSafeLoader)
out=[];n=0
for name,g in d.items():
    if not g: continue
    pats=set()
    for path,i in (g.get('files') or {}).items():
        i=i or {}
        if 'save' not in (i.get('tags') or ['save']): continue
        w=i.get('when') or []
        if w and not any(x.get('os') in (None,'windows') for x in w): continue
        m=re.match(r'<(base|root)>/(.+)$',path)
        if not m: continue
        p=m.group(2)
        if m.group(1)=='root':
            # <root>/steamapps/common/<game>/x ist the same as <base>/x
            q=re.match(r'(?:steamapps/common/)?<game>/(.+)$',p)
            if not q: continue
            p=q.group(1)
        if p in('**','*') or '..' in p.split('/'): continue
        pats.add(p)
    if not pats: continue
    ids=[]
    s=(g.get('steam') or {}).get('id');  
    if s: ids.append('steam:%d'%s)
    x=(g.get('gog') or {}).get('id')
    if x: ids.append('gog:%d'%x)
    for e in ((g.get('id') or {}).get('steamExtra') or []): ids.append('steam:%d'%e)
    for e in ((g.get('id') or {}).get('gogExtra') or []): ids.append('gog:%d'%e)
    out.append([name,ids,sorted(pats)])
t='\n'.join('\t'.join([re.sub(r'\s',' ',n),' '.join(i),*p]) for n,i,p in out)+'\n'
open(sys.argv[2],'w',encoding='utf-8').write(t)
print(len(d),len(out),len(t),len(gzip.compress(t.encode(),9)))
import collections
c=collections.Counter(m for _,_,p in out for q in p for m in re.findall(r'<[^>]+>',q)); print(c)
