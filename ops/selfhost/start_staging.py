"""Start only the empty, capped Net Plus staging stack after a capacity check.

No DNS, TLS, firewall, customer service, Cloud project or Production modifications.
Run as root on the verified Contabo target after reviewing the prepared bundle.
"""
import json
from pathlib import Path
import shutil
import subprocess
import sys

from preflight import main as preflight

ROOT = Path('/opt/netplus/staging')
COMPOSE = ['/opt/netplus/tools/docker-compose', '--project-directory', str(ROOT),
           '--env-file', str(ROOT / '.env'), '-f', str(ROOT / 'docker-compose.yml')]
UNITS = ['nginx', 'mariadb', 'postgresql@16-main', 'redis-server', 'docker',
         'alshifa-api', 'novatechsoft-site', 'oil-novatechsoft', 'ptg-farjad']
SERVICES = ['db', 'rest', 'auth', 'api-gw', 'imgproxy', 'storage', 'realtime', 'functions']


def health():
    result = {unit: subprocess.run(['systemctl', 'is-active', unit], capture_output=True, text=True).stdout.strip()
              for unit in UNITS}
    if any(value != 'active' for value in result.values()):
        raise RuntimeError('Existing customer service health check failed')
    return result


def resource_floor():
    available = int(next(line.split()[1] for line in Path('/proc/meminfo').read_text().splitlines()
                         if line.startswith('MemAvailable:'))) // 1024
    free = shutil.disk_usage(ROOT).free / 1024**3
    if available < 1200 or free < 3:
        raise RuntimeError('Resource floor reached; no further stack actions permitted')
    return {'available_ram_mb': available, 'free_disk_gib': round(free, 2)}


def main():
    if preflight(str(ROOT), 18181, staging_lab=True):
        raise SystemExit('Staging preflight failed')
    config = json.loads(subprocess.check_output(COMPOSE + ['config', '--format', 'json']))
    if config['name'] != 'netplus_staging':
        raise RuntimeError('Wrong Compose project')
    active = {name: service for name, service in config['services'].items() if not service.get('profiles')}
    if set(active) != set(SERVICES):
        raise RuntimeError('Unexpected active services')
    if sum(int(service['mem_limit']) for service in active.values()) > 1728 * 1024**2:
        raise RuntimeError('Staging memory budget exceeded')
    for name, service in active.items():
        ports = service.get('ports', [])
        if name == 'api-gw':
            if len(ports) != 1 or ports[0].get('host_ip') != '127.0.0.1' or str(ports[0].get('published')) != '18181':
                raise RuntimeError('Gateway is not private loopback staging')
        elif ports:
            raise RuntimeError('Unexpected published port')
        if service.get('container_name'):
            raise RuntimeError('Global container names are forbidden')
    baseline = health()
    private = Path('/opt/netplus/staging-operations')
    private.mkdir(mode=0o700, exist_ok=True)
    log_path = private / 'start.log'
    with log_path.open('w') as log:
        log_path.chmod(0o600)
        for service in SERVICES:
            subprocess.run(COMPOSE + ['pull', '--quiet', service], check=True, stdout=log, stderr=log)
            resources = resource_floor()
            health()
            print(json.dumps({'pulled': service, **resources}), flush=True)
        subprocess.run(COMPOSE + ['up', '-d', '--wait', '--wait-timeout', '240'],
                       check=True, stdout=log, stderr=log)
    raw = subprocess.check_output(COMPOSE + ['ps', '--format', 'json'], text=True).strip()
    state = json.loads(raw) if raw.startswith('[') else [json.loads(line) for line in raw.splitlines() if line]
    # Do not export environment or full inspect output: it includes private keys.
    evidence = {'scope': 'empty-staging-only', 'containers': [
        {key: item.get(key) for key in ['Service', 'State', 'Health']} for item in state],
        'resources': resource_floor(), 'customer_services_unchanged': baseline == health(),
        'production_cutover': False, 'cloud_data_imported': False}
    (private / 'start-evidence.json').write_text(json.dumps(evidence, indent=2))
    print(json.dumps(evidence), flush=True)


if __name__ == '__main__':
    main()
