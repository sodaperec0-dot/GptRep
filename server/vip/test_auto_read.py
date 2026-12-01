import io, json, unittest
from unittest.mock import patch
import service
import test_service

class AutomaticRead(unittest.TestCase):
    def setUp(self):
        self.q=test_service.Quotas();self.q.setUp();self.q.issue()
        self.diary={'kind':'overview','now':'2026-12-01T20:00','zone':'Europe/Moscow','limited':True,'rows':[
            {'category':'homework','id':'H1','text':'УЧЕБНОЕ ЗАДАНИЕ'},
            {'category':'marks','id':'M1','text':'ОЦЕНКА'},
            {'category':'schedule','text':'УРОК'},
            {'category':'reminders','id':'R1','text':'НАПОМИНАНИЕ'}]}
    def tearDown(self): self.q.tearDown()
    def tool(self,name,args):return {'type':'function','id':'call_test','function':{'name':name,'arguments':json.dumps(args)}}
    def provider(self,message):return io.BytesIO(json.dumps({'choices':[{'message':message}],'usage':{'prompt_tokens':200,'completion_tokens':100}}).encode())
    def req(self,**kwargs):return self.q.req(data={'question':'Что задали?','model':service.MODEL,'diary':self.diary,'auto_diary':True,**kwargs})
    def test_selective_two_calls_charged(self):
        first=self.provider({'content':None,'tool_calls':[self.tool('read_diary',{'categories':['homework']})]})
        last=self.provider({'content':'УЧЕБНОЕ ЗАДАНИЕ'})
        with patch('service.urllib.request.urlopen',side_effect=[first,last]) as url:
            code,result=service.handle(self.req());self.assertEqual(code,200);self.assertEqual(url.call_count,2)
            p1,p2=[json.loads(c.args[0].data) for c in url.call_args_list]
            self.assertNotIn('УЧЕБНОЕ ЗАДАНИЕ',json.dumps(p1,ensure_ascii=False));self.assertNotIn('ОЦЕНКА',json.dumps(p2,ensure_ascii=False));self.assertIn('УЧЕБНОЕ ЗАДАНИЕ',json.dumps(p2,ensure_ascii=False))
            self.assertEqual(result['quota']['daily_remaining'],27000);self.assertEqual(result['read_categories'],['homework'])
    def test_generic_skips_diary(self):
        with patch('service.urllib.request.urlopen',return_value=self.provider({'content':'Привет!'})) as url:
            code,result=service.handle(self.req(question='Привет'));self.assertEqual(code,200);self.assertEqual(url.call_count,1);self.assertNotIn('УЧЕБНОЕ ЗАДАНИЕ',json.dumps(json.loads(url.call_args.args[0].data),ensure_ascii=False));self.assertEqual(result['quota']['daily_remaining'],27500)
    def test_invalid_read_rejected(self):
        with patch('service.urllib.request.urlopen',return_value=self.provider({'tool_calls':[self.tool('read_diary',{'categories':['passwords']})]})) as url:
            code,_=service.handle(self.req());self.assertEqual(code,502);self.assertEqual(url.call_count,1)
    def test_missing_category_before_charge(self):
        bad=dict(self.diary,rows=[{'id':'H1','text':'x'}])
        with patch('service.urllib.request.urlopen') as url:
            self.assertEqual(service.handle(self.req(diary=bad))[0],400);self.assertFalse(url.called)
    def test_action_only_read_targets(self):
        first=self.provider({'content':None,'tool_calls':[self.tool('read_diary',{'categories':['homework']})]})
        last=self.provider({'tool_calls':[self.tool('set_study_note',{'target':'H1','text':'Повторить тему'})]})
        with patch('service.urllib.request.urlopen',side_effect=[first,last]):
            code,result=service.handle(self.req());self.assertEqual(code,200);self.assertEqual(result['actions'][0]['name'],'set_study_note')
        first=self.provider({'tool_calls':[self.tool('read_diary',{'categories':['homework']})]});last=self.provider({'tool_calls':[self.tool('set_reminder',{'target':'M1','when':'2026-12-02T18:00'})]})
        with patch('service.urllib.request.urlopen',side_effect=[first,last]):self.assertEqual(service.handle(self.req())[0],502)
    def test_second_call_respects_quota(self):
        first=self.provider({'tool_calls':[self.tool('read_diary',{'categories':['homework']})]})
        # Simulate another request reserving the remaining budget after routing.
        real=service.reserve; calls=0
        def reserve(*args):
            nonlocal calls
            calls+=1
            if calls==2: return 429,self.q.status(),None
            return real(*args)
        with patch('service.reserve',side_effect=reserve),patch('service.urllib.request.urlopen',return_value=first) as url:
            code,_=service.handle(self.req());self.assertEqual(code,429);self.assertEqual(url.call_count,1);self.assertEqual(self.q.status()['daily_remaining'],27500)
