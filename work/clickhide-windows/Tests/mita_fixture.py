"""Local QA fixture only. Run under WSL; never changes host routing or installs services."""
import http.server,json,os,signal,socket,subprocess,sys,tempfile,threading,time
from pathlib import Path
root=Path(__file__).resolve().parents[1]
mita=Path(sys.argv[1])
info=root/'qa/mita-info.json';countfile=root/'qa/mita-count.txt'
host=subprocess.check_output(['hostname','-I'],text=True).split()[0]
count=0
class Handler(http.server.BaseHTTPRequestHandler):
 def do_GET(self):
  global count
  count+=1;countfile.write_text(str(count));time.sleep(.075)
  self.send_response(204);self.end_headers()
 def do_HEAD(self):self.do_GET()
 def log_message(self,*a):pass
http=http.server.ThreadingHTTPServer(('0.0.0.0',0),Handler)
threading.Thread(target=http.serve_forever,daemon=True).start()
def port():
 with socket.socket() as s:s.bind(('0.0.0.0',0));return s.getsockname()[1]
tcp,udp=port(),port()
with tempfile.TemporaryDirectory(prefix='clickhide-mita-qa-') as directory:
 config=Path(directory)/'server.json'
 config.write_text(json.dumps(dict(listenIPAddress='0.0.0.0',portBindings=[dict(port=tcp,protocol='TCP'),dict(port=udp,protocol='UDP')],users=[dict(name='fixture-user',password='fixture-secret',allowPrivateIP=True)],egress=dict(rules=[dict(ipRanges=[host+'/32'],domainNames=[host],action='DIRECT')]),loggingLevel='ERROR')))
 env=dict(os.environ,MITA_CONFIG_JSON_FILE=str(config),MITA_UDS_PATH=directory+'/rpc.sock',MITA_INSECURE_UDS='1',HOME=directory)
 with (root/'qa/mita-fixture.log').open('w') as log:
  child=subprocess.Popen([str(mita),'run'],env=env,stdout=log,stderr=log)
  try:
   time.sleep(.8)
   if child.poll() is not None:raise RuntimeError('Mita fixture did not start')
   countfile.write_text('0');info.write_text(json.dumps(dict(host=host,tcp=tcp,udp=udp,http=http.server_port,pid=os.getpid())))
   signal.signal(signal.SIGTERM,lambda *_:sys.exit(0));signal.signal(signal.SIGINT,lambda *_:sys.exit(0))
   while child.poll() is None:time.sleep(.5)
  finally:
   child.terminate()
   try:child.wait(timeout=3)
   except subprocess.TimeoutExpired:child.kill();child.wait()
   http.shutdown();info.unlink(missing_ok=True)
