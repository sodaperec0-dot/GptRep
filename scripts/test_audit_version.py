import os, subprocess, sys, tempfile, unittest
from pathlib import Path
ROOT=Path(__file__).resolve().parent.parent

def run(*args,env=None):
    return subprocess.run([sys.executable,str(ROOT/'scripts/version.py'),*args],text=True,capture_output=True,env=env)

class VersionTests(unittest.TestCase):
    def test_default_matches_xcode_fallback(self):
        data=dict(line.split('=',1) for line in run().stdout.splitlines())
        project=(ROOT/'ios/iosApp/project.yml').read_text()
        self.assertIn(f"MARKETING_VERSION: '{data['MESH_VERSION_NAME']}'",project)
        self.assertIn(f"CURRENT_PROJECT_VERSION: '{data['MESH_VERSION_CODE']}'",project)
    def test_ci_positive_number(self):
        self.assertIn('MESH_VERSION_CODE=100001',run('--build-number','1').stdout)
    def test_nonpositive_build_numbers_are_rejected(self):
        for number in ('0','-1','-99999'):
            with self.subTest(number=number): self.assertNotEqual(run('--build-number',number).returncode,0)
    def test_too_large_build_number_rejected(self):
        self.assertNotEqual(run('--build-number','2100000000').returncode,0)
    def test_github_env(self):
        with tempfile.TemporaryDirectory() as d:
            path=Path(d)/'env'; result=run('--build-number','123','--github-env',env={**os.environ,'GITHUB_ENV':str(path)})
            self.assertEqual(0,result.returncode); self.assertIn('MESH_VERSION_CODE=100123',path.read_text())
if __name__=='__main__': unittest.main(verbosity=2)
