import os
import unittest
from unittest.mock import patch
import service
import test_social

class DiaryShareTest(unittest.TestCase):
    setUp = test_social.SocialTest.setUp
    call = test_social.SocialTest.call
    profiles = test_social.SocialTest.profiles

    def setUpShare(self):
        self.profiles(True)
        self.call(member=self.a, action='profile_save', alias='Сова', discoverable=True, public_profile=True)
        self.call(member=self.a, action='request', id=self.b['id'])
        self.call(member=self.b, action='accept', id=self.a['id'])

    def test_share_opt_in_and_category_revocation(self):
        self.setUpShare()
        with patch.dict(os.environ, {'REMESH_DIARY_SHARE':'1'}):
            self.assertEqual({}, self.call(member=self.b, action='diary_get', id=self.a['id'])[1]['sections'])
            payload={'marks':[{'subject':'Алгебра','value':5}], 'lessons':['Алгебра']}
            self.assertEqual(200, self.call(member=self.a, action='diary_save', sections=payload)[0])
            self.assertEqual(payload, self.call(member=self.b, action='diary_get', id=self.a['id'])[1]['sections'])
            self.assertEqual(200, self.call(member=self.a, action='diary_save', sections={'lessons':['Алгебра']})[0])
            self.assertEqual({'lessons':['Алгебра']}, self.call(member=self.b, action='diary_get', id=self.a['id'])[1]['sections'])
            self.assertEqual(200,self.call(member=self.a,action='diary_save',sections={})[0])
            self.assertEqual({},self.call(member=self.b,action='diary_get',id=self.a['id'])[1]['sections'])

    def test_public_profile_does_not_make_diary_public(self):
        self.setUpShare()
        outsider=self.call('register')[1]
        with patch.dict(os.environ, {'REMESH_DIARY_SHARE':'1'}):
            self.assertEqual(200,self.call(member=self.a,action='diary_save',sections={'clubs':['Шахматы']})[0])
            self.assertEqual(404,self.call(member=outsider,action='diary_get',id=self.a['id'])[0])
            self.call(member=self.a,action='block',id=self.b['id'])
            self.assertEqual(404,self.call(member=self.b,action='diary_get',id=self.a['id'])[0])

    def test_invalid_payloads_and_no_implicit_sharing(self):
        self.setUpShare()
        with patch.dict(os.environ, {'REMESH_DIARY_SHARE':'1'}):
            for payload in ({'marks':[{'subject':'A','value':True}]},{'lessons':[{'room':'304'}]}, {'secret':'token'}, {'clubs':['x'*121]}, {'diary':{'homework':-1,'completed':0}}, {'marks':[{'subject':'A','value':5,'date':'2026-01-01'}]}):
                self.assertEqual(400,self.call(member=self.a,action='diary_save',sections=payload)[0],payload)
            self.assertEqual({},self.call(member=self.a,action='diary_get',id=self.a['id'])[1]['sections'])
        with patch.dict(os.environ, {'REMESH_DIARY_SHARE':'0'}):
            self.assertEqual(404,self.call(member=self.a,action='diary_save',sections={})[0])

    def test_pending_friend_cannot_read(self):
        self.profiles(True)
        self.call(member=self.a, action='request', id=self.b['id'])
        with patch.dict(os.environ, {'REMESH_DIARY_SHARE':'1'}):
            self.assertEqual(200,self.call(member=self.a,action='diary_save',sections={'diary':{'homework':4,'completed':1}})[0])
            self.assertEqual(404,self.call(member=self.b,action='diary_get',id=self.a['id'])[0])
