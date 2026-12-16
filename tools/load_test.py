#!/usr/bin/env python3
"""Measure API latency with real authenticated concurrent users; no fake responses."""
import argparse
import concurrent.futures
import json
import statistics
import threading
import time
import urllib.error
import urllib.request
import ssl

p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--url',default='https://localhost:8443');p.add_argument('--users',type=int,default=200);p.add_argument('--iterations',type=int,default=10);p.add_argument('--tokens',required=True,help='JSON-массив JWT разных существующих пользователей');p.add_argument('--output',default='load-result.json')
p.add_argument('--ca',default='tls/ca.crt')
a=p.parse_args()
ssl_context=ssl.create_default_context(cafile=a.ca)
tokens=json.load(open(a.tokens))
if not 1<=a.users<=1000 or a.iterations<1 or len(tokens)<a.users or len(set(tokens[:a.users]))<a.users:raise SystemExit('Нужен отдельный JWT для каждого пользователя; users: 1..1000, iterations>=1')
barrier=threading.Barrier(a.users)
def worker(index):
    times=[];errors=[];barrier.wait()
    for i in range(a.iterations):
        path=['/products?size=24','/categories','/builds','/orders','/me'][i%5]
        start=time.perf_counter()
        try:
            req=urllib.request.Request(a.url+'/api'+path,headers={'Authorization':'Bearer '+tokens[index]})
            with urllib.request.urlopen(req,timeout=15,context=ssl_context) as response:response.read();assert response.status==200
        except Exception as e:errors.append(str(e))
        times.append((time.perf_counter()-start)*1000)
    return times,errors
start=time.perf_counter()
with concurrent.futures.ThreadPoolExecutor(a.users) as pool:results=list(pool.map(worker,range(a.users)))
elapsed=time.perf_counter()-start
times=sorted(t for r,_ in results for t in r);errors=[e for _,r in results for e in r]
report={'users':a.users,'requests':len(times),'elapsed_seconds':elapsed,'throughput_rps':len(times)/elapsed,'mean_ms':statistics.mean(times),'p95_ms':times[min(len(times)-1,int(len(times)*.95))],'max_ms':max(times),'errors':errors,'api_2s_passed':not errors and max(times)<=2000,'browser_first_load':'Требует измерения браузером; этот тест измеряет только API'}
with open(a.output,'w') as f:json.dump(report,f,ensure_ascii=False,indent=2)
print(json.dumps(report,ensure_ascii=False,indent=2))
raise SystemExit(0 if report['api_2s_passed'] else 1)
