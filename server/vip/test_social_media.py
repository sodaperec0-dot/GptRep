import base64
import io
import unittest
from unittest.mock import patch
import os
import shutil
import subprocess
from pathlib import Path
from tempfile import TemporaryDirectory

import test_social
import service


class MediaTest(unittest.TestCase):
    setUp = test_social.SocialTest.setUp
    call = test_social.SocialTest.call
    profiles = test_social.SocialTest.profiles

    @unittest.skipUnless(shutil.which("ffmpeg") and shutil.which("ffprobe"), "ffmpeg required")
    def test_public_video_requires_moderation_opt_in_and_public_profile(self):
        self.profiles(True)
        self.call(member=self.a, action="profile_save", alias="Aurora", discoverable=True, public_profile=True)
        reviewer = self.call("register")[1]
        with service.closing(service.database()) as db, db:
            db.execute("UPDATE members SET role='admin' WHERE id=?", (reviewer["id"],))
        with TemporaryDirectory() as directory:
            file = Path(directory) / "fixture.mp4"
            subprocess.run(["ffmpeg", "-v", "error", "-f", "lavfi", "-i", "color=green:s=128x96:d=1",
                            "-f", "lavfi", "-i", "sine=d=1", "-metadata", "title=private-data",
                            "-c:v", "libx264", "-threads", "1", "-c:a", "aac", str(file)],
                           check=True, timeout=10)
            video = base64.b64encode(file.read_bytes()).decode()
            with patch.dict(os.environ, {"REMESH_SOCIAL_MEDIA": "1", "REMESH_SOCIAL_VIDEO": "1"}):
                get = dict(action="get_video", slot="banner", id=self.a["id"])
                upload = dict(action="upload_video", slot="banner", video=video, public=True)
                self.assertEqual(400, self.call("social-media", self.a, **dict(upload, slot="invalid"))[0])
                self.assertEqual(200, self.call("social-media", self.a, **dict(upload, slot="avatar"))[0])
                avatar_entry = self.call("social-media-control", reviewer, action="queue")[1]["media"][0]
                self.assertEqual("avatar", avatar_entry["slot"])
                avatar_get = dict(action="get_video", slot="avatar", id=self.a["id"])
                self.assertEqual(404, self.call("social-media", self.b, **avatar_get)[0])
                self.assertEqual(200, self.call("social-media-control", reviewer, action="approve", media=avatar_entry["id"])[0])
                self.assertEqual(200, self.call("social-media", self.b, **avatar_get)[0])
                self.assertEqual(200, self.call("social-media", self.a, action="remove", slot="avatar")[0])
                self.assertEqual(400, self.call("social-media", self.a, **dict(upload, video="bad"))[0])
                self.assertEqual(200, self.call("social-media", self.a, **upload)[0])
                self.assertEqual(404, self.call("social-media", self.b, **get)[0])
                self.assertEqual(403, self.call("social-media-control", self.b, action="queue")[0])
                entry = self.call("social-media-control", reviewer, action="queue")[1]["media"][0]
                self.assertTrue(entry["video"])
                key = entry["id"]
                inspected = self.call("social-media-control", reviewer, action="inspect_video", media=key)[1]
                file.write_bytes(base64.b64decode(inspected["video"]))
                self.assertEqual(1, len(service.social_video.probe(file)))
                self.assertNotIn(b"private-data", file.read_bytes())
                self.assertEqual(200, self.call("social-media-control", reviewer, action="approve", media=key)[0])
                self.assertEqual(inspected, self.call("social-media", self.b, **get)[1])
                self.assertEqual(200, self.call(member=self.a, action="profile_save", alias="Aurora",
                                               discoverable=True, public_profile=False)[0])
                self.assertEqual(404, self.call("social-media", self.b, **get)[0])
                self.assertEqual(200, self.call(member=self.a, action="profile_save", alias="Aurora",
                                               discoverable=True, public_profile=True)[0])
                self.call(member=self.a, action="block", id=self.b["id"])
                self.assertEqual(404, self.call("social-media", self.b, **get)[0])

    def test_moderation_visibility_and_metadata(self):
        try:
            from PIL import Image
        except ImportError:
            self.skipTest("Pillow is unavailable")
        self.profiles(True)
        self.call(member=self.a, action="request", id=self.b["id"])
        self.call(member=self.b, action="accept", id=self.a["id"])
        reviewer = self.call("register")[1]
        outsider = self.call("register")[1]
        with service.closing(service.database()) as db, db:
            db.execute("UPDATE members SET role='admin' WHERE id=?", (reviewer["id"],))
        raw = io.BytesIO()
        exif = Image.Exif()
        exif[270] = "private-data"
        Image.new("RGB",(60,40),"green").save(raw,format="JPEG",exif=exif)
        payload = base64.b64encode(raw.getvalue()).decode()
        self.assertEqual(404,self.call("social-media",self.a,action="manifest")[0])
        with patch.dict(os.environ,{"REMESH_SOCIAL_MEDIA":"1"}):
            self.assertEqual(400,self.call("social-media",self.a,action="upload",slot="avatar",image="bad")[0])
            self.assertEqual(200,self.call("social-media",self.a,action="upload",slot="avatar",image=payload)[0])
            self.assertEqual(403,self.call("social-media-control",self.b,action="queue")[0])
            key = self.call("social-media-control",reviewer,action="queue")[1]["media"][0]["id"]
            request = dict(action="get",slot="avatar",id=self.a["id"])
            self.assertEqual(404,self.call("social-media",self.b,**request)[0])
            self.assertEqual(200,self.call("social-media-control",reviewer,action="approve",media=key)[0])
            self.assertEqual(404,self.call("social-media",outsider,**request)[0])
            fetched = self.call("social-media",self.b,**request)[1]
            self.assertNotIn(b"private-data",base64.b64decode(fetched["image"]))
            self.assertEqual(200,self.call("social-media",self.b,action="report",id=self.a["id"],media=key)[0])
            self.assertEqual(1,self.call("social-media-control",reviewer,action="queue")[1]["media"][0]["reports"])
            self.call(member=self.a,action="block",id=self.b["id"])
            self.assertEqual(404,self.call("social-media",self.b,**request)[0])
            self.assertEqual(200,self.call("social-media-control",reviewer,action="remove",media=key)[0])
            self.assertEqual([],self.call("social-media",self.a,action="manifest")[1]["media"])
