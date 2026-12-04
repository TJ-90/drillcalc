"""Checks that keep the repository and its build safe to be public. Run from the repo root; exits 1 on any finding.

    python3 tools/ci/check-repo.py

Each rule is a fault this repository once had:
  - an action named by a tag that its owner can move, so its code could change under the build;
  - a workflow whose every job held a token that can write to the repository;
  - a job that named a secret and also ran code from the repository or its dependencies. GitHub gives a job's
    runner every secret the job names as it starts, whatever a step's `if:` says, so only a job boundary keeps a
    secret from build code;
  - a workflow that could write text from a push or pull request into a shell script;
  - a private host address written into a tracked file.
"""
import re, subprocess, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
problems = []
# What counts as running code from the repository or its dependencies: a build tool, an interpreter, a script or
# an action kept in the repository.
BUILD_CODE = re.compile(r'gradlew|\bpip3?\b|\bpython3?\b|\bnpm\b|\bmake\b|\b(?:ba)?sh\s+\S|tools/\S+\.(?:sh|py)|\buses:\s*["\']?\./|(?:^|[\s;&|(])\./\S')
# A job that names a secret in any form: secrets.X, secrets[...], toJSON(secrets), `secrets: inherit`.
SECRETS = re.compile(r'\bsecrets\b')
# A permission that lets a job change something: any scope set to write, or write-all.
WRITES = re.compile(r':\s*write\b|\bwrite-all\b')


def jobs(lines):
    """(job name, first line number, its lines) for each job of a workflow: the keys two spaces under `jobs:`."""
    start = next((i for i, line in enumerate(lines) if line.rstrip() == 'jobs:'), None)
    if start is None:
        return
    heads = [i for i in range(start + 1, len(lines)) if re.match(r'  [A-Za-z0-9_-]+:\s*(#.*)?$', lines[i])]
    for k, i in enumerate(heads):
        end = heads[k + 1] if k + 1 < len(heads) else len(lines)
        yield lines[i].split('#')[0].strip().rstrip(':'), i + 1, lines[i:end]


for path in sorted((ROOT / '.github' / 'workflows').glob('*.y*ml')):
    name, lines = path.relative_to(ROOT), path.read_text().splitlines()
    for n, line in enumerate(lines, 1):
        if line.lstrip().startswith('#'):
            continue
        for used in re.findall(r'\buses:\s*["\']?([^\s"\'}#,]+)', line):
            if not used.startswith('./') and not re.search(r'@[0-9a-f]{40}$', used):
                problems.append(f'{name}:{n}: {used} is not pinned to a commit (use owner/action@<40-hex sha> # tag)')
        # Text an outsider controls must reach a script as an environment variable, never as script text. In an
        # `if:` it is only compared, which is safe.
        if re.search(r'\$\{\{[^}]*github\.(event\.|head_ref)', line) and not re.match(r'\s*(?:-\s*)?if:', line):
            problems.append(f'{name}:{n}: github.event / head_ref text outside an "if:"; pass it through env instead')
    top = [i for i, line in enumerate(lines) if line.startswith('permissions:')]
    block = []
    if top:
        for line in lines[top[0] + 1:]:
            if not line.strip() or line.lstrip().startswith('#'):
                continue
            if not line.startswith(' '):
                break
            block.append(line.strip())
    if block != ['contents: read']:
        problems.append(f'{name}: top-level permissions must be exactly "contents: read" (found {block or "none"}); a job that writes asks for it itself')
    def code(block):
        return '\n'.join(re.sub(r'\s+#.*$', '', l) for l in block if not l.lstrip().startswith('#'))
    # A secret named above `jobs:` (a workflow-wide env) reaches every job, the ones that build included.
    first_job = next((i for i, line in enumerate(lines) if line.rstrip() == 'jobs:'), len(lines))
    if SECRETS.search(code(lines[:first_job])):
        problems.append(f'{name}: a secret is named outside any job, so every job receives it; name it in the one job that needs it')
    for job, at, body in jobs(lines):
        text = code(body)
        runs_build = BUILD_CODE.search(text)
        if SECRETS.search(text) and runs_build:
            problems.append(f'{name}:{at}: job "{job}" names a secret and runs build code ("{runs_build.group(0).strip()}"); keep them in separate jobs')
        if WRITES.search(text) and runs_build:
            problems.append(f'{name}:{at}: job "{job}" can write to the repository and runs build code ("{runs_build.group(0).strip()}"); keep them in separate jobs')

# Private and carrier-grade (Tailscale) IPv4 addresses in anything git tracks.
PRIVATE = (r'(^|[^0-9.])(10\.[0-9]{1,3}|192\.168|172\.(1[6-9]|2[0-9]|3[01])|100\.(6[4-9]|[7-9][0-9]|1[01][0-9]|12[0-7]))'
           r'\.[0-9]{1,3}\.[0-9]{1,3}([^0-9.]|$)')       # POSIX ERE: git grep knows no (?:...) or \b
found = subprocess.run(['git', 'grep', '-nIE', PRIVATE, '--', '.', ':!tools/ci/check-repo.py'], cwd=ROOT, capture_output=True, text=True)
if found.returncode not in (0, 1):          # 1 is "no match"; anything else means the search itself failed
    problems.append(f'could not search the tracked files for private addresses: {found.stderr.strip()}')
problems += [f'{h.split(":", 2)[0]}:{h.split(":", 2)[1]}: a private host address; keep it in tools/ci/local.env' for h in found.stdout.splitlines()]

for p in problems:
    print('ERROR', p)
print(f'{len(problems)} problem(s)')
sys.exit(1 if problems else 0)
