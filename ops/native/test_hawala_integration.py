"""Temporary, schema-only PostgreSQL + real API integration. No production writes."""
from pathlib import Path
import subprocess,sys,tarfile,shlex
from remote import SSH,run
root=Path(__file__).resolve().parents[2]
browser_mode='--serve-api' in sys.argv
archive=root/'build/safety/hawala-integration.tar.gz'
with tarfile.open(archive,'w:gz') as tar:
 for p in [*sorted((root/'backend/src').glob('*.mjs')),*sorted((root/'backend/test').glob('*.integration.mjs')),root/'backend/sql/20261213-hawala.sql',root/'backend/sql/20261213-registration-photos.sql',root/'backend/sql/manager-passkeys.sql',root/'backend/sql/20261214-wallet-retry.sql',root/'backend/sql/recovery-existing-rollback.sql']:
  tar.add(p,arcname=p.relative_to(root/'backend').as_posix(),recursive=False)
remote_archive='/home/codexdeploy/hawala-integration.tar.gz'
with archive.open('rb') as f:
 subprocess.run(SSH+['umask 077; cat > '+remote_archive],stdin=f,check=True,timeout=60)
script="""set -eu
[ "$(hostname)" = vmi2995128 ]
sudo -n python3 - <<'PY'
import os,subprocess,tempfile,tarfile,shutil
from pathlib import Path
db='jahan_hawala_api_20261213'
backup=Path('/opt/netplus/native-private/before-hawala-20261213T133528Z/database.dump')
stage=Path(tempfile.mkdtemp(prefix='jahan-hawala-api-'))
created=False
try:
 stage.chmod(0o755)
 with tarfile.open('/home/codexdeploy/hawala-integration.tar.gz') as tar: tar.extractall(stage,filter='data')
 for p in stage.rglob('*'):
  p.chmod(0o755 if p.is_dir() else 0o644)
 (stage/'node_modules').symlink_to('/opt/netplus/production/backend/node_modules')
 subprocess.run(['sudo','-n','-u','postgres','createdb','--template=template0',db],check=True)
 created=True
 with backup.open('rb') as f:
  subprocess.run(['sudo','-n','-u','postgres','pg_restore','--schema-only','--exit-on-error','-d',db],stdin=f,check=True)
 sql=(stage/'sql/manager-passkeys.sql').read_text()+"\\nSET jahannet.hawala_migration='reviewed';\\n"+(stage/'sql/20261213-hawala.sql').read_text()+"\\n"+(stage/'sql/20261213-registration-photos.sql').read_text()+"\\nSET jahannet.financial_migration='reviewed';\\n"+(stage/'sql/20261214-wallet-retry.sql').read_text()
 subprocess.run(['sudo','-n','-u','postgres','psql','-Xq','-v','ON_ERROR_STOP=1','-d',db],input=sql,text=True,check=True)
 subprocess.run(['sudo','-n','-u','postgres','env','JAHAN_HAWALA_SYNTHETIC_LAB='+db,'node',str(stage/'test/hawala.integration.mjs')],check=True,timeout=210)
 subprocess.run(['sudo','-n','-u','postgres','psql','-Xq','-v','ON_ERROR_STOP=1','-d',db,'-f',str(stage/'sql/recovery-existing-rollback.sql')],check=True)
finally:
 if created: subprocess.run(['sudo','-n','-u','postgres','dropdb','--if-exists',db],check=True)
 shutil.rmtree(stage)
 Path('/home/codexdeploy/hawala-integration.tar.gz').unlink(missing_ok=True)
PY
"""
if browser_mode:
 script=script.replace("'JAHAN_HAWALA_SYNTHETIC_LAB='+db,'node'", "'JAHAN_HAWALA_SYNTHETIC_LAB='+db,'JAHAN_HAWALA_BROWSER_LAB=synthetic-only','node'")
try: run(script,timeout=240)
except subprocess.CalledProcessError as e: raise SystemExit(e.returncode) from None
