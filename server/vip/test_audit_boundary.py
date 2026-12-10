"""Local HTTP boundary regressions; no external provider calls or production database."""
import io, json, os, tempfile, unittest
from unittest.mock import patch
import service

class HttpBoundaryTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(); self.addCleanup(self.tmp.cleanup)
        config = patch.dict(os.environ, {'REMESH_VIP_DB': self.tmp.name+'/audit.sqlite', 'REMESH_SOCIAL_ENABLED':'1','DEEPSEEK_API_KEY':''})
        config.start(); self.addCleanup(config.stop)
        self.token = self.request('register', b'{}')[1]['credential']

    def request(self, route, raw, token=None, length=None):
        status=[]
        def start(s, headers): status.append(int(s.split()[0]))
        env={'PATH_INFO':'/v1/'+route, 'REQUEST_METHOD':'POST', 'CONTENT_LENGTH':str(len(raw) if length is None else length), 'wsgi.input':io.BytesIO(raw), 'HTTP_AUTHORIZATION':'Bearer '+token if token else ''}
        body=b''.join(service.application(env,start))
        return status[0],json.loads(body)

    def test_support_rejects_unpaired_surrogate(self):
        self.assertEqual(400,self.request('me',b'{"action":"support_send","message":"\\ud800"}',self.token)[0])
        self.assertEqual([],self.request('me',b'{"action":"support_list"}',self.token)[1]['tickets'])

    def test_account_rejects_deeply_nested_json(self):
        self.assertEqual(400,self.request('me',b'{"nested":'+b'['*1500+b'0'+b']'*1500+b'}',self.token)[0])

    def test_assist_rejects_deeply_nested_json(self):
        self.assertEqual(400,self.request('assist',b'{"question":"x","nested":'+b'['*1500+b'0'+b']'*1500+b'}',self.token)[0])

    def test_account_rejects_nonstandard_json_numbers(self):
        for value in (b'NaN', b'Infinity', b'-Infinity', b'1e999'):
            with self.subTest(value=value): self.assertEqual(400,self.request('me',b'{"n":'+value+b'}',self.token)[0])

    def test_assist_rejects_nonstandard_json_numbers(self):
        self.assertEqual(400,self.request('assist',b'{"question":"x","n":NaN}',self.token)[0])

    def test_invalid_json_and_body_lengths(self):
        for route in ('me','social','assist'):
            for raw in (b'{',b'null',b'[]',b'\xff',b'"text"'):
                with self.subTest(route=route,raw=raw): self.assertEqual(400,self.request(route,raw,self.token)[0])
            for length in (0,-1,32769):
                with self.subTest(route=route,length=length): self.assertEqual(413,self.request(route,b'{}',self.token,length)[0])

    def test_valid_unicode_support_is_preserved(self):
        self.assertEqual(200,self.request('me',json.dumps({'action':'support_send','message':'Привет 😀'}).encode(),self.token)[0])
        self.assertEqual('Привет 😀',self.request('me',b'{"action":"support_list"}',self.token)[1]['tickets'][0]['message'])
