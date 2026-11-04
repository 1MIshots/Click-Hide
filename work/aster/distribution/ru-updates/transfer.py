import hashlib,urllib.request,time,os
def digest(p):
 h=hashlib.sha256()
 with p.open('rb') as f:
  for chunk in iter(lambda:f.read(1024*1024),b''):h.update(chunk)
 return h.hexdigest()

def fetch(item,dest):
 if dest.exists() and dest.stat().st_size==item['size'] and digest(dest)==item['sha256']:return
 dest.parent.mkdir(parents=True,exist_ok=True);partial=dest.with_name(dest.name+'.part')
 class SecureRedirect(urllib.request.HTTPRedirectHandler):
  def redirect_request(self,req,fp,code,msg,headers,newurl):
   if not newurl.startswith('https://'):raise RuntimeError('Refusing non-HTTPS redirect')
   return super().redirect_request(req,fp,code,msg,headers,newurl)
 opener=urllib.request.build_opener(urllib.request.ProxyHandler({}),SecureRedirect())
 # Exact, fixed HTTPS source. A redirect is accepted only by the TLS-verifying urllib handler.
 for attempt in range(3):
  try:
   received=partial.stat().st_size if partial.exists() else 0
   if received>item['size']:partial.unlink();received=0
   if received<item['size']:
    req=urllib.request.Request(item['source'],headers={'Range':f'bytes={received}-'} if received else {})
    with opener.open(req,timeout=30) as response:
     append=response.status==206 and received>0
     if append and response.headers.get('Content-Range')!=f"bytes {received}-{item['size']-1}/{item['size']}":raise RuntimeError('Invalid Content-Range')
     if not append:
      if response.status!=200:raise RuntimeError('Download HTTP '+str(response.status))
      received=0
     print('Downloading',dest.name,'from',received,'bytes',flush=True)
     deadline=time.monotonic()+7200;last=0
     with partial.open('ab' if append else 'wb') as output:
      while True:
       if time.monotonic()>deadline:raise TimeoutError('Download time limit')
       chunk=response.read(256*1024)
       if not chunk:break
       received+=len(chunk)
       if received>item['size']:raise RuntimeError('File size exceeded')
       output.write(chunk)
       if time.monotonic()-last>10:print(f"  {received}/{item['size']} bytes",flush=True);last=time.monotonic()
   if partial.stat().st_size!=item['size']:raise RuntimeError('Incomplete download')
   if digest(partial)!=item['sha256']:partial.unlink();raise RuntimeError('SHA-256 mismatch')
   os.chmod(partial,0o644);os.replace(partial,dest);return
  except (OSError,RuntimeError) as e:
   if attempt==2:raise
   print('Retry:',str(e),flush=True);time.sleep(2)

