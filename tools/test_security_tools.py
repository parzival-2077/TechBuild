#!/usr/bin/env python3
import contextlib
import importlib.util
import io
import json
import os
from pathlib import Path
import re
import ssl
import stat
import subprocess
import tempfile
import unittest

TOOLS=Path(__file__).resolve().parent

def module(name):
    spec=importlib.util.spec_from_file_location(name,TOOLS/(name+'.py'))
    result=importlib.util.module_from_spec(spec);spec.loader.exec_module(result);return result

rotate=module('rotate_jwt').rotate
configure=module('configure_tls').configure

class KeyRotationTests(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory();self.addCleanup(self.temp.cleanup)
        self.path=Path(self.temp.name)/'.env'
        self.original='a'*48
        self.path.write_text('DB_PASSWORD=unchanged\nJWT_SECRET='+self.original+'\nADMIN_PASSWORD=unchanged\n')
    def value(self,key):return re.search('^'+key+'=(.*)$',self.path.read_text(),re.M)[1].strip("'")
    def run_rotate(self,drop=False):
        with contextlib.redirect_stdout(io.StringIO()) as output:rotate(self.path,drop)
        self.assertNotIn(self.original,output.getvalue())
    def test_rotation_retains_old_key_and_changes_signing_key(self):
        self.run_rotate();self.assertNotEqual(self.original,self.value('JWT_SECRET'))
        self.assertEqual({'initial':self.original},json.loads(self.value('JWT_PREVIOUS_KEYS')))
        self.assertTrue(self.value('JWT_KEY_ID').startswith('key-'))
    def test_other_credentials_stay_unchanged(self):
        self.run_rotate();self.assertEqual('unchanged',self.value('DB_PASSWORD'));self.assertEqual('unchanged',self.value('ADMIN_PASSWORD'))
    def test_env_is_private_after_atomic_write(self):
        self.run_rotate();self.assertEqual(0o600,stat.S_IMODE(self.path.stat().st_mode))
    def test_second_rotation_preserves_both_old_keys(self):
        self.run_rotate();old_id=self.value('JWT_KEY_ID');old_secret=self.value('JWT_SECRET');self.run_rotate()
        keys=json.loads(self.value('JWT_PREVIOUS_KEYS'));self.assertEqual(self.original,keys['initial']);self.assertEqual(old_secret,keys[old_id])
    def test_drop_previous_does_not_change_active_key(self):
        self.run_rotate();current=self.value('JWT_SECRET');kid=self.value('JWT_KEY_ID');self.run_rotate(True)
        self.assertEqual(current,self.value('JWT_SECRET'));self.assertEqual(kid,self.value('JWT_KEY_ID'));self.assertEqual({},json.loads(self.value('JWT_PREVIOUS_KEYS')))
    def test_invalid_key_leaves_original_file_unchanged(self):
        self.path.write_text('JWT_SECRET=short\n');before=self.path.read_bytes()
        with self.assertRaises(ValueError):self.run_rotate()
        self.assertEqual(before,self.path.read_bytes())

class LocalTlsTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.temp=tempfile.TemporaryDirectory();cls.root=Path(cls.temp.name)
        with contextlib.redirect_stdout(io.StringIO()):configure(cls.root)
    @classmethod
    def tearDownClass(cls):cls.temp.cleanup()
    def test_chain_and_key_are_valid(self):
        context=ssl.create_default_context(cafile=str(self.root/'tls/ca.crt'))
        context.load_cert_chain(str(self.root/'tls/localhost.crt'),str(self.root/'tls/localhost.key'))
        subprocess.run(['openssl','verify','-CAfile',str(self.root/'tls/ca.crt'),str(self.root/'tls/localhost.crt')],check=True,stdout=subprocess.DEVNULL)
    def test_certificate_covers_localhost_and_loopback(self):
        cert=ssl._ssl._test_decode_cert(str(self.root/'tls/localhost.crt'))
        for host in ['localhost','127.0.0.1','::1']:ssl.match_hostname(cert,host)
    def test_second_run_preserves_ca_and_certificate(self):
        before=[(self.root/'tls'/f).read_bytes() for f in ['ca.crt','ca.key','localhost.crt','localhost.key']]
        with contextlib.redirect_stdout(io.StringIO()):configure(self.root)
        self.assertEqual(before,[(self.root/'tls'/f).read_bytes() for f in ['ca.crt','ca.key','localhost.crt','localhost.key']])
    def test_private_keys_are_not_world_readable(self):
        for name in ['ca.key','localhost.key']:
            self.assertEqual(0,stat.S_IMODE((self.root/'tls'/name).stat().st_mode)&0o077)

if __name__=='__main__':unittest.main(verbosity=2)
