#!/usr/bin/env python3
"""Verify the actual local TLS chain, redirect and deployed backend/frontend versions."""
import argparse
import json
from pathlib import Path
import ssl
import subprocess
import urllib.error
import urllib.request

root=Path(__file__).resolve().parent.parent
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--url');parser.add_argument('--ca',type=Path,default=root/'tls/ca.crt')
args=parser.parse_args()
config=json.loads(subprocess.check_output(['docker','compose','config','--format','json'],cwd=root,text=True))
origin=args.url or config['services']['web']['environment']['PUBLIC_ORIGIN']
if not origin.startswith('https://'):raise SystemExit('Ожидается HTTPS URL')
context=ssl.create_default_context(cafile=str(args.ca))
with urllib.request.urlopen(origin+'/api/health',context=context,timeout=15) as response:
    health=json.load(response)
    assert health['status']=='ok' and health['version']=='2026.12.17.1',health
    assert response.headers.get('Strict-Transport-Security'),'Нет заголовка HSTS'
with urllib.request.urlopen(origin+'/',context=context,timeout=15) as response:
    html=response.read().decode()
    assert '2026.12.17.1' in html and 'techbuild-v7.js' in html,'Клиент не обновился'
class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,*args,**kwargs):return None
http_address=subprocess.check_output(['docker','compose','port','web','80'],cwd=root,text=True).strip()
try:
    urllib.request.build_opener(NoRedirect).open('http://'+http_address+'/api/health',timeout=15)
    raise AssertionError('HTTP должен перенаправлять на HTTPS')
except urllib.error.HTTPError as error:
    assert error.code==308,error.code
    assert error.headers['Location']==origin+'/api/health',error.headers['Location']
print('HTTPS: цепочка сертификата, имя сервера, HSTS, перенаправление и версии сервера/клиента проверены.')
