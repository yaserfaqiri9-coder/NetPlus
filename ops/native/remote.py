"""Run an explicitly supplied script on the existing, host-key-verified Contabo host."""
from pathlib import Path
import base64
import subprocess
import sys

SSH = ['ssh', '-4', '-o', 'BatchMode=yes', '-o', 'IdentitiesOnly=yes',
       '-o', 'StrictHostKeyChecking=yes', '-o', 'IPQoS=none', '-o', 'ConnectTimeout=25',
       '-i', str(Path.home()/'.ssh/codex_contabo_deploy'), 'codexdeploy@157.173.109.255']

def run(script, capture=False, timeout=240):
    encoded = base64.b64encode(script.replace('\r', '').encode()).decode()
    return subprocess.run(SSH + ['printf %s '+encoded+' | base64 -d | bash'],
                          check=True, capture_output=capture, timeout=timeout)

if __name__ == '__main__':
    try:
        run(Path(sys.argv[1]).read_text(encoding='utf-8-sig'), timeout=600)
    except subprocess.CalledProcessError as error:
        raise SystemExit(error.returncode) from None
