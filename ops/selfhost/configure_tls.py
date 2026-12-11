"""Provision free TLS only for the two authorized Net Plus hostnames.

Other virtual hosts are untouched. Both new hosts remain maintenance-only until
the separately verified backend and OAuth configuration are ready.
"""
import hashlib
import json
from pathlib import Path
import re
import subprocess
import time

HOSTS = ['netplus.novatechsoft.com', 'netplus-staging.novatechsoft.com']
AVAILABLE = Path('/etc/nginx/sites-available/netplus.novatechsoft.com')
ENABLED = Path('/etc/nginx/sites-enabled/netplus.novatechsoft.com')
WEBROOT = Path('/var/lib/netplus/acme')
OPS = Path('/opt/netplus/staging-operations')
CERT = Path('/etc/letsencrypt/live/netplus.novatechsoft.com')


def block(tls=False):
    listen = 'listen 443 ssl; listen [::]:443 ssl;' if tls else 'listen 80; listen [::]:80;'
    certificate = (f'ssl_certificate {CERT}/fullchain.pem;\nssl_certificate_key {CERT}/privkey.pem;\n'
                   'ssl_protocols TLSv1.2 TLSv1.3;\n') if tls else ''
    return ('server {\n' + listen + '\nserver_name ' + ' '.join(HOSTS) + ';\n' + certificate +
            'location ^~ /.well-known/acme-challenge/ { root ' + str(WEBROOT) + '; }\n'
            'location / { default_type application/json; add_header Cache-Control "no-store" always; '
            'return 503 \'{"status":"maintenance"}\'; }\n}\n')


def main():
    for path in Path('/etc/nginx/sites-enabled').glob('*'):
        if path.resolve() == AVAILABLE.resolve() or not path.is_file():
            continue
        for names in re.findall(r'^\s*server_name\s+([^;]+);', path.read_text(errors='replace'), re.M):
            if set(names.split()) & set(HOSTS):
                raise RuntimeError('A target hostname already belongs to another configuration')
    if AVAILABLE.exists() or ENABLED.exists():
        raise RuntimeError('Net Plus configuration already exists; inspect before replacing it')
    baseline = {str(p): hashlib.sha256(p.read_bytes()).hexdigest()
                for p in Path('/etc/nginx/sites-enabled').glob('*') if p.is_file()}
    WEBROOT.mkdir(mode=0o755, parents=True, exist_ok=True)
    OPS.mkdir(mode=0o700, parents=True, exist_ok=True)
    with (OPS / 'netplus-tls.log').open('w') as log:
        (OPS / 'netplus-tls.log').chmod(0o600)
        AVAILABLE.write_text(block())
        ENABLED.symlink_to(AVAILABLE)
        try:
            subprocess.run(['nginx', '-t'], check=True, stdout=log, stderr=log)
            subprocess.run(['systemctl', 'reload', 'nginx'], check=True, stdout=log, stderr=log)
            subprocess.run(['certbot', 'certonly', '--webroot', '-w', str(WEBROOT),
                            '--cert-name', HOSTS[0], '-d', HOSTS[0], '-d', HOSTS[1],
                            '--non-interactive', '--no-directory-hooks'],
                           check=True, stdout=log, stderr=log, timeout=180)
            AVAILABLE.write_text(block() + block(tls=True))
            subprocess.run(['nginx', '-t'], check=True, stdout=log, stderr=log)
            subprocess.run(['systemctl', 'reload', 'nginx'], check=True, stdout=log, stderr=log)
            if any(hashlib.sha256(Path(p).read_bytes()).hexdigest() != h for p, h in baseline.items()):
                raise RuntimeError('An unrelated configuration changed concurrently; inspect')
        except Exception:
            # Keep only our maintenance HTTP host if issuance is incomplete.
            AVAILABLE.write_text(block())
            subprocess.run(['nginx', '-t'], check=True, stdout=log, stderr=log)
            subprocess.run(['systemctl', 'reload', 'nginx'], check=True, stdout=log, stderr=log)
            raise RuntimeError('TLS setup incomplete; only new Net Plus maintenance host retained') from None
    result = {'hosts': HOSTS, 'tls': 'issued-and-configured', 'backend_exposed': False,
              'other_nginx_configs_preserved': True, 'new_paid_services': False,
              'checked_utc': time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime())}
    (OPS / 'netplus-tls-evidence.json').write_text(json.dumps(result, indent=2))
    print(json.dumps(result), flush=True)


if __name__ == '__main__':
    main()
