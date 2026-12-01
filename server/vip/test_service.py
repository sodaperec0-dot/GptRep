import io,json,os,sqlite3,tempfile,time,unittest
from concurrent.futures import ThreadPoolExecutor
from unittest.mock import patch
import service

class Quotas(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory(); self.env=patch.dict(os.environ,{'REMESH_VIP_DB':self.tmp.name+'/db','DEEPSEEK_API_KEY':'fake','DEEPSEEK_MODEL':'deepseek-flash'});self.env.start();self.token='a'*43
    def tearDown(self): self.env.stop();self.tmp.cleanup()
    def issue(self,plan='pro'): service.issue_pass(self.token,plan)
    def req(self,method='POST',data=None):
        raw=json.dumps(data or {'question':'Привет'},ensure_ascii=False).encode();return {'REQUEST_METHOD':method,'PATH_INFO':'/v1/assist','HTTP_AUTHORIZATION':'Bearer '+self.token,'CONTENT_LENGTH':str(len(raw)),'wsgi.input':io.BytesIO(raw)}
    def status(self): return service.handle(self.req('GET'))[1]
    def reply(self,model,usage={'prompt_tokens':200,'completion_tokens':100}):
        r=io.BytesIO(json.dumps({'choices':[{'message':{'content':'Ответ'}}],'usage':usage}).encode())
        with patch('service.urllib.request.urlopen',return_value=r) as url:
            code,data=service.handle(self.req(data={'question':'Привет','model':model}));self.assertEqual(code,200);self.assertEqual(json.loads(url.call_args.args[0].data)['model'],model);return data['quota']
    def test_balance(self):
        self.issue();self.assertEqual(self.status()['daily_remaining'],28000);self.assertEqual(self.status()['daily_remaining'],28000)
    def test_ultra(self):
        self.issue('ultra');self.assertEqual(self.status()['daily_remaining'],68000)
    def test_shared_balance(self):
        self.issue(); self.assertEqual(self.reply('deepseek-v4-pro')['daily_remaining'],27500);self.assertEqual(self.reply('deepseek-flash')['daily_remaining'],27350)
    def test_fractional(self):
        self.issue();self.reply('deepseek-flash',{'prompt_tokens':1,'completion_tokens':1});self.reply('deepseek-flash',{'prompt_tokens':3,'completion_tokens':1});self.assertEqual(self.status()['daily_remaining'],27997)
    def test_invalid_model(self):
        self.issue();self.assertEqual(service.handle(self.req(data={'question':'x','model':'unknown'}))[0],400);self.assertEqual(self.status()['daily_remaining'],28000)
    def test_atomic(self):
        self.issue();results=list(ThreadPoolExecutor(12).map(lambda _:service.reserve(self.token,'deepseek-v4-pro',40000)[0],range(20)));self.assertEqual(results.count(200),2);self.assertEqual(self.status()['daily_remaining'],8000)
    def test_timeout_keeps_reservation(self):
        self.issue();
        with patch('service.urllib.request.urlopen',side_effect=OSError): self.assertEqual(service.handle(self.req())[0],502)
        self.assertLess(self.status()['daily_remaining'],28000)
    def test_missing_usage_keeps_reservation(self):
        self.issue();self.assertLess(self.reply('deepseek-v4-pro',None)['daily_remaining'],27000)
    def test_daily_reset(self):
        self.issue();service.reserve(self.token,'deepseek-v4-pro',40000);db=service.database();db.execute("UPDATE passes SET used_day='2000-01-01'");db.commit();db.close();self.assertEqual(self.status()['daily_remaining'],28000);self.assertIsNone(self.status()["period_remaining"])
    def test_expired(self):
        self.issue();db=service.database();db.execute('UPDATE passes SET expires=0');db.commit();db.close();self.assertEqual(service.handle(self.req('GET'))[0],403)
    def test_legacy(self):
        db=sqlite3.connect(os.environ['REMESH_VIP_DB']);db.execute("CREATE TABLE passes(digest TEXT PRIMARY KEY, expires INTEGER NOT NULL,daily_limit INTEGER NOT NULL,used_day TEXT DEFAULT '',used INTEGER DEFAULT 0)");db.execute('INSERT INTO passes(digest,expires,daily_limit) VALUES(?,?,?)',(service.digest(self.token),int(time.time())+600,20));db.commit();db.close();self.assertEqual(self.status()['daily_remaining'],12000);self.assertEqual(self.status()['unit'],'remesh_tokens')
    def test_bad_context_no_charge(self):
        self.issue();self.assertEqual(service.handle(self.req(data={'question':'я'*3000}))[0],400);self.assertEqual(self.status()['daily_remaining'],28000)
    def test_missing_key(self):
        self.issue();
        with patch.dict(os.environ,{'DEEPSEEK_API_KEY':''}): self.assertEqual(service.handle(self.req())[0],503)
        self.assertEqual(self.status()['daily_remaining'],28000)
    def test_midnight_settlement(self):
        self.issue();code,info,res=service.reserve(self.token,'deepseek-v4-pro',40000);db=service.database();db.execute("UPDATE passes SET used_day='2000-01-01', used_units=0");db.commit();db.close();service.settle(self.token,res,{'prompt_tokens':100,'completion_tokens':100});self.assertEqual(self.status()['daily_remaining'],28000);self.assertEqual(self.status()['daily_remaining'],28000)
    def test_old_period_cap_no_longer_blocks_daily(self):
        self.issue();db=service.database();db.execute("UPDATE passes SET total_units=3599999");db.commit();db.close();self.assertEqual(service.reserve(self.token,'deepseek-flash',2)[0],200)
    def test_paid_migration_once(self):
        db=sqlite3.connect(os.environ['REMESH_VIP_DB']);db.execute("CREATE TABLE passes(digest TEXT PRIMARY KEY, expires INTEGER NOT NULL,daily_limit INTEGER NOT NULL,used_day TEXT DEFAULT '',used INTEGER DEFAULT 0,plan TEXT,period_limit INTEGER,used_total INTEGER)");db.execute('INSERT INTO passes VALUES(?,?,?,?,?,?,?,?)',(service.digest(self.token),int(time.time())+600,12,'2000-01-01',1,'pro',120,2));db.commit();db.close();self.assertEqual(self.status()['daily_remaining'],28000)
        for _ in range(2):
            with service.closing(service.database()) as db: self.assertEqual(db.execute('SELECT total_units FROM passes').fetchone()[0],2*32832)
    def test_history_included(self):
        self.issue();r=io.BytesIO(json.dumps({'choices':[{'message':{'content':'Ответ'}}],'usage':{'prompt_tokens':300,'completion_tokens':50}}).encode())
        with patch('service.urllib.request.urlopen',return_value=r) as url:
            code,data=service.handle(self.req(data={'question':'Продолжи','model':'deepseek-flash','history':[{'role':'user','content':'Вопрос'},{'role':'assistant','content':'Ответ'}]}));self.assertEqual(code,200);self.assertEqual(data['quota']['daily_remaining'],27875);self.assertEqual(json.loads(url.call_args.args[0].data)['messages'][-2]['content'],'Ответ')
if __name__=='__main__':unittest.main()
