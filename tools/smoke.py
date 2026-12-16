#!/usr/bin/env python3
"""HTTP acceptance test against real PostgreSQL-backed deployment. Creates isolated records."""
import argparse
import concurrent.futures
import json
import os
import time
import urllib.error
import urllib.request
import uuid
import ssl

parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--url',default='https://localhost:8443')
parser.add_argument('--output',default='smoke-result.json')
parser.add_argument('--ca',default='tls/ca.crt')
args=parser.parse_args()
ssl_context=ssl.create_default_context(cafile=args.ca)

admin_email=os.environ.get('TEST_ADMIN_EMAIL')
admin_password=os.environ.get('TEST_ADMIN_PASSWORD')
if not admin_email or not admin_password:
    raise SystemExit('Задайте TEST_ADMIN_EMAIL и TEST_ADMIN_PASSWORD существующего администратора. Тест создаёт пользователей, товары и отменённые заказы.')
checks=[]
def api(method,path,body=None,token='',expected=200):
    payload=None if body is None else json.dumps(body).encode()
    headers={'Content-Type':'application/json','X-TechBuild-CSRF':'1'}
    if token:headers['Authorization']='Bearer '+token
    request=urllib.request.Request(args.url+'/api'+path,payload,headers,method=method)
    try:
        with urllib.request.urlopen(request,timeout=30,context=ssl_context) as response:
            status=response.status;content=response.read();ct=response.headers.get('Content-Type','')
    except urllib.error.HTTPError as e:
        status=e.code;content=e.read();ct=e.headers.get('Content-Type','')
    if status!=expected:raise AssertionError(f'{method} {path}: {status}, ожидалось {expected}: {content[:300]!r}')
    checks.append({'method':method,'path':path,'status':status})
    return json.loads(content) if 'json' in ct else content

consent={'personalDataConsent':True,'consentVersion':'2026-12-17.1','privacyVersion':'2026-12-17.1'}
stamp=uuid.uuid4().hex
api('POST','/auth/register',{'email':f'no-consent-{stamp}@example.invalid','password':uuid.uuid4().hex,'name':'Без согласия'},expected=400)
admin=api('POST','/auth/login',{'email':admin_email,'password':admin_password})['token']
# No default accounts. Unique registrations exercise real password hashing and JWT.
a=api('POST','/auth/register',{'email':f'smoke-{stamp}@example.invalid','password':uuid.uuid4().hex,'name':'Проверка A',**consent},expected=201)
b=api('POST','/auth/register',{'email':f'smoke-other-{stamp}@example.invalid','password':uuid.uuid4().hex,'name':'Проверка B',**consent},expected=201)
token=a['token']; other=b['token']
api('GET','/health')
api('GET','/products?size=100')
api('GET','/admin/users',token=token,expected=403)
api('POST','/admin/products',{'category':'cpu','name':'Запрещено','price':100},token=token,expected=403)
p=api('POST','/admin/products',{'category':'cpu','name':'Проверка транзакции '+stamp,'price':123456,'stock':2,'specs':{'socket':'AM5'}},admin,201)
id=p['id']
try:
    build=api('POST','/builds',{'name':'Проверка доступа','productIds':[id]},token,201)
    api('PUT',f"/builds/{build['id']}",{'name':'Чужая','productIds':[id]},other,404)
    api('DELETE',f"/builds/{build['id']}",token=other,expected=404)
    pdf=api('GET',f"/builds/{build['id']}/pdf",token=token)
    assert pdf.startswith(b'%PDF-')
    api('PUT','/cart',{'productId':id,'quantity':2},token)
    body={'recipient':'Проверка','phone':'+79000000000','address':'Проверочный адрес 1','requestId':uuid.uuid4().hex}
    order=api('POST','/orders',body,token,201)
    repeat=api('POST','/orders',body,token,201)
    assert order['id']==repeat['id']
    assert order['total']==246912
    assert api('GET',f'/products/{id}')['stock']==0
    # A later price change must not affect snapshots of an already created order.
    api('PUT',f'/admin/products/{id}',dict(p,price=200000,stock=0),admin)
    own_orders=api('GET','/orders',token=token)
    assert next(o for o in own_orders if o['id']==order['id'])['total']==246912
    api('POST',f"/orders/{order['id']}/cancel",token=other,expected=404)
    api('POST',f"/orders/{order['id']}/cancel",token=token)
    api('POST',f"/orders/{order['id']}/cancel",token=token)
    assert api('GET',f'/products/{id}')['stock']==2
    # Race for the final unit: exactly one checkout succeeds, and stock never goes negative.
    api('PUT',f'/admin/products/{id}',dict(p,price=123456,stock=1),admin)
    api('PUT','/cart',{'productId':id,'quantity':1},token)
    api('PUT','/cart',{'productId':id,'quantity':1},other)
    def race(t):
        request=urllib.request.Request(args.url+'/api/orders',json.dumps(dict(body,requestId=uuid.uuid4().hex)).encode(),{'Content-Type':'application/json','X-TechBuild-CSRF':'1','Authorization':'Bearer '+t},method='POST')
        try:
            with urllib.request.urlopen(request,timeout=30,context=ssl_context) as r:return r.status,json.loads(r.read()),t
        except urllib.error.HTTPError as e:return e.code,json.loads(e.read()),t
    with concurrent.futures.ThreadPoolExecutor(2) as pool:results=list(pool.map(race,[token,other]))
    assert sorted(r[0] for r in results)==[201,409],results
    assert api('GET',f'/products/{id}')['stock']==0
    for status,result,t in results:
        if status==201:api('POST',f"/orders/{result['id']}/cancel",token=t)
    # Blocking a user revokes the session immediately.
    api('PUT',f"/admin/users/{b['user']['id']}",dict(b['user'],active=False),admin)
    api('GET','/me',token=other,expected=401)
    api('DELETE',f"/builds/{build['id']}",token=token)
finally:
    api('DELETE',f'/admin/products/{id}',token=admin)
    for account in [a,b]:
        u=account['user'];api('PUT',f"/admin/users/{u['id']}",dict(u,active=False),admin)
report={'status':'passed','checks':checks,'created_record_suffix':stamp,'note':'Проверочные аккаунты отключены, товар архивирован; заказы сохранены для аудита'}
with open(args.output,'w') as f:json.dump(report,f,ensure_ascii=False,indent=2)
print(f'Пройдено {len(checks)} HTTP-проверок. Отчёт: {args.output}')
