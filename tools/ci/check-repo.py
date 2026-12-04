"""Checks that keep the repository and its build safe to be public. Run from the repo root; exits 1 on any finding.

    python3 tools/ci/check-repo.py

Each rule is a fault this repository once had:
  - an action named by a tag that its owner can move, so its code could change under the build;
  - a workflow whose every job held a token that can write to the repository;
  - a workflow that could interpolate text from a push or pull request into a shell script;
  - a private host address written into a tracked file.
"""
import re, subprocess, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
problems = []


def workflows():
    for path in sorted((ROOT / '.github' / 'workflows').glob('*.y*ml')):
        yield path.relative_to(ROOT), path.read_text().splitlines()


for name, lines in workflows():
    for n, line in enumerate(lines, 1):
        used = re.match(r'\s*(?:-\s*)?uses:\s*(\S+)', line)
        if used and not used.group(1).startswith('./') and not re.search(r'@[0-9a-f]{40}$', used.group(1)):
            problems.append(f'{name}:{n}: {used.group(1)} is not pinned to a commit (use owner/action@<40-hex sha> # tag)')
        # Text an outsider controls must reach a script as an environment variable, never as script text. In an
        # `if:` it is only compared, which is safe.
        if re.search(r'\$\{\{[^}]*github\.(event\.|head_ref)', line) and not re.match(r'\s*if:', line):
            problems.append(f'{name}:{n}: github.event / head_ref text outside an "if:"; pass it through env instead')
    top = [i for i, line in enumerate(lines) if line.startswith('permissions:')]
    block = []
    if top:
        for line in lines[top[0] + 1:]:
            if not line.startswith(' '):
                break
            if line.strip() and not line.strip().startswith('#'):
                block.append(line.strip())
    if block != ['contents: read']:
        problems.append(f'{name}: top-level permissions must be exactly "contents: read" (found {block or "none"}); a job that writes asks for it itself')

# Private and carrier-grade (Tailscale) addresses, and ssh user@address, in anything git tracks.
PRIVATE = (r'(^|[^0-9.])(10\.[0-9]{1,3}|192\.168|172\.(1[6-9]|2[0-9]|3[01])|100\.(6[4-9]|[7-9][0-9]|1[01][0-9]|12[0-7]))'
           r'\.[0-9]{1,3}\.[0-9]{1,3}([^0-9.]|$)')       # POSIX ERE: git grep knows no (?:...) or \b
hits = subprocess.run(['git', 'grep', '-nIE', PRIVATE, '--', '.', ':!tools/ci/check-repo.py', ':!core/src/main/resources', ':!core/src/test/resources'],
                      cwd=ROOT, capture_output=True, text=True).stdout.splitlines()
problems += [f'{h.split(":", 2)[0]}:{h.split(":", 2)[1]}: a private host address; keep it in tools/ci/local.env' for h in hits]

for p in problems:
    print('ERROR', p)
print(f'{len(problems)} problem(s)')
sys.exit(1 if problems else 0)
