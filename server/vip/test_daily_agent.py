import io, json, unittest
from datetime import datetime, timezone
from unittest.mock import patch
import test_service
import test_merge
import service

class DailyAgent(unittest.TestCase):
    def setUp(self):
        self.q = test_service.Quotas(); self.q.setUp()
    def tearDown(self): self.q.tearDown()
    def test_beta_has_both_models_and_tokens(self):
        self.q.issue('beta'); q=self.q.status()
        self.assertEqual(q['unit'],'remesh_tokens'); self.assertEqual(set(q['models']),set(service.WEIGHTS)); self.assertIsNone(q['period_limit'])
        self.assertEqual(self.q.reply('deepseek-v4-pro')['daily_remaining'],11500)
    def test_paid_daily_only(self):
        self.q.issue(); self.assertEqual(self.q.status()['daily_limit'],28000)
        with service.closing(service.database()) as db, db: db.execute('UPDATE passes SET total_units=999999999')
        self.assertEqual(service.reserve(self.q.token,service.MODEL,4000)[0],200)
        q=self.q.status(); self.assertIsNone(q['period_remaining']); self.assertGreater(q['reset_at'],datetime.now(timezone.utc).timestamp())
    def test_custom_instruction_bounded(self):
        self.q.issue(); r=io.BytesIO(json.dumps({'choices':[{'message':{'content':'ok'}}], 'usage':{'prompt_tokens':50,'completion_tokens':10}}).encode())
        with patch('service.urllib.request.urlopen',return_value=r) as url:
            self.assertEqual(service.handle(self.q.req(data={'question':'x','custom_prompt':'Отвечай коротко'}))[0],200)
            messages=json.loads(url.call_args.args[0].data)['messages'];self.assertIn('Отвечай коротко',messages[0]['content']);self.assertIn(service.SYSTEM,messages[0]['content'])
        before=self.q.status()['daily_remaining']; self.assertEqual(service.handle(self.q.req(data={'question':'x','custom_prompt':'я'*2000}))[0],400); self.assertEqual(self.q.status()['daily_remaining'],before)
    def test_overview_tools_scoped(self):
        d={'kind':'overview','now':'2026-12-01T20:00','zone':'Europe/Moscow','limited':False,'rows':[{'id':'H1','text':'Математика'},{'id':'M1','text':'Оценка'},{'id':'R1','text':'Напоминание'},{'text':'Расписание'}]}
        d=service.parse_diary({'diary':d}); tools={t['function']['name']:t['function']['parameters']['properties']['target']['enum'] for t in service.diary_tools(d)}
        self.assertEqual(tools['set_homework_done'],['H1']);self.assertEqual(tools['clear_reminder'],['R1']);self.assertEqual(set(tools['set_reminder']),{'H1','M1','R1'})

    def test_overview_batch_bounded_and_scoped(self):
        d={'kind':'overview','now':'2026-12-01T20:00','zone':'Europe/Moscow','limited':False,'rows':[{'id':'H1','text':'Математика'},{'id':'H2','text':'Русский'}]}
        tools=service.diary_tools(service.parse_diary({'diary':d}))
        def call(target): return {'type':'function','function':{'name':'set_homework_done','arguments':json.dumps({'target':target,'done':True})}}
        self.assertEqual(len(service.parse_actions({'tool_calls':[call('H1'),call('H2')]},tools)),2)
        for calls in ([call('H1'),call('H1')],[call('H1'),call('R1')],[call('H1')]*5):
            with self.assertRaises(ValueError): service.parse_actions({'tool_calls':calls},tools)
    def test_api_keeps_old_agent_version(self):
        self.q.issue(); q=self.q.status();self.assertEqual(q['agent_version'],1);self.assertEqual(q['api_version'],2)

class Bonuses(unittest.TestCase):
    def setUp(self): self.m=test_merge.MergeTest();self.m.setUp();self.m.grant()
    def tearDown(self):self.m.tearDown()
    def admin(self, action, token=None, **args): return self.m.call('admin',token or self.m.owner,id='222222222222',action=action,**args)
    def test_owner_bonus_and_midnight(self):
        code,info=self.admin('bonus_tokens',tokens=5000);self.assertEqual(code,200);self.assertEqual(info['daily_remaining'],33000);self.assertEqual(info['bonus_tokens'],5000)
        with service.closing(service.database()) as db,db: db.execute("UPDATE passes SET bonus_day='2000-01-01' WHERE digest=?",(service.digest(self.m.user),))
        self.assertEqual(self.m.call('me',self.m.user)[1]['daily_remaining'],28000)
    def test_owner_reset_and_no_refund_over_new_day(self):
        service.reserve(self.m.user,service.MODEL,4000)
        code,info=self.admin('reset_daily');self.assertEqual(code,200);self.assertEqual(info['daily_remaining'],28000)
        self.assertEqual(self.admin('reset_daily')[1]['bonus_tokens'],1000)
    def test_no_user_bonus(self):
        self.assertEqual(self.admin('bonus_tokens',self.m.user,tokens=5000)[0],403)
        self.assertEqual(self.admin('bonus_tokens',tokens=True)[0],400)
        self.assertEqual(self.admin('bonus_tokens',tokens=1000001)[0],400)
    def test_owner_can_reset_self_but_not_role(self):
        self.assertEqual(self.m.call('admin',self.m.owner,id='111111111111',action='bonus_tokens',tokens=5000)[0],200)
        self.assertEqual(self.m.call('admin',self.m.owner,id='111111111111',action='remove_admin')[0],403)
    def test_bonus_survives_settlement_but_clears_on_grant(self):
        _,_,r=service.reserve(self.m.user,service.MODEL,4000)
        self.admin('bonus_tokens',tokens=5000);service.settle(self.m.user,r,{'prompt_tokens':10,'completion_tokens':10})
        self.assertEqual(self.m.call('me',self.m.user)[1]['daily_remaining'],32960)
        self.m.grant();self.assertEqual(self.m.call('me',self.m.user)[1]['bonus_tokens'],0)
