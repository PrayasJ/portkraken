#!/usr/bin/env python3
"""Builds ports.json: the ports of list.json with the latest release of each, in the catalog's format.

Everything comes from each port's own GitHub releases. Of an APK, only the parts that say what it is
are read (its file list, manifest and signature). A port whose signature changed keeps its last entry
until someone looks at it; one whose APK has a game's own files in it is left out.

    tools/extra-ports/refresh.py            needs gh (signed in), openssl and the Android build tools
"""
import hashlib,io,json,os,re,struct,subprocess,sys,tempfile,urllib.request,zipfile,socket
from concurrent.futures import ThreadPoolExecutor
socket.setdefaulttimeout(40)
HERE=os.path.dirname(os.path.abspath(__file__)); ROOT=os.path.dirname(os.path.dirname(HERE))
OUT=os.path.join(ROOT,'app/src/main/assets/extra-ports.json')
SDK=os.environ.get('ANDROID_HOME') or os.path.expanduser('~/Android/Sdk')
AAPT=sorted(os.path.join(r,'aapt2') for r,_,f in os.walk(os.path.join(SDK,'build-tools')) if 'aapt2' in f)[-1]
UA={'User-Agent':'Mozilla/5.0'}
# A game's own program, its data or a font that may not be passed on.
NOT_THEIRS=re.compile(r'(\.exe|global-metadata\.dat|msgothic\.ttc|\.iso|\.gdi|\.chd|th\d+\.dat)$',re.I)
class Remote(io.RawIOBase):
    def __init__(s,url,size): s.u,s.n,s.p,s.c=url,size,0,{}
    def seekable(s):return True
    def readable(s):return True
    def tell(s):return s.p
    def seek(s,o,w=0): s.p=o if w==0 else (s.p+o if w==1 else s.n+o); return s.p
    B=1<<18
    def blk(s,i):
        if i not in s.c:
            a=i*s.B; r=urllib.request.Request(s.u,headers={**UA,'Range':f'bytes={a}-{min(a+s.B,s.n)-1}'})
            with urllib.request.urlopen(r,timeout=40) as x:
                if x.status!=206: raise IOError('no ranges')
                s.c[i]=x.read()
        return s.c[i]
    def read(s,n=-1):
        if n<0:n=s.n-s.p
        n=max(0,min(n,s.n-s.p)); o=b''
        while len(o)<n:
            q=s.p+len(o); b=s.blk(q//s.B); o+=b[q%s.B:q%s.B+n-len(o)]
        s.p+=n; return o
    def readinto(s,b): d=s.read(len(b)); b[:len(d)]=d; return len(d)
def signer(f,z):
    cd=z.start_dir; f.seek(cd-24); t=f.read(24)
    if t[8:]==b'APK Sig Block 42':
        size=struct.unpack('<Q',t[:8])[0]; f.seek(cd-size); b=f.read(size-24); i=0; ids={}
        while i<len(b):
            l=struct.unpack('<Q',b[i:i+8])[0]; k=struct.unpack('<I',b[i+8:i+12])[0]; ids[k]=b[i+12:i+8+l]; i+=8+l
        for k in(0x7109871a,0xf05368c0,0x1b93ad61):
            if k in ids:
                v=ids[k]; lp=lambda x,o:(x[o+4:o+4+struct.unpack('<I',x[o:o+4])[0]],o+4+struct.unpack('<I',x[o:o+4])[0])
                s,_=lp(v,0); s,_=lp(s,0); sd,_=lp(s,0); _,o=lp(sd,0); certs,_=lp(sd,o); c,_=lp(certs,0)
                return hashlib.sha256(c).hexdigest()
    m=[n for n in z.namelist() if re.match(r'META-INF/[^/]+\.(RSA|DSA|EC)$',n)]
    if m:
        p=subprocess.run(['openssl','pkcs7','-inform','DER','-print_certs'],input=z.read(m[0]),capture_output=True).stdout
        d=subprocess.run(['openssl','x509','-outform','DER'],input=p,capture_output=True).stdout
        return hashlib.sha256(d).hexdigest()
def look(r):
    try:
        q=subprocess.run(['gh','api',f"repos/{r['repo']}/releases?per_page=20"],capture_output=True,text=True,timeout=60)
        if q.returncode: r['error']=q.stderr.strip()[:100]; return r
        rel=[x for x in json.loads(q.stdout) if not x['draft'] and any(a['name'].lower().endswith('.apk') for a in x['assets'])]
        if not rel: r['error']='no apk'; return r
        rel.sort(key=lambda x:x['published_at'],reverse=True); x=rel[0]
        apks=[a for a in x['assets'] if a['name'].lower().endswith('.apk')]
        r['apks']=[a['name'] for a in apks]
        good=[a for a in apks if not re.search(r'armeabi|armv7|x86|32',a['name'],re.I)] or apks
        a=next((a for a in good if re.search('arm64|aarch64',a['name'])),good[0])
        r.update(tag=x['tag_name'],name=x['name'],at=x['published_at'],pre=x['prerelease'],asset=a['name'],url=a['browser_download_url'],size=a['size'],sha256=(a.get('digest') or '').replace('sha256:',''))
        f=Remote(a['browser_download_url'],a['size']); z=zipfile.ZipFile(f)
        r['signer']=signer(f,z)
        with tempfile.TemporaryDirectory() as t:
            p=os.path.join(t,'m.apk')
            with zipfile.ZipFile(p,'w') as o:
                o.writestr('AndroidManifest.xml',z.read('AndroidManifest.xml'))
                if 'resources.arsc' in z.namelist() and z.getinfo('resources.arsc').file_size<20e6: o.writestr(zipfile.ZipInfo('resources.arsc'),z.read('resources.arsc'))
            d=subprocess.run([AAPT,'dump','badging',p],capture_output=True,text=True).stdout
        g=lambda e:(re.search(e,d) or [None,None])[1]
        r['package']=g(r"package: name='([^']+)"); r['vc']=int(g(r"versionCode='(\d+)") or 0); r['min']=int(g(r"(?:minSdkVersion|sdkVersion):'(\d+)") or 0); r['label']=g(r"application-label:'([^']*)"); r['debuggable']='application-debuggable' in d
        r['perms']=re.findall(r"uses-permission: name='android\.permission\.([^']+)",d)
        r['abis']=sorted({n.split('/')[1] for n in z.namelist() if n.startswith('lib/') and n.count('/')>1})
        r['bad']=[n for n in z.namelist() if NOT_THEIRS.search(n)][:3]
        r['big']=[(i.filename,round(i.file_size/1e6,1)) for i in sorted(z.infolist(),key=lambda i:-i.file_size) if not i.filename.startswith('lib/') and not i.filename.endswith('.dex')][:8]
        r['nonlib']=round(sum(i.file_size for i in z.infolist() if not i.filename.startswith('lib/') and not i.filename.endswith('.dex'))/1e6)
    except Exception as e: r['error']=f'{type(e).__name__} {e}'[:120]
    return r

def entry(p,r):
    files=p.get('files'); text=[f"{p['game']} for Android."]
    text.append('You need your own copy of the game.' if files else 'Free: no other files needed.')
    if p.get('note'): text.append(p['note'])
    e=dict(id=p['id'],name=p['game'],game=p['game'],original_platform=p['platform'],type=p['type'],own=True,upstream='https://github.com/'+p['repo'],
        description=' '.join(text),genres=[p['genre']],requirements=dict(abi=r['abis'],min_sdk=r['min']),
        forks=[dict(repo=p['repo'],asset_pattern=r'(?i)\.apk$',package=r['package'],signer_sha256=r['signer'],history=[],
            release=dict(tag=r['tag'],name=r['name'] or r['tag'],published_at=r['at'],prerelease=r['pre'],notes_url=f"https://github.com/{p['repo']}/releases/tag/{r['tag']}",
                asset=dict(name=r['asset'],url=r['url'],size=r['size'],sha256=r['sha256'],abis=r['abis'],version_code=r['vc'])))])
    if files: e['assets']=[dict(id='files',label='Your copy of the game',manual=True,delivery=dict(mode='in_app_picker'),instructions_md=files+'.\n\nThe port asks for it when you open it.\n')]
    if p.get('steam'):
        a=f"https://shared.steamstatic.com/store_item_assets/steam/apps/{p['steam']}/"
        e['steam']=dict(appid=p['steam']); e['art']=dict(cover=a+'library_600x900.jpg',hero=a+'library_hero.jpg')
    return e
def main():
    ports=json.load(open(os.path.join(HERE,'list.json')))
    old={e['id']:e for e in json.load(open(OUT))['ports']} if os.path.exists(OUT) else {}
    with ThreadPoolExecutor(10) as ex: found=list(ex.map(lambda p:look(dict(repo=p['repo'])),ports))
    done=[]
    for p,r in zip(ports,found):
        was=old.get(p['id']); why=r.get('error')
        if not why and r['bad']: print('left out',p['repo'],'has',r['bad']); continue
        if not why and not(r.get('signer') and r.get('package') and r.get('sha256') and r.get('abis')): why='package, signature or checksum missing'
        if not why and was and was['forks'][0]['signer_sha256']!=r['signer']: why='SIGNATURE CHANGED, look at it by hand'
        if why:
            print('kept' if was else 'left out',p['repo'],why)
            if was: done.append(was)
            continue
        done.append(entry(p,r))
    json.dump(dict(schema_version=1,generated_at=__import__('datetime').datetime.now(__import__('datetime').timezone.utc).strftime('%Y-%m-%dT%H:%M:%SZ'),ports=done),open(OUT,'w'),ensure_ascii=False,indent=1)
    print(len(done),'ports')
if __name__=='__main__': main()
