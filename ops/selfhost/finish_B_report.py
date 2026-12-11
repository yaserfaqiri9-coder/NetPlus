"""Wait for the in-flight verified backup, then finish the approved review workflow."""
from pathlib import Path
import subprocess
import sys
import time

base=Path(__file__).resolve().parent
deadline=time.monotonic()+360
while not (base/'evidence/2026-12-09-cleanup-B-pplus-backup.json').exists():
    if time.monotonic()>deadline:raise RuntimeError('Verified backup still unavailable; no deletion permitted')
    time.sleep(2)
for script in ['verify_B_trash_restore.py','build_cleanup_B_proposal.py']:
    subprocess.run([sys.executable,'-X','utf8',str(base/script)],check=True)
