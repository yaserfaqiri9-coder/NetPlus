from pathlib import Path
import subprocess,sys
from remote import run
try:
    text=Path(sys.argv[1]).read_text(encoding='utf-8-sig')
    run("sudo -n -u postgres psql -X -q -v ON_ERROR_STOP=1 -d jahannet <<'JAHANNET_SQL'\n"+text+"\nJAHANNET_SQL\n")
except subprocess.CalledProcessError as e:
    raise SystemExit(e.returncode) from None
