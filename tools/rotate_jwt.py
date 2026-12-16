#!/usr/bin/env python3
"""Rotate the signing key atomically. Keep previous keys until every old access token expires."""
import argparse
import json
import os
from pathlib import Path
import re
import secrets
import tempfile
import time


def rotate(path,drop_previous=False):
    data=path.read_text()
    def value(key,default=''):
        m=re.search(r'^'+re.escape(key)+r'=(.*)$',data,re.M)
        return m.group(1).strip().strip("'\"") if m else default
    current=value('JWT_SECRET');kid=value('JWT_KEY_ID','initial')
    if len(current)<32:raise ValueError('В .env отсутствует действующий JWT_SECRET')
    old=json.loads(value('JWT_PREVIOUS_KEYS','{}') or '{}')
    if not isinstance(old,dict):raise ValueError('JWT_PREVIOUS_KEYS должен быть объектом JSON')
    if not re.fullmatch(r'[A-Za-z0-9_-]{1,60}',kid) or "'" in current:
        raise ValueError('Неподдерживаемый формат текущего JWT ключа или его идентификатора')
    if not all(re.fullmatch(r'[A-Za-z0-9_-]{1,60}',key) and isinstance(val,str) and len(val)>=32 and "'" not in val for key,val in old.items()):
        raise ValueError('Некорректный прежний JWT ключ')
    if drop_previous:
        keys={};new=current;new_id=kid
    else:
        if len(old)>=4:raise ValueError('Слишком много старых ключей. Через 15 минут после последней ротации выполните --drop-previous.')
        keys={**old,kid:current};new=secrets.token_urlsafe(48);new_id='key-'+str(int(time.time()))+'-'+secrets.token_hex(4)
    updates={'JWT_SECRET':new,'JWT_KEY_ID':new_id,'JWT_PREVIOUS_KEYS':"'"+json.dumps(keys,separators=(',',':'))+"'"}
    for key,val in updates.items():
        pattern=r'^'+re.escape(key)+r'=.*$'
        if re.search(pattern,data,re.M):data=re.sub(pattern,lambda _:key+'='+val,data,flags=re.M)
        else:data=data.rstrip()+'\n'+key+'='+val+'\n'
    # No extra secret backup is left behind. The existing inode is replaced only after fsync.
    fd,temp=tempfile.mkstemp(prefix='.env-key-',dir=path.parent)
    try:
        with os.fdopen(fd,'w') as stream:
            stream.write(data);stream.flush();os.fsync(stream.fileno())
        os.replace(temp,path)
    finally:
        if os.path.exists(temp):os.unlink(temp)
    print('Ключи обновлены. Примените: docker compose up -d --no-deps --force-recreate api')
    if not drop_previous:print('Через 15 минут после перезапуска API удалите старые ключи: python3 tools/rotate_jwt.py --drop-previous')


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--env',type=Path,default=Path(__file__).resolve().parent.parent/'.env')
    parser.add_argument('--drop-previous',action='store_true',help='Use only after 15 minutes since the last API restart; earlier use revokes old access tokens.')
    args=parser.parse_args()
    rotate(args.env.resolve(),args.drop_previous)
