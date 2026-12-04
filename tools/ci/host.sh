# Sourced by the tools in this folder: HOST is the machine the test phone is attached to, reached over ssh.
# The host is not kept in the repository, which is public. Set PHONE_HOST, or put `PHONE_HOST=user@host` in
# tools/ci/local.env, which git ignores.
_here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
if [ -z "${PHONE_HOST:-}" ] && [ -f "$_here/local.env" ]; then . "$_here/local.env"; fi
HOST="${PHONE_HOST:?set PHONE_HOST to the ssh host the phone is attached to, or put it in tools/ci/local.env}"
