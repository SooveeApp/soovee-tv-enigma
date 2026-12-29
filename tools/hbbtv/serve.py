#!/usr/bin/env python3
"""An HbbTV page in the Mac's browser, with the same scripts as in the app: python3 tools/hbbtv/serve.py [host] [port] [sid] [name]
Then open http://localhost:8123/start/ - keys: arrows, Enter, Backspace, and r g y b for the colours."""
import http.server, json, os, re, subprocess, sys, urllib.parse

HOST = sys.argv[1] if len(sys.argv) > 1 else 'hbbtv.ceskatelevize.cz'
PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 8123
SID, NAME = (int(sys.argv[3]), sys.argv[4]) if len(sys.argv) > 4 else (257, 'CT1 HD')
ASSETS = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../app/src/main/assets/hbbtv')
AGENT = 'Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36 HbbTV/1.5.1 (;Soovee;SooveeTV;1;1;)'
STAND_IN = '''window.sooveeCalls=[];(function(){const c=(n)=>(...a)=>{sooveeCalls.push(n+' '+a.join(','));};
window.sooveeTv={channel:()=>JSON.stringify({onid:8395,sid:SID,name:'NAME',majorChannel:1}),picture:c('picture'),
suspend:c('suspend'),close:c('close'),show:c('show'),keys:c('keys'),open:(u)=>{sooveeCalls.push('open '+u);
location.href=u.replace(/^https?:\\/\\/HOST/,'');}};
const k={r:403,g:404,y:405,b:406,Backspace:461,ArrowLeft:37,ArrowUp:38,ArrowRight:39,ArrowDown:40,Enter:13};
for(const t of ['keydown','keyup'])window.addEventListener(t,(e)=>{if(e.isTrusted&&k[e.key]){e.preventDefault();e.stopImmediatePropagation();document.sooveeKey(t,k[e.key]);}},true);
document.documentElement.style.background='linear-gradient(#6fa3c9,#2f4a3a)';})();'''.replace('HOST', re.escape(HOST)).replace('SID', str(SID)).replace('NAME', NAME)


class Page(http.server.BaseHTTPRequestHandler):
    def answer(self, kind, body, code=200):
        self.send_response(code)
        self.send_header('Content-Type', kind)
        self.send_header('Content-Length', str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def asset(self, name):
        with open(os.path.join(ASSETS, name), 'rb') as f:
            return f.read()

    def do_GET(self):
        path = self.path.split('?')[0]
        if path == '/__soovee/hbbtv.js':
            return self.answer('text/javascript; charset=utf-8', STAND_IN.encode() + b'\n' + self.asset('hbbtv.js'))
        if path == '/__soovee/player.js':
            return self.answer('text/javascript; charset=utf-8', STAND_IN.encode() + b'\n' + self.asset('player.js'))
        if path == '/__soovee/player':
            return self.answer('text/html; charset=utf-8', self.asset('player.html').replace(b'<head>', b'<head><script src="/__soovee/player.js"></script>'))
        if path == '/__soovee/mpegts.js':
            return self.answer('text/javascript; charset=utf-8', self.asset('mpegts.js'))
        if path in ('/__soovee/kind', '/__soovee/stream'):
            return self.live(urllib.parse.parse_qs(urllib.parse.urlsplit(self.path).query)['u'][0], path.endswith('kind'))
        self.fetch([], None)

    def live(self, url, only_kind):
        """As HbbtvView's Live: a transport stream as it comes, nothing else."""
        got = subprocess.Popen(['curl', '-sL', '-A', AGENT, '--proto', '=http,https', '--', url], stdout=subprocess.PIPE)
        try:
            beginning = got.stdout.read(189)
            ts = len(beginning) == 189 and beginning[0] == beginning[188] == 0x47
            if only_kind or not ts:
                return self.answer('text/plain', b'ts' if ts else b'')
            self.send_response(200)
            self.send_header('Content-Type', 'video/mp2t')
            self.end_headers()
            self.wfile.write(beginning)
            while part := got.stdout.read1(65536):
                self.wfile.write(part)
        except (BrokenPipeError, ConnectionResetError):
            pass  # the page has had enough
        finally:
            got.kill()

    def do_POST(self):
        sent = self.rfile.read(int(self.headers.get('Content-Length') or 0))
        self.fetch(['--data-binary', '@-', '-H', 'Content-Type: ' + (self.headers.get('Content-Type') or 'text/plain')], sent)

    def fetch(self, more, sent):
        # The headers the page itself adds; the browser's own stay here.
        for name in self.headers:
            if name.lower() == 'authorization' or name.lower().startswith('x-') or name.lower() == 'range':
                more = more + ['-H', name + ': ' + self.headers[name]]
        got = subprocess.run(['curl', '-sL', '-m', '20', '-A', AGENT, '-w', '\n%{http_code} %{content_type}'] + more + ['--', 'http://' + HOST + self.path],
                             input=sent, capture_output=True).stdout
        body, _, tail = got.rpartition(b'\n')
        code, _, kind = tail.decode().partition(' ')
        if 'hbbtv' in kind or 'html' in kind:
            kind = kind.replace('application/vnd.hbbtv.xhtml+xml', 'application/xhtml+xml')
            body = re.sub(rb'(<head[^>]*>)', rb'\1<script type="text/javascript" src="/__soovee/hbbtv.js"></script>', body, count=1)
        if re.search('json|script|html', kind):  # the pages name themselves by the full address, which would leave this server
            for scheme in (b'http', b'https'):
                body = body.replace(scheme + b'://' + HOST.encode(), b'').replace(scheme + b':\\/\\/' + HOST.encode(), b'')
        self.answer(kind or 'application/octet-stream', body, int(code or 502) or 502)

    def log_message(self, form, *args):
        if ' 200 ' not in form % args:
            sys.stderr.write(form % args + '\n')


http.server.ThreadingHTTPServer(('127.0.0.1', PORT), Page).serve_forever()
