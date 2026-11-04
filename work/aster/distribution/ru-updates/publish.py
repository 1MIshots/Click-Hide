#!/usr/bin/env python3
"""Publish verified releases to RU static storage or the unchanged legacy Caddy storage."""
import argparse,base64,datetime,hashlib,json,os,re,shutil,subprocess,tempfile,urllib.request
from pathlib import Path
from transfer import fetch,digest
HERE=Path(__file__).resolve().parent
PRIMARY='https://updates.click-hide.ru';LEGACY='https://click.cs2-stats.ru'
ROOT=Path('/srv/clickhide-updates');CONTAINER='tg-collection-game-caddy-1';OLDROOT='/data/clickhide-public'
def command(*args,check=True):
 r=subprocess.run(args,capture_output=True,text=True,timeout=180)
 if check and r.returncode:raise RuntimeError((r.stderr or r.stdout or 'Command failed')[-1600:])
 return r
def inside(name):
 p=(HERE/name).resolve()
 if not p.is_relative_to(HERE) or not p.is_file():raise RuntimeError('Missing or invalid bundle file: '+name)
 return p
def signed(raw,platform="windows-x64",public_key="update-public.pem"):
 envelope=json.loads(raw);payload=base64.b64decode(envelope['payload'],validate=True);signature=base64.b64decode(envelope['signature'],validate=True)
 with tempfile.TemporaryDirectory() as d:
  p=Path(d);(p/'payload').write_bytes(payload);(p/'signature').write_bytes(signature)
  command('openssl','dgst','-sha256','-verify',str(inside(public_key)),'-signature',str(p/'signature'),str(p/'payload'))
 value=json.loads(payload)
 if value.get('schema')!=1 or value.get('platform')!=platform:raise RuntimeError('Invalid signed release platform')
 return value
def android_signed(raw):
 envelope=json.loads(raw)
 value=signed(raw,'android-arm64','android-update-public.pem')
 for field in ('versionCode','versionName','apkUrl','sha256','size','minSdk','notes'):
  if field not in value or type(envelope.get(field)) is not type(value[field]) or envelope[field]!=value[field]:
   raise RuntimeError('Unsigned Android compatibility fields differ from the signature')
 return value
def preflight(legacy=False,fetch_missing=False,platform_selection='all'):
 plan=json.loads(inside('release.json').read_text());base=LEGACY if legacy else PRIMARY
 if plan.get('schema')!=1:raise RuntimeError('Invalid release plan')
 files=[];feeds=[]
 for platform,row in plan['platforms'].items():
  if platform not in ('android','windows'):raise RuntimeError('Unknown platform')
  if platform_selection!='all' and platform!=platform_selection:continue
  feed=inside(row['legacyManifest' if legacy else 'manifest']);data=signed(feed.read_bytes()) if platform=='windows' else android_signed(feed.read_bytes())
  if platform=='windows':
   version=data['version'];code=data['build'];expected=f'updates/windows/ClickHide-{version}-windows-x64.zip';url=data['url'];size=data['size'];sha=data['sha256'];feedpath='updates/windows/latest.json'
  else:
   version=data['versionName'];code=data['versionCode'];expected=f'updates/ClickHide-{version}-arm64-v8a.apk';url=data['apkUrl'];size=data['size'];sha=data['sha256'];feedpath='updates/latest.json'
  if not re.fullmatch(r'\d+\.\d+\.\d+',version) or type(code)!=int or code<1 or url!=base+'/'+expected:raise RuntimeError('Manifest version or origin mismatch')
  if not re.fullmatch(r'[a-fA-F0-9]{64}',sha) or not 10000<size<600*1024*1024:raise RuntimeError('Invalid size/hash')
  payload=HERE/row['file']
  if not payload.resolve().is_relative_to(HERE):raise RuntimeError('Invalid payload path')
  if not payload.exists() and fetch_missing:fetch({'source':PRIMARY+'/'+expected,'size':size,'sha256':sha},payload)
  payload=inside(row['file'])
  if payload.stat().st_size!=size or digest(payload).lower()!=sha.lower():raise RuntimeError('Payload hash mismatch: '+payload.name)
  files.append((payload,expected,sha));
  if platform=='android':files.append((payload,'updates/ClickHide-latest.apk',sha))
  feeds.append((feed,feedpath,platform,code,sha))
  if platform=='windows':
   setup=row['setup'];path='updates/windows/'+f'ClickHide-{version}-windows-x64-setup.exe';file=HERE/setup['file']
   if fetch_missing and not file.exists():fetch({'source':PRIMARY+'/'+path,'size':setup['size'],'sha256':setup['sha256']},file)
   file=inside(setup['file'])
   if file.stat().st_size!=setup['size'] or digest(file)!=setup['sha256']:raise RuntimeError('Setup hash mismatch')
   files.extend([(file,path,setup['sha256']),(file,'updates/windows/ClickHide-setup.exe',setup['sha256'])])
 if not feeds:raise RuntimeError('Selected platform is missing from release plan')
 return files,feeds
