"""Physically recover exact PPlus B files on the private off-server disk. No deletion."""
import datetime
import hashlib
import json
from pathlib import Path
import shutil
import tarfile
import zipfile

E = Path(__file__).resolve().parent / 'evidence'


def main():
    read = lambda name: json.loads((E / ('2026-12-09-cleanup-B-' + name + '.json')).read_text(encoding='utf-8'))
    backups = {g: read(g + '-backup') for g in ('pplus', 'extras')}
    for b in backups.values():
        assert b['restic_read_data_passed'] and b['restic_restore_verify_passed']
    rows = read('trash-reconciliation')['trash_regular_files_excluding_archives']
    zips = [x['files'][0] for x in read('candidates')['items'] if x['type'] == 'file']
    target = Path('F:/NetPlusBackups/server-cleanup-B-trash-physical-restore-20261209')
    target.mkdir(exist_ok=True)
    mapping = {}

    def recover(source, meta):
        dest = target / ('file-%04d' % len(mapping)) / 'payload.bin'
        dest.parent.mkdir(exist_ok=False)
        with dest.open('xb') as out:
            shutil.copyfileobj(source, out, length=1024 * 1024)
        with dest.open('rb') as f:
            digest = hashlib.file_digest(f, 'sha256').hexdigest()
        assert digest == meta['sha256'] and dest.stat().st_size == meta['size']
        mapping[meta['path']] = dict(meta, recovered_payload=str(dest), physical_sha256_verified=True)

    for group, expected in [('pplus', zips), ('extras', [r for r in rows if not r['archive_matches']])]:
        wanted = {r['path'].lstrip('/'): r for r in expected}
        with tarfile.open(backups[group]['restored_archive'], 'r|gz') as archive:
            for member in archive:
                assert member.isfile() and member.name in wanted
                with archive.extractfile(member) as f:
                    recover(f, wanted.pop(member.name))
        assert not wanted
    handles = {r['path']: zipfile.ZipFile(mapping[r['path']]['recovered_payload']) for r in zips}
    try:
        for row in rows:
            if row['path'] in mapping:
                continue
            match = row['archive_matches'][0]
            with handles[match['archive']].open(match['member']) as f:
                recover(f, row)
    finally:
        for f in handles.values():
            f.close()
    assert len(mapping) == 301
    result = {'utc': datetime.datetime.now(datetime.timezone.utc).isoformat(),
              'physical_file_count': len(mapping), 'all_301_file_sizes_and_sha256_verified': True,
              'case_sensitive_original_paths_preserved_in_manifest': True,
              'original_posix_mode_uid_gid_preserved_in_manifest': True,
              'restored_code_executed': False, 'B_deletion_performed': False,
              'target': str(target), 'files': list(mapping.values())}
    (target / 'recovery-map.json').write_text(json.dumps(result, indent=2), encoding='utf-8')
    (E / '2026-12-09-cleanup-B-trash-physical-restore.json').write_text(json.dumps(result, indent=2), encoding='utf-8')
    print(json.dumps({k: v for k, v in result.items() if k != 'files'}, indent=2))


if __name__ == '__main__':
    main()
