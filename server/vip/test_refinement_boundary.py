"""Local HTTP regressions for ambiguous and truncated request bodies."""
import io, json, os, tempfile, unittest
from unittest.mock import patch
import service

class RefinementHttpTests(unittest.TestCase):
    def setUp(self):
        tmp=tempfile.TemporaryDirectory(); self.addCleanup(tmp.cleanup)
        cfg=patch.dict(os.environ, {'REMESH_VIP_DB':tmp.name+'/db.sqlite','REMESH_SOCIAL_ENABLED':'1','DEEPSEEK_API_KEY':''}); cfg.start(); self.addCleanup(cfg.stop)
        self.token=self.request('register',b'{}')[1]['credential']
    def request(self,route,body,length=None):
        status=[]
        def start(s,headers): status.append(int(s.split()[0]))
        result=b''.join(service.application({'PATH_INFO':'/v1/'+route,'REQUEST_METHOD':'POST','CONTENT_LENGTH':str(len(body) if length is None else length),'wsgi.input':io.BytesIO(body),'HTTP_AUTHORIZATION':'Bearer '+getattr(self,'token','')},start))
        return status[0],json.loads(result)
    def test_truncated_account_body_does_not_mutate_support(self):
        raw=b'{"action":"support_send","message":"hello"}'
        self.assertEqual(self.request('me',raw,len(raw)+1)[0],400)
        self.assertEqual(self.request('me',b'{"action":"support_list"}')[1]['tickets'],[])
    def test_truncated_registration_rejected(self):
        self.assertEqual(self.request('register',b'{}',3)[0],400)
    def test_duplicate_action_rejected_without_mutation(self):
        raw=b'{"action":"support_list","action":"support_send","message":"hello"}'
        self.assertEqual(self.request('me',raw)[0],400)
        self.assertEqual(self.request('me',b'{"action":"support_list"}')[1]['tickets'],[])
    def test_duplicate_nested_fields_rejected(self):
        self.assertEqual(self.request('me',b'{"nested":{"a":1,"a":2}}')[0],400)
    def test_assist_uses_same_boundary(self):
        self.assertEqual(self.request('assist',b'{"question":"x","question":"y"}')[0],400)
        self.assertEqual(self.request('assist',b'{"question":"x"}',100)[0],400)
    def test_unique_keys_unchanged(self):
        self.assertEqual(self.request('me',b'{"action":"support_send","message":"hello"}')[0],200)
        self.assertEqual(self.request('me',b'{"action":"support_list"}')[1]['tickets'][0]['message'],'hello')