def newer(raw,platform,code,sha):
 if not raw:return
 data=signed(raw) if platform=='windows' else json.loads(raw)
 if platform=='android' and ('payload' in data or 'signature' in data):data=android_signed(raw)
 current=data['build' if platform=='windows' else 'versionCode']
 if current>code or current==code and data['sha256'].lower()!=sha.lower():raise RuntimeError('Refusing a downgrade or modified existing build')
def atomic_copy(src,dst):
 dst.parent.mkdir(parents=True,exist_ok=True);temp=dst.with_name(dst.name+'.'+os.urandom(8).hex()+'.tmp')
 try:shutil.copyfile(src,temp);os.chmod(temp,0o644);os.replace(temp,dst)
 finally:temp.unlink(missing_ok=True)
def publish(legacy=False,fetch_missing=False,dry=False,platform_selection='all'):
 files,feeds=preflight(legacy,fetch_missing,platform_selection)
 if dry:print('PASS files, ECDSA, hashes, versions and origins; no server changes');return
 if os.geteuid()!=0:raise RuntimeError('Run as root')
 if legacy:
  info=json.loads(command('docker','inspect',CONTAINER).stdout)[0]
  if not info['State']['Running'] or not info['Config']['Image'].startswith('caddy:'):raise RuntimeError('Existing Caddy not found')
  def execute(*args,check=True):return command('docker','exec','--user','0',CONTAINER,*args,check=check)
  backup='/data/clickhide-update-backups/'+datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%d-%H%M%S')
  for src,path,platform,code,sha in feeds:
   old=execute('cat',OLDROOT+'/'+path,check=False);newer(old.stdout if old.returncode==0 else None,platform,code,sha)
   if old.returncode==0:
    execute('mkdir','-p',str(Path(backup+'/'+path).parent));execute('cp',OLDROOT+'/'+path,backup+'/'+path)
  def upload(src,path):
   target=OLDROOT+'/'+path;temp=target+'.'+os.urandom(8).hex()+'.tmp';execute('mkdir','-p',str(Path(target).parent))
   command('docker','cp',str(src),CONTAINER+':'+temp);execute('chmod','644',temp)
   remote=execute('sha256sum',temp).stdout.split()[0]
   if remote!=digest(src):raise RuntimeError('Uploaded file hash mismatch')
   execute('mv','-f',temp,target)
  for src,path,_ in files:upload(src,path)
  for src,path,*_ in feeds:upload(src,path)
  print('Legacy feeds updated; Caddy configuration and other services were not changed.')
 else:
  current=ROOT/'current'
  if not current.is_symlink() or not current.resolve().is_relative_to(ROOT/'releases'):raise RuntimeError('Install the RU server first')
  old=current.resolve()
  for src,path,platform,code,sha in feeds:newer((old/path).read_bytes() if (old/path).exists() else None,platform,code,sha)
  stage=ROOT/'releases'/('release-'+datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%d-%H%M%S')+'-'+os.urandom(4).hex())
  shutil.copytree(old,stage,copy_function=os.link)
  for src,path,_ in files:atomic_copy(src,stage/path)
  for src,path,*_ in feeds:atomic_copy(src,stage/path)
  link=ROOT/('current-'+os.urandom(4).hex());link.symlink_to(stage);os.replace(link,current)
  print('RU release committed atomically; nginx reload was not needed. Previous release:',old)
def check(legacy=False,platform_selection='all'):
 base=LEGACY if legacy else PRIMARY
 opener=urllib.request.build_opener(urllib.request.ProxyHandler({}))
 plan=json.loads(inside('release.json').read_text())
 for platform,row in plan['platforms'].items():
  if platform_selection!='all' and platform!=platform_selection:continue
  path='updates/windows/latest.json' if platform=='windows' else 'updates/latest.json'
  with opener.open(urllib.request.Request(base+'/'+path,headers={'Cache-Control':'no-cache'}),timeout=20) as r:raw=r.read(131072)
  expected=inside(row['legacyManifest' if legacy else 'manifest']).read_bytes()
  if raw!=expected:raise RuntimeError('Public feed does not match bundle: '+platform)
  data=signed(raw) if platform=='windows' else android_signed(raw);url=data['url' if platform=='windows' else 'apkUrl']
  with opener.open(urllib.request.Request(url,headers={'Range':'bytes=0-1023'}),timeout=20) as r:
   if r.status!=206 or len(r.read(2048))!=1024:raise RuntimeError('Public Range check failed')
  print('PASS',platform,data['version' if platform=='windows' else 'versionName'],url)
if __name__=='__main__':
 parser=argparse.ArgumentParser();parser.add_argument('action',choices=['publish','check']);parser.add_argument('--platform',choices=['android','windows','all'],required=True);parser.add_argument('--legacy',action='store_true');parser.add_argument('--fetch',action='store_true');parser.add_argument('--dry-run',action='store_true');a=parser.parse_args()
 try:publish(a.legacy,a.fetch,a.dry_run,a.platform) if a.action=='publish' else check(a.legacy,a.platform)
 except Exception as e:print('ERROR:',e);raise SystemExit(1)
