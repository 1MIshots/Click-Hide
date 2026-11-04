#!/usr/bin/env python3
"""Publish the signed Windows feed through the existing Caddy; Android files are untouched."""
import argparse,base64,hashlib,json,re,shutil,subprocess,sys,tempfile,uuid
from pathlib import Path
from urllib.parse import urlsplit
from urllib.request import Request,urlopen
CONTAINER='tg-collection-game-caddy-1'
ROOT='/data/clickhide-public/updates/windows'
BASE='https://click.cs2-stats.ru/updates/windows/'
KEY=Path(__file__).with_name('update-public.pem')

def command(*args,check=True):
 result=subprocess.run(args,capture_output=True,text=True,timeout=180)
 if check and result.returncode:raise RuntimeError((result.stderr or result.stdout or 'Command failed').strip()[:1200])
 return result

def verify(raw):
 if len(raw)>65536:raise ValueError('Манифест слишком большой')
 obj=json.loads(raw);payload=base64.b64decode(obj['payload'],validate=True);signature=base64.b64decode(obj['signature'],validate=True)
 if not shutil.which('openssl'):raise RuntimeError('Не найден openssl')
 with tempfile.TemporaryDirectory(prefix='clickhide-verify-') as folder:
  p=Path(folder);(p/'payload').write_bytes(payload);(p/'signature').write_bytes(signature)
  result=command('openssl','dgst','-sha256','-verify',str(KEY),'-signature',str(p/'signature'),str(p/'payload'),check=False)
  if result.returncode:raise ValueError('Неверная подпись обновления')
 data=json.loads(payload)
 if data.get('schema')!=1 or data.get('platform')!='windows-x64':raise ValueError('Не Windows-манифест')
 version=data.get('version','');build=data.get('build')
 if not re.fullmatch(r'\d+\.\d+\.\d+(?:-[A-Za-z0-9.-]+)?',version) or type(build) is not int or build<1:raise ValueError('Неверная версия')
 name=f'ClickHide-{version}-windows-x64.zip'
 if data.get('url')!=BASE+name or not re.fullmatch(r'[a-f0-9]{64}',data.get('sha256','')):raise ValueError('Неверный адрес или SHA-256')
 if type(data.get('size')) is not int or not 10000<=data['size']<=600*1024*1024:raise ValueError('Неверный размер ZIP')
 return data,name

def digest(path):
 with path.open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()

def check():
 with urlopen(Request(BASE+'latest.json',headers={'Cache-Control':'no-cache'}),timeout=25) as response:raw=response.read(65537)
 data,_=verify(raw);print(f"HTTPS и подпись работают: Windows {data['version']}, сборка {data['build']}")
 return data

def publish(archive,manifest,dry=False,installer=None):
 data,name=verify(manifest.read_bytes())
 if archive.name!=name or archive.stat().st_size!=data['size'] or digest(archive)!=data['sha256']:raise ValueError('ZIP не соответствует подписанному манифесту')
 if installer is not None:
  if installer.name!=f"ClickHide-{data['version']}-windows-x64-setup.exe" or not installer.is_file() or not 10000<installer.stat().st_size<700*1024*1024:raise ValueError('Неверный установщик Windows')
 if dry:print(f"Проверка успешна: {name}, Windows build {data['build']}");return
 info=json.loads(command('docker','inspect',CONTAINER).stdout)[0]
 if not info.get('State',{}).get('Running') or not info.get('Config',{}).get('Image','').startswith('caddy:'):raise RuntimeError('Не найден работающий контейнер Caddy')
 if not any(m.get('Destination')=='/data' and m.get('Type') in ('volume','bind') for m in info.get('Mounts',[])):raise RuntimeError('У Caddy нет постоянного хранилища /data')
 def execute(*args,check=True):return command('docker','exec','--user','0',CONTAINER,*args,check=check)
 current=execute('cat',ROOT+'/latest.json',check=False)
 if current.returncode==0:
  old,_=verify(current.stdout.encode())
  if data['build']<old['build'] or data['build']==old['build'] and data['sha256']!=old['sha256']:raise ValueError('Для изменённого ZIP нужен новый Windows build')
 execute('mkdir','-p',ROOT)
 def upload(source,target):
  temporary=target+'.'+uuid.uuid4().hex+'.tmp'
  try:
   command('docker','cp',str(source),CONTAINER+':'+temporary);execute('chmod','644',temporary)
   if execute('sha256sum',temporary).stdout.split()[0]!=digest(source):raise RuntimeError('Ошибка проверки загруженного файла')
   execute('mv','-f',temporary,target)
  finally:execute('rm','-f',temporary,check=False)
 upload(archive,ROOT+'/'+name)
 if installer is not None:
  upload(installer,ROOT+'/'+installer.name)
  upload(installer,ROOT+'/ClickHide-setup.exe')
 if current.returncode==0:execute('cp',ROOT+'/latest.json',ROOT+'/latest.json.bak')
 upload(manifest,ROOT+'/latest.json')
 check();print('Windows-обновление опубликовано. Android-канал не изменялся.')

def main():
 p=argparse.ArgumentParser(description=__doc__);sub=p.add_subparsers(dest='action',required=True)
 pub=sub.add_parser('publish');pub.add_argument('archive',type=Path);pub.add_argument('manifest',type=Path);pub.add_argument('--dry-run',action='store_true');pub.add_argument('--installer',type=Path)
 sub.add_parser('check');a=p.parse_args()
 try:
  if a.action=='check':check()
  else:publish(a.archive.resolve(),a.manifest.resolve(),a.dry_run,a.installer.resolve() if a.installer else None)
 except Exception as e:print('ОШИБКА:',e,file=sys.stderr);return 1
 return 0
if __name__=='__main__':sys.exit(main())
