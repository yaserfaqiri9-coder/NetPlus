"""Activate the reviewed six-service candidate in synthetic staging only.

Requires a fresh verified cold snapshot. Preserves application/Auth/Storage
fingerprints, keys and customer-service health. Never imports or changes Cloud.
"""
import fcntl
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import time

import yaml
from compact_staging import compact_staging, REQUIRED

ROOT = Path('/opt/netplus/staging')
OPS = Path('/opt/netplus/staging-operations')
CMD = ['/opt/netplus/tools/docker-compose', '--project-directory', str(ROOT),
       '--env-file', str(ROOT / '.env'), '-f', str(ROOT / 'docker-compose.yml')]
UNITS = ['nginx', 'mariadb', 'postgresql@16-main', 'redis-server', 'docker',
         'alshifa-api', 'novatechsoft-site', 'oil-novatechsoft', 'ptg-farjad']


def main():
    # Existing verified helpers are loaded from the protected operational tree.
    import sys
    sys.path.insert(0, '/opt/netplus/tools')
    from restore_staging import fingerprint
    with (OPS / 'backup.lock').open('a') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        backup_path = OPS / 'backup-evidence.json'
        backup = json.loads(backup_path.read_text())
        if (time.time() - backup_path.stat().st_mtime > 1800 or
                backup.get('scope') != 'synthetic-staging' or
                backup.get('encrypted_repository_read_check') != 'pass' or
                not backup.get('snapshot_id')):
            raise RuntimeError('A fresh verified cold staging snapshot is required')
        available = int(next(l.split()[1] for l in Path('/proc/meminfo').read_text().splitlines()
                             if l.startswith('MemAvailable:'))) // 1024
        if shutil.disk_usage(ROOT).free < 3 * 1024**3 or available < 1500:
            raise RuntimeError('Shared-host reserve insufficient; no mutation performed')
        baseline = {u: subprocess.check_output(['systemctl', 'is-active', u], text=True).strip() for u in UNITS}
        original = (ROOT / 'docker-compose.yml').read_bytes()
        document = yaml.safe_load(original)
        candidate = compact_staging(document)
        cgroups = subprocess.check_output(['docker', 'info', '--format', '{{.CgroupDriver}} {{.CgroupVersion}}'], text=True).strip()
        if cgroups != 'systemd 2':
            raise RuntimeError('Aggregate resource controls require systemd cgroup v2')
        slice_path = Path('/etc/systemd/system/netplus-staging.slice')
        slice_text = ('[Unit]\nDescription=Isolated capped Net Plus synthetic staging\n\n'
                      '[Slice]\nCPUAccounting=yes\nCPUQuota=75%\nCPUWeight=25\n'
                      'MemoryAccounting=yes\nMemoryHigh=768M\nMemoryMax=1408M\n'
                      'MemorySwapMax=0\nIOAccounting=yes\nIOWeight=25\n')
        if slice_path.exists() and slice_path.read_text() != slice_text:
            raise RuntimeError('Existing slice differs; refuse to overwrite unrelated limits')
        db = subprocess.check_output(CMD + ['ps', '-q', 'db'], text=True).strip()
        labels = json.loads(subprocess.check_output(['docker', 'inspect', '--format', '{{json .Config.Labels}}', db]))
        if labels.get('com.docker.compose.project') != 'netplus_staging':
            raise RuntimeError('Wrong database project')
        fixture = subprocess.check_output(['docker', 'exec', db, 'psql', '-X', '-U', 'supabase_admin',
            '-d', 'postgres', '-At', '-c', "SELECT count(*)=3 AND bool_and(email LIKE 'netplus-%@example.invalid') FROM auth.users;"], text=True).strip()
        if fixture != 't':
            raise RuntimeError('Only the known disposable synthetic staging accounts are allowed')
        before = fingerprint(CMD)
        keys_before = hashlib.sha256((ROOT / '.env').read_bytes()).hexdigest()
        saved = OPS / ('compose-before-compact-' + time.strftime('%Y%m%dT%H%M%SZ', time.gmtime()) + '.yml')
        saved.write_bytes(original)
        saved.chmod(0o600)
        # Images are already installed. No pull, build, prune, data deletion or new stack.
        with (OPS / 'compact-activation.log').open('w') as log:
            (OPS / 'compact-activation.log').chmod(0o600)
            try:
                slice_path.write_text(slice_text)
                # Include the resource policy in the encrypted staging backup;
                # a replacement host must install it before starting containers.
                (ROOT / 'netplus-staging.slice').write_text(slice_text)
                subprocess.run(['systemctl', 'daemon-reload'], check=True, stdout=log, stderr=log)
                subprocess.run(['systemctl', 'start', 'netplus-staging.slice'], check=True, stdout=log, stderr=log)
                optional = sorted({'functions', 'imgproxy'} & set(document['services']))
                if optional:
                    subprocess.run(CMD + ['stop', '--timeout', '30'] + optional, check=True, stdout=log, stderr=log)
                (ROOT / 'docker-compose.yml').write_text(yaml.safe_dump(candidate, sort_keys=False))
                subprocess.run(CMD + ['up', '-d', '--no-build', '--pull', 'never', '--wait', '--wait-timeout', '180'],
                               check=True, stdout=log, stderr=log, timeout=220)
                after = fingerprint(CMD)
                if after != before or hashlib.sha256((ROOT / '.env').read_bytes()).hexdigest() != keys_before:
                    raise RuntimeError('Data or key fingerprint changed unexpectedly')
                raw = subprocess.check_output(CMD + ['ps', '--format', 'json'], text=True).strip()
                actual = json.loads(raw) if raw.startswith('[') else [json.loads(line) for line in raw.splitlines()]
                rows = actual if isinstance(actual, list) else [actual]
                if {row['Service'] for row in rows if row['State'] == 'running'} != REQUIRED:
                    raise RuntimeError('Unexpected running service set')
                if any(row.get('Health') != 'healthy' for row in rows if row['State'] == 'running'):
                    raise RuntimeError('Compact health check failed')
                for row in rows:
                    if row['State'] == 'running':
                        parent = subprocess.check_output(['docker', 'inspect', '--format', '{{.HostConfig.CgroupParent}}', row['ID']], text=True).strip()
                        if parent != 'netplus-staging.slice':
                            raise RuntimeError('A container escaped the aggregate resource slice')
                cpu = Path('/sys/fs/cgroup/netplus.slice/netplus-staging.slice/cpu.max').read_text().split()
                if int(cpu[0]) * 4 != int(cpu[1]) * 3:
                    raise RuntimeError('Aggregate CPU quota not enforced')
                group = Path('/sys/fs/cgroup/netplus.slice/netplus-staging.slice')
                for setting, expected in {'memory.high': 768 * 1024**2,
                                          'memory.max': 1408 * 1024**2,
                                          'memory.swap.max': 0}.items():
                    if int((group / setting).read_text().strip()) != expected:
                        raise RuntimeError('Aggregate memory policy not enforced')
                health_after = {u: subprocess.check_output(['systemctl', 'is-active', u], text=True).strip() for u in UNITS}
                if health_after != baseline:
                    raise RuntimeError('Existing customer-service health changed')
            except Exception:
                (ROOT / 'docker-compose.yml').write_bytes(original)
                subprocess.run(CMD + ['up', '-d', '--no-build', '--pull', 'never', '--wait', '--wait-timeout', '180'],
                               check=True, stdout=log, stderr=log, timeout=220)
                raise
        result = {'scope': 'synthetic-staging', 'activation': 'pass', 'services': sorted(REQUIRED),
                  'memory_limit_mib': 1344, 'content_auth_storage_rls_rpc_preserved': True,
                  'aggregate_cpu_cores_max': 0.75, 'aggregate_memory_high_mib': 768,
                  'aggregate_memory_max_mib': 1408, 'aggregate_swap_max': 0,
                  'keys_preserved': True, 'customer_service_health_preserved': True,
                  'rollback_compose': str(saved), 'cold_snapshot_id': backup['snapshot_id'],
                  'real_data_imported': False, 'production_changed': False,
                  'checked_utc': time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime())}
        (OPS / 'compact-activation-evidence.json').write_text(json.dumps(result, indent=2))
        print(json.dumps(result), flush=True)


if __name__ == '__main__':
    main()
