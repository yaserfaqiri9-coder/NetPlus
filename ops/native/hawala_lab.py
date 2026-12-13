"""Run only Hawala migrations/tests on the schema-only synthetic lab; never production."""
from pathlib import Path
import sys, subprocess
from remote import run
target = 'jahan_hawala_schema_20261213'
if len(sys.argv) != 2:
    raise SystemExit('Supply a reviewed SQL file')
sql = Path(sys.argv[1]).read_text(encoding='utf-8-sig')
if 'JAHAN_HAWALA_SQL' in sql:
    raise SystemExit('Invalid SQL delimiter')
script = """set -eu
[ "$(hostname)" = vmi2995128 ]
sudo -n -u postgres psql -X -q -v ON_ERROR_STOP=1 -d """+target+""" <<'JAHAN_HAWALA_SQL'
DO $$ BEGIN IF current_database()<>'"""+target+"""' THEN RAISE EXCEPTION 'wrong test database'; END IF; END $$;
SET jahannet.hawala_migration='reviewed';
"""+sql+"""
JAHAN_HAWALA_SQL
"""
try:
    run(script,timeout=120)
except subprocess.CalledProcessError as e:
    raise SystemExit(e.returncode) from None
