#!/usr/bin/env python3
"""Read the single Android base version; CI uses the same version and build number for both packages."""
from pathlib import Path
import argparse, os, re
root = Path(__file__).resolve().parent.parent
s = (root / 'app/build.gradle.kts').read_text()
name = re.search(r'versionName\s*=\s*System\.getenv\("MESH_VERSION_NAME"\)\s*\?:\s*"([0-9]+\.[0-9]+\.[0-9]+)"', s).group(1)
base = int(re.search(r'versionCode\s*=\s*System\.getenv\("MESH_VERSION_CODE"\)\?\.toIntOrNull\(\)\s*\?:\s*(\d+)', s).group(1))
p = argparse.ArgumentParser(); p.add_argument('--build-number', type=int); p.add_argument('--github-env', action='store_true'); a = p.parse_args()
if a.build_number is not None and a.build_number <= 0: raise SystemExit("Invalid build number")
code = 100000 + a.build_number if a.build_number is not None else base
if not 0 < code <= 2100000000: raise SystemExit('Invalid build number')
text = f'MESH_VERSION_NAME={name}\nMESH_VERSION_CODE={code}\n'
if a.github_env:
    with open(os.environ['GITHUB_ENV'], 'a') as f: f.write(text)
else: print(text, end='')
