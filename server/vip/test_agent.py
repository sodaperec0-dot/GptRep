import io,json,unittest
from unittest.mock import patch
import test_service
import service

class AgentTests(unittest.TestCase):
    def setUp(self):
        self.q=test_service.Quotas();self.q.setUp();self.q.issue()
        self.diary={'kind':'homework','now':'2026-12-01T20:00','zone':'Europe/Moscow','rows':[{'id':'H1','text':'Математика · 02.12 · не выполнено'}], 'limited':False}
    def tearDown(self):self.q.tearDown()
    def call(self, diary=None, calls=None, content=None, model='deepseek-v4-pro'):
        request={'question':'Отметь математику','model':model}
        if diary is not None:request['diary']=diary
        message={'content':content}
        if calls is not None:message['tool_calls']=calls
        response={'choices':[{'message':message}], 'usage':{'prompt_tokens':300,'completion_tokens':50}}
        with patch('service.urllib.request.urlopen',return_value=io.BytesIO(json.dumps(response).encode())) as url:
            code,data=service.handle(self.q.req(data=request))
            payload=json.loads(url.call_args.args[0].data) if url.called else None
            return code,data,payload
    def tool(self,name,args):return {'type':'function','id':'call_1','function':{'name':name,'arguments':json.dumps(args)}}
    def test_proposal_and_charge(self):
        code,d,p=self.call(self.diary,[self.tool('set_homework_done',{'target':'H1','done':True})]);self.assertEqual(code,200);self.assertEqual(d['action'],{'name':'set_homework_done','target':'H1','done':True});self.assertEqual(d['quota']['period_remaining'],899550);self.assertIn('tools',p);self.assertIn('Математика',p['messages'][-1]['content'])
    def test_flash_charge(self):
        code,d,p=self.call(self.diary,[self.tool('set_homework_done',{'target':'H1','done':True})],model='deepseek-flash');self.assertEqual(code,200);self.assertEqual(d['quota']['period_remaining'],899875)
    def test_unknown_target_rejected(self):
        code,d,_=self.call(self.diary,[self.tool('set_homework_done',{'target':'H2','done':True})]);self.assertEqual(code,502);self.assertNotIn('action',d)
    def test_no_tools_without_consent_snapshot(self):
        code,d,p=self.call(None,None,'Ответ');self.assertEqual(code,200);self.assertNotIn('tools',p)
    def test_unexpected_tool_rejected(self):
        code,d,_=self.call(None,[self.tool('set_homework_done',{'target':'H1','done':True})]);self.assertEqual(code,502);self.assertNotIn('action',d)
    def test_multiple_actions_rejected(self):
        c=self.tool('set_homework_done',{'target':'H1','done':True});code,d,_=self.call(self.diary,[c,c]);self.assertEqual(code,502)
    def test_invalid_boolean_rejected(self):
        code,d,_=self.call(self.diary,[self.tool('set_homework_done',{'target':'H1','done':'true'})]);self.assertEqual(code,502)
    def test_read_only(self):
        d=dict(self.diary,kind='schedule',rows=[{'text':'Математика'}]);code,r,p=self.call(d,None,'Урок');self.assertEqual(code,200);self.assertNotIn('tools',p)
    def test_invalid_snapshot_before_reserve(self):
        d=dict(self.diary,rows=[{'id':'H1','text':'x'*7000}]);code,r,p=self.call(d,None,'Ответ');self.assertEqual(code,400);self.assertIsNone(p);self.assertEqual(self.q.status()['period_remaining'],900000)
    def test_valid_reminder(self):
        code,d,_=self.call(self.diary,[self.tool('set_reminder',{'target':'H1','when':'2026-12-02T08:00'})]);self.assertEqual(code,200);self.assertEqual(d['action']['when'],'2026-12-02T08:00')
    def test_bad_reminder(self):
        code,d,_=self.call(self.diary,[self.tool('set_reminder',{'target':'H1','when':'завтра'})]);self.assertEqual(code,502)
    def test_tool_schema_reserved(self):
        with patch('service.reserve',wraps=service.reserve) as reserve:
            self.call(self.diary,None,'Ответ');agent_units=reserve.call_args.args[2]
            self.call(None,None,'Ответ');plain_units=reserve.call_args.args[2]
        self.assertGreater(agent_units,plain_units)
if __name__=='__main__':unittest.main()
