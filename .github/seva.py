import http.server,json,re
N={};U={}
class H(http.server.BaseHTTPRequestHandler):
    def log_message(s,*a):pass
    def do_POST(s):
        b=s.rfile.read(int(s.headers.get('content-length') or 0));p=s.path;c=200;o=[]
        if '/auth/' in p:o={'access_token':'t'}
        elif 'office_rec_done' in p:o=[n for n in json.loads(b)['p_names'] if n in N]
        elif '/storage/' in p:
            k=p.split('/object/')[1];ok=re.fullmatch(r'office-rec/[A-Za-z0-9]{1,24}/[0-9]{1,19}-[0-9]{1,12}\.m4a',k)
            if k in U:c=400;o={'error':'Duplicate'}
            else:U[k]=len(b);open('up_'+k.split('/')[-1],'wb').write(b);print('@@SRV upload',k,len(b),b[4:8],bool(ok),flush=True)
        elif 'office_rec' in p:
            for r in json.loads(b):
                print('@@SRV row',r,'MARUDIO' if r['name'] in N else '',flush=True);N[r['name']]=r
        d=json.dumps(o).encode();s.send_response(c);s.send_header('content-length',str(len(d)));s.end_headers();s.wfile.write(d)
    do_GET=do_PATCH=do_POST
http.server.ThreadingHTTPServer(('0.0.0.0',8200),H).serve_forever()
