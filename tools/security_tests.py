#!/usr/bin/env python3
"""Run integration tests against a disposable PostgreSQL container, never the application's DB."""
import os
from pathlib import Path
import secrets
import subprocess
import time
import uuid

root=Path(__file__).resolve().parent.parent
name='techbuild-security-'+uuid.uuid4().hex[:12]
env=os.environ.copy();env['POSTGRES_PASSWORD']=secrets.token_urlsafe(32)
started=False
try:
    subprocess.run(['docker','run','--rm','-d','--name',name,'-p','127.0.0.1::5432','-e','POSTGRES_USER=techbuild','-e','POSTGRES_DB=security_tests','-e','POSTGRES_PASSWORD','postgres:16-alpine'],env=env,check=True,stdout=subprocess.DEVNULL)
    started=True
    for _ in range(120):
        if subprocess.run(['docker','exec',name,'pg_isready','-U','techbuild','-d','security_tests'],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL).returncode==0:break
        time.sleep(0.25)
    else:raise RuntimeError('Тестовая PostgreSQL не запустилась')
    port=subprocess.check_output(['docker','port',name,'5432/tcp'],text=True).strip().rsplit(':',1)[1]
    env.update(TEST_DB_URL='jdbc:postgresql://127.0.0.1:'+port+'/security_tests',TEST_DB_USER='techbuild',TEST_DB_PASSWORD=env.pop('POSTGRES_PASSWORD'))
    subprocess.run(['sh','gradlew',':backend:securityIntegrationTest','--rerun-tasks','--console=plain'],cwd=root,env=env,check=True)
finally:
    if started:subprocess.run(['docker','rm','-f',name],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
