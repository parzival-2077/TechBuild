#!/usr/bin/env python3
"""Create a private local CA and a localhost TLS certificate. Never trust a CA automatically."""
import argparse
import os
from pathlib import Path
import subprocess
import tempfile


def configure(root):
    tls=root/'tls'
    tls.mkdir(mode=0o700,exist_ok=True)
    os.chmod(tls,0o700)
    key=tls/'ca.key';ca=tls/'ca.crt';leaf_key=tls/'localhost.key';leaf=tls/'localhost.crt'
    if key.exists()!=ca.exists():
        raise SystemExit('Неполная локальная CA. Восстановите пару tls/ca.key и tls/ca.crt из защищённой копии.')
    def run(*args):
        subprocess.run(['openssl',*map(str,args)],check=True,stdout=subprocess.DEVNULL,stderr=subprocess.PIPE)
    old_mask=os.umask(0o077)
    try:
        if not ca.exists():
            run('req','-x509','-newkey','rsa:3072','-nodes','-sha256','-days','3650','-subj','/CN=TechBuild Local CA',
                '-keyout',key,'-out',ca)
        if leaf.exists() and leaf_key.exists():
            fresh=subprocess.run(['openssl','x509','-checkend','2592000','-noout','-in',str(leaf)],stdout=subprocess.DEVNULL).returncode==0
            if fresh:
                run('verify','-CAfile',ca,leaf)
                print('Локальный TLS готов: https://localhost:8443')
                return
        with tempfile.TemporaryDirectory(dir=tls) as temp:
            temp=Path(temp)
            (temp/'extensions.cnf').write_text('basicConstraints=critical,CA:FALSE\nkeyUsage=critical,digitalSignature,keyEncipherment\nextendedKeyUsage=serverAuth\nsubjectAltName=DNS:localhost,IP:127.0.0.1,IP:::1\n')
            run('req','-newkey','rsa:3072','-nodes','-sha256','-subj','/CN=localhost','-keyout',temp/'localhost.key','-out',temp/'leaf.csr')
            run('x509','-req','-in',temp/'leaf.csr','-CA',ca,'-CAkey',key,'-set_serial',str(int.from_bytes(os.urandom(16),'big')),
                '-days','365','-sha256','-extfile',temp/'extensions.cnf','-out',temp/'localhost.crt')
            run('verify','-CAfile',ca,temp/'localhost.crt')
            os.replace(temp/'localhost.key',leaf_key);os.replace(temp/'localhost.crt',leaf)
        print('Локальный TLS создан: https://localhost:8443')
        print('Добавьте tls/ca.crt в доверенные сертификаты своей связки ключей; закрытые ключи никому не передавайте.')
    finally:
        os.umask(old_mask)


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--root',type=Path,default=Path(__file__).resolve().parent.parent)
    configure(parser.parse_args().root.resolve())
