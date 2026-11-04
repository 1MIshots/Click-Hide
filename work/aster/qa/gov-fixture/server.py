from http.server import HTTPServer, BaseHTTPRequestHandler
from pathlib import Path
from threading import Thread
root=Path(__file__).resolve().parent.parent
class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        payload=b'ClickHide controlled direct-path fixture'
        self.send_response(200);self.send_header('Content-Length',str(len(payload)));self.end_headers();self.wfile.write(payload)
        with (root/'gov-server-requests.txt').open('a',encoding='utf-8') as output:output.write(self.path+'\n')
        if self.path=='/stop':Thread(target=self.server.shutdown,daemon=True).start()
    def log_message(self,*args):pass
server=HTTPServer(('127.0.0.1',0),Handler)
(root/'gov-server-port.txt').write_text(str(server.server_port),encoding='ascii')
print('Controlled server port',server.server_port,flush=True)
server.serve_forever()
