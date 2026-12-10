#!/usr/bin/env python3
"""Publish verified releases to RU static storage or the unchanged legacy Caddy storage."""
import argparse,base64,datetime,hashlib,json,os,re,shutil,stat,subprocess,tempfile,urllib.request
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
class InvalidSignature(RuntimeError):
 pass
def signed(raw,platform="windows-x64",public_key="update-public.pem"):
 envelope=json.loads(raw);payload=base64.b64decode(envelope['payload'],validate=True);signature=base64.b64decode(envelope['signature'],validate=True)
 with tempfile.TemporaryDirectory() as d:
  p=Path(d);(p/'payload').write_bytes(payload);(p/'signature').write_bytes(signature)
  verify=command('openssl','dgst','-sha256','-verify',str(inside(public_key)),'-signature',str(p/'signature'),str(p/'payload'),check=False)
  if verify.returncode:raise InvalidSignature((verify.stderr or verify.stdout or 'Invalid release signature')[-1600:])
 value=json.loads(payload)
 if value.get('schema')!=1 or value.get('platform')!=platform:raise RuntimeError('Invalid signed release platform')
 return value
def android_signed(raw,public_key='android-update-public.pem'):
 envelope=json.loads(raw)
 value=signed(raw,'android-arm64',public_key)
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
 if platform=='android' and ('payload' in data or 'signature' in data):
  try:
   data=android_signed(raw)
  except InvalidSignature:
   # The retired key authenticates only the installed feed for the downgrade check.
   previous='android-previous-update-public.pem'
   if not (HERE/previous).is_file():raise
   data=android_signed(raw,previous)
 current=data['build' if platform=='windows' else 'versionCode']
 if current>code or current==code and data['sha256'].lower()!=sha.lower():raise RuntimeError('Refusing a downgrade or modified existing build')
def atomic_copy(src,dst):
 dst.parent.mkdir(parents=True,exist_ok=True);temp=dst.with_name(dst.name+'.'+os.urandom(8).hex()+'.tmp')
 try:shutil.copyfile(src,temp);os.chmod(temp,0o644);os.replace(temp,dst)
 finally:temp.unlink(missing_ok=True)

def atomic_link(source, target):
 target.parent.mkdir(parents=True, exist_ok=True)
 temporary = target.with_name(target.name + '.' + os.urandom(8).hex() + '.tmp')
 try:
  os.link(source, temporary)
  os.replace(temporary, target)
 finally:
  temporary.unlink(missing_ok=True)

def verified_payload(root, relative, size, sha):
 path = root / relative
 try:
  info = path.lstat()
 except FileNotFoundError:
  return None
 if path.resolve() != path or not stat.S_ISREG(info.st_mode) or info.st_size != size:
  return None
 return path if digest(path).lower() == sha.lower() else None

def publish_ru(files, feeds, recover_from):
 import fcntl

 releases = (ROOT / 'releases').resolve(strict=True)
 current = ROOT / 'current'
 with (ROOT / '.publish.lock').open('a') as lock:
  fcntl.flock(lock, fcntl.LOCK_EX)
  old = current.resolve(strict=True)
  if not current.is_symlink() or old.parent != releases or not old.is_dir():
   raise RuntimeError('Install the RU server first')
  for _, path, platform, code, sha in feeds:
   existing = old / path
   newer(existing.read_bytes() if existing.exists() else None, platform, code, sha)

  # The plan lists each versioned payload before its stable download alias.
  recovered = {}
  if recover_from:
   if not re.fullmatch(r'release-\d{8}-\d{6}-[0-9a-f]{8}', recover_from):
    raise RuntimeError('Expected the failed release directory name after --recover-from')
   recovery = releases / recover_from
   if recovery == old or recovery.is_symlink() or not recovery.is_dir():
    raise RuntimeError('Recovery requires an existing inactive staging directory')
   for source, relative, sha in files:
    if source in recovered:
     continue
    payload = verified_payload(recovery, relative, source.stat().st_size, sha)
    if payload is None:
     raise RuntimeError('Missing or incomplete payload in recovery directory: ' + relative)
    recovered[source] = payload

  name = 'release-' + datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%d-%H%M%S')
  stage = releases / (name + '-' + os.urandom(4).hex())
  link = ROOT / ('current-' + os.urandom(4).hex())
  stage.mkdir()
  try:
   shutil.copytree(old, stage, copy_function=os.link, dirs_exist_ok=True)
   staged = {}
   for source, relative, sha in files:
    target = stage / relative
    if source in staged:
     atomic_link(staged[source], target)
    elif verified_payload(stage, relative, source.stat().st_size, sha) is None:
     if recover_from:
      atomic_link(recovered[source], target)
     else:
      atomic_copy(source, target)
    staged.setdefault(source, target)
   for source, relative, *_ in feeds:
    atomic_copy(source, stage / relative)
   if current.resolve(strict=True) != old:
    raise RuntimeError('The current release changed during staging')
   link.symlink_to(stage)
   os.replace(link, current)
  finally:
   link.unlink(missing_ok=True)
   if current.resolve() != stage:
    shutil.rmtree(stage, ignore_errors=True)
  print('RU release committed atomically; nginx reload was not needed. Previous release:', old)

def publish(legacy=False,fetch_missing=False,dry=False,platform_selection='all',recover_from=None):
 if recover_from and (legacy or dry or fetch_missing):
  raise RuntimeError('--recover-from requires an actual RU publish with the local bundle')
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
  publish_ru(files,feeds,recover_from)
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
 parser=argparse.ArgumentParser();parser.add_argument('action',choices=['publish','check']);parser.add_argument('--platform',choices=['android','windows','all'],required=True);parser.add_argument('--legacy',action='store_true');parser.add_argument('--fetch',action='store_true');parser.add_argument('--dry-run',action='store_true')
 parser.add_argument('--recover-from',metavar='RELEASE',help='reuse verified payloads from an inactive RU staging directory')
 a=parser.parse_args()
 if a.recover_from and a.action != 'publish':
  parser.error('--recover-from is only valid for publish')
 try:publish(a.legacy,a.fetch,a.dry_run,a.platform,a.recover_from) if a.action=='publish' else check(a.legacy,a.platform)
 except Exception as e:print('ERROR:',e);raise SystemExit(1)
