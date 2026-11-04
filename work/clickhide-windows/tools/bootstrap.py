"""Fetch pinned official SDK/cores into this workspace; no machine-wide installation."""
from pathlib import Path
import concurrent.futures,hashlib,json,shutil,urllib.request,zipfile
root=Path(__file__).resolve().parents[1]
cache=root/'tools/cache';cache.mkdir(exist_ok=True)
(root/'vendor').mkdir(exist_ok=True)
lock=json.loads((root/'tools/dependencies.lock.json').read_text())

def receive(pair):
 key,item=pair;p=cache/item['name'];algorithm='sha512' if key=='sdk' else 'sha256'
 def valid():
  if not p.is_file():return False
  with p.open('rb') as f:return hashlib.file_digest(f,algorithm).hexdigest()==item[algorithm]
 if not valid():
  print('Download',key,flush=True)
  with urllib.request.urlopen(item['url'],timeout=90) as response,p.with_suffix('.download').open('wb') as f:shutil.copyfileobj(response,f)
  p.with_suffix('.download').replace(p)
  if not valid():raise ValueError('Hash mismatch: '+key)
 if key=='sdk':
  target=root/'tools/dotnet'
  if not (target/'sdk'/item['version']).exists():
   print('Extract SDK',flush=True)
   with zipfile.ZipFile(p) as z:z.extractall(target)
 else:
  with zipfile.ZipFile(p) as z:
   members=[n for n in z.namelist() if n.lower().endswith(('.exe','.dll')) and ('amd64' not in n or key=='singbox')]
   for name in members:
    if Path(name).name.lower() not in {'sing-box.exe','libcronet.dll','wintun.dll','xray.exe','mieru.exe'}:continue
    dest=root/'vendor'/Path(name).name
    dest.write_bytes(z.read(name));print('Core',dest.name,flush=True)
 return key
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:list(pool.map(receive,lock.items()))
print('Pinned dependencies ready',flush=True)
