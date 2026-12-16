#!/usr/bin/env python3
"""Create installation credentials without default accounts or passwords."""
import getpass
import os
import re
import secrets
from pathlib import Path

root=Path(__file__).resolve().parent.parent
path=root/'.env'
if path.exists():
    raise SystemExit('.env уже существует. Отредактируйте его вручную; автоматической перезаписи нет.')
email=input('Email администратора: ').strip().lower()
if not re.fullmatch(r'[^\s@]+@[^\s@]+\.[^\s@]+',email):
    raise SystemExit('Некорректный email')
password=getpass.getpass('Пароль администратора (10+ символов): ')
if len(password)<10 or len(password.encode())>72 or any(c in password for c in "\r\n'\\"):
    raise SystemExit("Пароль: 10+ символов, до 72 байт; без одинарной кавычки, обратной косой черты и переносов строк.")
if password!=getpass.getpass('Повторите пароль: '):
    raise SystemExit('Пароли не совпали')
body=f"DB_PASSWORD={secrets.token_urlsafe(32)}\nJWT_SECRET={secrets.token_urlsafe(48)}\nADMIN_EMAIL={email}\nADMIN_PASSWORD='{password}'\nWEB_PORT=8085\n"
fd=os.open(path,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600)
with os.fdopen(fd,'w') as f:f.write(body)
import subprocess
subprocess.run(['python3',str(root/'tools/configure_tls.py')],check=True)
print('Настройки созданы. Запуск: docker compose up --build -d --wait')
