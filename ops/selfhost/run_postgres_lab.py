"""Run synthetic SQL suites in a labelled, capped, disposable PostgreSQL container.

Run only on Linux, from a copy of this project under /opt/netplus/lab-source.
Uses an already-present postgres:16 image; never downloads an image or touches host databases.
Install pg@8.16.3 separately under /opt/netplus/lab-driver with npm --ignore-scripts.
"""
import json
import os
from pathlib import Path
import secrets
import shutil
import socket
import subprocess
import time

ROOT = Path(__file__).resolve().parents[2]
LAB = Path('/opt/netplus/lab-private')
NAME = 'netplus-migration-synthetic-lab'
LABEL = 'com.novatech.netplus.synthetic-lab'
SUITES = ['catalog-preview-images', 'catalog-lifecycle', 'financial-reporting', 'assistance', 'payment-workflow']


def run(args, **kwargs):
    return subprocess.run(args, check=True, **kwargs)


def main():
    import fcntl
    if str(ROOT) != '/opt/netplus/lab-source':
        raise SystemExit('Refusing to run outside the isolated lab tree')
    if shutil.disk_usage('/opt').free < 2 * 1024**3:
        raise SystemExit('Insufficient lab disk headroom')
    available = int(next(x.split()[1] for x in Path('/proc/meminfo').read_text().splitlines() if x.startswith('MemAvailable:')))
    if available < 1024 * 1024:
        raise SystemExit('Insufficient lab RAM headroom')
    with socket.socket() as sock:
        sock.bind(('127.0.0.1', 55491))
    run(['docker', 'image', 'inspect', 'postgres:16'], stdout=subprocess.DEVNULL)
    existing = subprocess.run(['docker', 'container', 'inspect', NAME], capture_output=True)
    if existing.returncode == 0:
        raise SystemExit('Lab name already exists; inspect it rather than replacing it')
    LAB.mkdir(mode=0o700, parents=True, exist_ok=True)
    lock = (LAB / 'runner.lock').open('w')
    fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
    run_id = secrets.token_hex(16)
    config = {'host': '127.0.0.1', 'port': 55491, 'database': 'netplus_lab', 'user': 'postgres',
              'password': secrets.token_hex(32)}
    config_path = LAB / 'connection.json'
    config_path.write_text(json.dumps(config)); config_path.chmod(0o600)
    env_path = LAB / 'postgres.env'
    env_path.write_text('POSTGRES_DB=netplus_lab\nPOSTGRES_PASSWORD=' + config['password'] + '\n')
    env_path.chmod(0o600)
    node_env = dict(os.environ, NETPLUS_LAB_CONFIG=str(config_path), NETPLUS_LAB_DRIVER='/opt/netplus/lab-driver')
    tests = ROOT / 'supabase/tests'
    shutil.copyfile(ROOT / 'ops/selfhost/postgres-adapter.mjs', tests / 'postgres-adapter.mjs')
    results = []
    container_id = None
    try:
        container_id = subprocess.check_output(['docker', 'run', '-d', '--name', NAME, '--label', LABEL + '=' + run_id,
             '--memory=256m', '--memory-swap=256m', '--cpus=0.5', '--pids-limit=128',
             '--security-opt=no-new-privileges:true', '--log-driver=local', '--log-opt=max-size=5m',
             '--tmpfs', '/var/lib/postgresql/data:rw,size=268435456',
             '--publish', '127.0.0.1:55491:5432', '--env-file', str(env_path),
             'postgres:16', '-c', 'shared_buffers=16MB', '-c', 'max_connections=15'], text=True).strip()
        for _ in range(60):
            if subprocess.run(['docker', 'exec', NAME, 'pg_isready', '-h', '127.0.0.1', '-U', 'postgres'], stdout=subprocess.DEVNULL).returncode == 0:
                break
            time.sleep(1)
        else:
            raise RuntimeError('Lab database did not become ready')
        for index, name in enumerate(SUITES):
            if index:
                run(['docker', 'exec', NAME, 'psql', '-U', 'postgres', '-d', 'postgres', '-v', 'ON_ERROR_STOP=1',
                     '-c', 'DROP DATABASE netplus_lab WITH (FORCE)',
                     '-c', 'DROP ROLE anon, authenticated, service_role', '-c', 'CREATE DATABASE netplus_lab'], stdout=subprocess.DEVNULL)
            script = (tests / (name + '.local.test.mjs')).read_text()
            script = script.replace("'@electric-sql/pglite'", "'./postgres-adapter.mjs'")
            script = script.replace('"@electric-sql/pglite"', '"./postgres-adapter.mjs"')
            if '@electric-sql/pglite' in script or './postgres-adapter.mjs' not in script:
                raise RuntimeError('Unsupported fixture import')
            output = tests / (name + '.realpg.lab.mjs')
            output.write_text(script + '\nawait db.close();\n')
            run(['node', str(output), str(ROOT)], env=node_env, timeout=90)
            results.append({'suite': name, 'postgres': '16', 'result': 'pass', 'data': 'synthetic-only'})
        # A real logical restore drill, including all test-defined schemas, RLS and RPCs.
        dump = LAB / 'synthetic.dump'
        with dump.open('wb') as handle:
            run(['docker', 'exec', NAME, 'pg_dump', '-U', 'postgres', '-Fc', 'netplus_lab'], stdout=handle)
        run(['docker', 'exec', NAME, 'createdb', '-U', 'postgres', 'netplus_restore'])
        with dump.open('rb') as handle:
            run(['docker', 'exec', '-i', NAME, 'pg_restore', '-U', 'postgres', '--single-transaction',
                 '--exit-on-error', '-d', 'netplus_restore'], stdin=handle)
        query = """SELECT jsonb_build_object(
          'wallets',(SELECT jsonb_agg(to_jsonb(w) ORDER BY w.id) FROM public.wallets w),
          'orders',(SELECT jsonb_agg(to_jsonb(o) ORDER BY o.id) FROM public.orders o),
          'ledger',(SELECT jsonb_agg(to_jsonb(l) ORDER BY l.id) FROM public.ledger_transactions l),
          'deposits',(SELECT jsonb_agg(to_jsonb(d) ORDER BY d.id) FROM public.deposit_requests d),
          'policies',(SELECT jsonb_agg(to_jsonb(p) ORDER BY p.schemaname,p.tablename,p.policyname) FROM pg_policies p),
          'functions',(SELECT jsonb_agg(pg_get_functiondef(p.oid) ORDER BY n.nspname,p.proname,pg_get_function_identity_arguments(p.oid))
                       FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
                       WHERE n.nspname IN ('public','auth','storage','arianagame_private') AND p.prokind='f'))::text"""
        snapshots = [subprocess.check_output(['docker','exec',NAME,'psql','-U','postgres','-d',db,'-At','-c',query])
                     for db in ['netplus_lab','netplus_restore']]
        if snapshots[0] != snapshots[1]:
            raise RuntimeError('Restore data/security fingerprint mismatch')
        import hashlib
        evidence = {'suites': results, 'logical_restore': 'pass', 'data': 'synthetic-only',
                    'fingerprint_sha256': hashlib.sha256(snapshots[0]).hexdigest(),
                    'production_touched': False, 'auth_google_totp_storage_http_verified': False}
        (LAB / 'lab-evidence.json').write_text(json.dumps(evidence, indent=2))
        print(json.dumps(evidence))
    except Exception:
        if container_id:
            state = json.loads(subprocess.check_output(['docker','inspect','--format','{{json .State}}',container_id]))
            print(json.dumps({'lab_failed': True, 'oom_killed': state.get('OOMKilled'), 'exit_code': state.get('ExitCode')}))
            subprocess.run(['docker','logs','--tail','30',container_id], check=False)
        raise
    finally:
        if container_id:
            labels = json.loads(subprocess.check_output(['docker','inspect','--format','{{json .Config.Labels}}', container_id]))
            if labels.get(LABEL) != run_id:
                raise RuntimeError('Lab identity changed; refusing cleanup')
            run(['docker', 'rm', '-f', container_id], stdout=subprocess.DEVNULL)


if __name__ == '__main__':
    main()
