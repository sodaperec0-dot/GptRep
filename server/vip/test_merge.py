import io,json,os,sqlite3,tempfile,time,unittest
from unittest.mock import patch
from datetime import datetime,timezone
import service

class MergeTest(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory()
        self.env=patch.dict(os.environ,{'REMESH_VIP_DB':self.tmp.name+'/db','DEEPSEEK_API_KEY':'fake','DEEPSEEK_MODEL':'deepseek-flash'});self.env.start()
        self.owner='a'*43; self.user='b'*43;self.free='c'*43;self.beta='d'*43
        self.expiry=int(time.time())+10000
        with service.closing(sqlite3.connect(os.environ['REMESH_VIP_DB'])) as db, db:
            db.executescript("""CREATE TABLE passes(digest TEXT PRIMARY KEY,expires INTEGER NOT NULL,daily_limit INTEGER NOT NULL,used_day TEXT DEFAULT '',used INTEGER DEFAULT 0);
            CREATE TABLE members(id TEXT PRIMARY KEY,token_digest TEXT UNIQUE NOT NULL,role TEXT NOT NULL DEFAULT 'user',plan TEXT NOT NULL DEFAULT 'beta');
            CREATE TABLE audit(id INTEGER PRIMARY KEY,actor TEXT NOT NULL,target TEXT NOT NULL,action TEXT NOT NULL,at INTEGER NOT NULL);""")
            for t,i,role,plan,used,exp in [(self.owner,'111111111111','owner','ultra',1,self.expiry),(self.user,'222222222222','user','pro',2,self.expiry),(self.free,'333333333333','user','none',0,0),(self.beta,'444444444444','user','beta',3,self.expiry)]:
                db.execute('INSERT INTO passes VALUES(?,?,?,?,?)',(service.digest(t),exp,20,datetime.now(timezone.utc).date().isoformat(),used))
                db.execute('INSERT INTO members VALUES(?,?,?,?)',(i,service.digest(t),role,plan))
            db.execute('INSERT INTO audit(actor,target,action,at) VALUES(?,?,?,?)',('111111111111','222222222222','old audit',1))
    def tearDown(self): self.env.stop();self.tmp.cleanup()
    def call(self,path,token='',method='POST',**data):
        raw=json.dumps(data).encode();return service.handle({'REQUEST_METHOD':method,'PATH_INFO':'/v1/'+path,'CONTENT_LENGTH':str(len(raw)),'wsgi.input':io.BytesIO(raw),'HTTP_AUTHORIZATION':'Bearer '+token})
    def grant(self,plan='pro'):
        return self.call('admin',self.owner,id='222222222222',action='grant',plan=plan,days=30)
    def test_production_schema_migration(self):
        for _ in range(2):
            code,info=self.call('me',self.user);self.assertEqual(code,200);self.assertEqual(info['id'],'222222222222');self.assertEqual(info['plan'],'pro');self.assertEqual(info['expires'],self.expiry);self.assertEqual(info['period_remaining'],900000-2*8208)
            self.assertEqual(self.call('assist',self.user,'GET')[1]['period_remaining'],info['period_remaining'])
            self.assertEqual(self.call('me',self.owner)[1]['role'],'owner')
            self.assertEqual(self.call('assist',self.free,'GET')[0],403)
            self.assertEqual(self.call('assist',self.beta,'GET')[1]['daily_remaining'],17)
        with service.closing(service.database()) as db:
            self.assertEqual(db.execute('SELECT action FROM audit').fetchall(),[('old audit',)])
    def test_grant_new_balance_both_models(self):
        code,info=self.grant('ultra');self.assertEqual(code,200);self.assertEqual(info['period_remaining'],2200000)
        self.assertEqual(service.reserve(self.user,'deepseek-flash',400)[0],200)
        self.assertEqual(self.call('me',self.user)[1]['period_remaining'],2199900)
        self.assertEqual(service.reserve(self.user,'deepseek-v4-pro',400)[0],200)
        self.assertEqual(self.call('me',self.user)[1]['period_remaining'],2199800)
    def test_inflight_old_reserve_cannot_refund_new_grant(self):
        _,_,reservation=service.reserve(self.user,service.MODEL,40000)
        self.grant();service.reserve(self.user,service.MODEL,4000)
        service.settle(self.user,reservation,{'prompt_tokens':1,'completion_tokens':1})
        self.assertEqual(self.call('me',self.user)[1]['period_remaining'],899000)
    def test_revoke_and_renew(self):
        self.grant();self.assertEqual(self.call('admin',self.owner,id='222222222222',action='revoke')[0],200)
        self.assertEqual(self.call('assist',self.user,'GET')[0],403);self.assertEqual(self.call('me',self.user)[1]['plan'],'none')
        self.grant('ultra');self.assertEqual(self.call('assist',self.user,'GET')[1]['period_remaining'],2200000)
    def test_unauthorized_paths(self):
        for path,method in [('assist','GET'),('assist','POST'),('me','POST'),('admin','POST')]:self.assertEqual(self.call(path,method=method)[0],403)
    def test_new_registration_no_paid_access(self):
        code,member=self.call('register');self.assertEqual(code,200);self.assertEqual(member['plan'],'none');self.assertEqual(self.call('assist',member['credential'],'GET')[0],403)
    def test_legacy_arbitrary_limit_cannot_override_plan(self):
        code,info=self.call('admin',self.owner,id='222222222222',action='grant',plan='pro',days=30,daily_limit=999999999)
        self.assertEqual(code,200);self.assertEqual(info['daily_limit'],90000)
