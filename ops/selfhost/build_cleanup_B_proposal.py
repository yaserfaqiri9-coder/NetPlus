"""Build a reviewable B proposal only after all recovery gates pass. No deletion."""
import csv
import datetime
import hashlib
import json
from pathlib import Path

E=Path(__file__).resolve().parent/'evidence'
def read(name):return json.loads((E/('2026-12-09-'+name+'.json')).read_text(encoding='utf-8'))


def main():
    backed_up_candidates=read('cleanup-B-candidates')['items']
    retain_prefixes=[
        '/home/nerkhyab.novatechsoft.com/releases/20261103-082329-previous/',
        '/home/tazarotein.novatechsoft.com/releases/20261202_update_r1/']
    candidates=[x for x in backed_up_candidates if not any(x['path'].startswith(p) for p in retain_prefixes)]
    duplicates=read('cleanup-B-duplicate-candidates')['items']
    duplicate_restore=read('cleanup-B-duplicates-physical-restore')
    assert duplicate_restore['all_9_archive_hashes_and_sizes_verified']
    candidates += duplicates
    trash=read('cleanup-B-trash-reconciliation')['trash_regular_files_excluding_archives']
    restore=read('cleanup-B-trash-physical-restore')
    posix=read('cleanup-B-dependencies-posix-restore')
    backups={g:read('cleanup-B-'+g+'-backup') for g in ['dependencies','pplus','extras','duplicates']}
    assert restore['all_301_file_sizes_and_sha256_verified']
    assert backups['dependencies']['posix_runtime_restore_tested']
    assert all(b['restic_read_data_passed'] and b['restic_restore_verify_passed'] for b in backups.values())
    allfiles=[f for x in candidates for f in x['files']]+trash
    duplicate_paths={x['path']:x['retained_identical_archive'] for x in duplicates}
    trash_by_path={x['path']:x for x in trash}
    reviewed=[]
    for f in allfiles:
        path=f['path'];retained=duplicate_paths.get(path,'')
        if retained:
            group='duplicates';reason='Exact duplicate; retained server copy freshly rehashed';risk='Retained local copy and tested encrypted off-server copy required'
        elif '/node_modules/' in path:
            group='dependencies';reason='Extra inactive dependency tree; newer previous release retained';risk='Restore exact dependency tree before using this historical release'
        elif path in trash_by_path and not trash_by_path[path]['archive_matches']:
            group='extras';reason='Historical static file preserved outside server';risk='Unique history; retain tested off-server backup'
        else:
            group='pplus';reason='Inactive Trash archive or exact archived static file';risk='Retain tested off-server backup; restore original path and metadata if needed'
        reviewed.append(dict(f,classification='B-awaiting-explicit-approval',backup_group=group,
                             backup_repository=backups[group]['repository'],backup_snapshot=backups[group]['snapshot_id'],
                             retained_server_copy=retained,reason=reason,risk=risk,
                             dependency_recheck_required_before_deletion=True))
    allfiles=reviewed
    assert len({f['path'] for f in allfiles})==len(allfiles)
    inodes={}
    for f in allfiles:
        if f.get('type')=='symlink':continue
        key=(f['device'],f['inode'])
        inodes.setdefault(key,[]).append(f)
    assert all(len(v)==v[0]['links'] for v in inodes.values())
    allocated=sum(v[0]['allocated_bytes'] for v in inodes.values())
    rows=[]
    for x in candidates:
        seen=set();size=0
        for f in x['files']:
            if f.get('type')=='symlink':continue
            key=(f['device'],f['inode'])
            if key not in seen:size+=f['allocated_bytes'];seen.add(key)
        rows.append({'path':x['path'],'allocated_unique_regular_bytes':size,'scope':'exact archived tree' if x['type']!='file' else 'exact file'})
    rows.append({'path':'/home/ppluscent.com/.trash (299 exact regular files only)',
                 'allocated_unique_regular_bytes':sum(x['allocated_bytes'] for x in trash),'scope':'explicit manifest, preserve other entries'})
    result={'utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'approved':False,'B_deletion_performed':False,
            'allocated_unique_regular_bytes':allocated,'folder_and_symlink_blocks_not_claimed':True,
            'concurrent_staging_work_owner_confirmed':True,'fresh_predeletion_baseline_and_reference_checks_required':True,
            'retained_archive_copies':{x['path']:x['retained_identical_archive'] for x in duplicates},
            'backed_up_but_excluded_to_preserve_immediate_previous_release':[x['path'] for x in backed_up_candidates if any(x['path'].startswith(p) for p in retain_prefixes)],
            'rows':rows,'backups':{g:{k:v for k,v in b.items() if k not in ['directory_metadata','source_roots']} for g,b in backups.items()},
            'files':allfiles}
    out=E/'2026-12-09-cleanup-B-exact-proposal.json'
    out.write_text(json.dumps(result,indent=2),encoding='utf-8')
    with (E/'2026-12-09-cleanup-B-exact-proposal.csv').open('w',encoding='utf-8-sig',newline='') as f:
        writer=csv.DictWriter(f,fieldnames=['path','type','size','allocated_bytes','device','inode','links','sha256','link',
                                          'classification','backup_group','backup_repository','backup_snapshot','retained_server_copy',
                                          'reason','risk','dependency_recheck_required_before_deletion'],extrasaction='ignore')
        writer.writeheader();writer.writerows(allfiles)
    a=read('cleanup-A-execution')
    final_health=read('cleanup-B-final-health')
    result['final_read_only_health_evidence']='2026-12-09-cleanup-B-final-health.json'
    result['current_available_bytes']=final_health['available_bytes']
    result['expected_available_bytes_after_approved_B']=final_health['available_bytes']+allocated
    out.write_text(json.dumps(result,indent=2),encoding='utf-8')
    lines=['# نتیجه A و پیشنهاد جدید B — ۹ دسامبر ۲۰۲۶','',
           '## نتیجه انجام‌شده',
           '۱۰۳ فایل دقیق گروه A در ۸ دسته حذف شدند؛ بررسی‌های هر دسته اختلافی نشان ندادند. افزایش واقعی فضای آزاد: '+f"{a['observed_total_free_bytes_increase']/1024**3:.6f} GiB.",
           f"فضای آزاد پیش از A: {a['preflight']['health']['available_bytes']:,} بایت؛ پس از A: {a['batches'][-1]['health_after']['available_bytes']:,} بایت.",
           'تغییرات بعدی Supabase Staging با کار هم‌زمان تأییدشدهٔ مالک همراه بوده‌اند؛ برای Staging ادعای ثبات قبل و بعد نمی‌شود.',
           '', '## گروه B — هنوز حذف نشده؛ نیازمند تأیید صریح',
           '| مسیر دقیق / محدوده | فضای فایل‌های یکتا (GiB) |','|---|---:|']
    lines += [f"| `{r['path']}` | {r['allocated_unique_regular_bytes']/1024**3:.6f} |" for r in rows]
    lines += ['',f'مجموع بدون شمارش دوباره hard link یا والد و فرزند: **{allocated:,} بایت = {allocated/1024**3:.6f} GiB**. بلوک پوشه‌ها و symlinkها در این برآورد منظور نشده‌اند.',
              f"فضای آزاد در بررسی پایانی: {final_health['available_bytes']/1024**3:.3f} GiB؛ برآورد پس از حذف تأییدشدهٔ B: {(final_health['available_bytes']+allocated)/1024**3:.3f} GiB. مصرف هم‌زمان سرویس‌ها می‌تواند این عدد را تغییر دهد.",
              'منبع، تنظیمات، env، uploads و نسخه‌های کامل نرم‌افزار حفظ می‌شوند. فقط node_modules مسیرهای مشخص پیشنهاد شده‌اند. بازگردانی این وابستگی‌ها باید پیش از استفاده از نسخه تاریخی انجام شود؛ اجرای واقعی نسخه‌های تاریخی آزمایش نشده است.',
              'دو پوشه node_modules نسخهٔ previous در Nerkhyab و node_modules نسخهٔ ۲ دسامبر Tazarotein بکاپ شده‌اند ولی از پیشنهاد حذف کنار گذاشته شدند تا نسخهٔ قبلی آمادهٔ بازگشت باقی بماند. برای Hekmat نسخهٔ ۲۸ نوامبر و مسیر مشترک 1540، و برای Novatech نسخهٔ editing_sharing_final حفظ می‌شوند. سلامت عملکرد مالی نسخه‌های تاریخی در این ممیزی آزمایش نشده است.',
              '۲۷۲ فایل Trash از اعضای آرشیف با SHA-256 یکسان قابل بازیابی‌اند؛ ۲۷ فایل تاریخی دیگر جداگانه بکاپ شده‌اند. دو ZIP و تمام ۲۹۹ فایل به‌صورت واقعی روی دیسک خارجی بازیابی و با SHA-256 و اندازه تأیید شده‌اند.',
              '۹ آرشیف تکراری دیگر نیز روی دیسک خارجی بازیابی شده‌اند و نسخه همسان هرکدام روی سرور حفظ می‌شود. SHA-256 نسخه‌های باقی‌مانده دوباره بررسی شد؛ نگاشت مسیر retained_identical_archive در فهرست duplicate-candidates.json ثبت است.',
              'بازیابی وابستگی‌ها در محیط Linux ایزوله، بدون شبکه، بدون اجرای کد بازیابی‌شده و با حفظ UID/GID، mode، symlink و hard link آزمایش شد.',
              '', '## بکاپ‌های خارج از سرور']
    for g,b in backups.items():lines += [f"- {g}: `{b['repository']}`؛ snapshot `{b['snapshot_id']}`؛ بررسی کامل read-data و restore --verify موفق."]
    lines += ['', '## نسخه‌های همسان آرشیف‌ها که روی سرور حفظ می‌شوند']
    for x in duplicates:lines += [f"- پیشنهاد: `{x['path']}`؛ حفظ: `{x['retained_identical_archive']}`."]
    lines += ['', 'بکاپ‌های اصلی A: `F:\\NetPlusBackups\\server-cleanup-20261209` و `F:\\NetPlusBackups\\server-cleanup-logs-20261209`؛ هر ۱۰۳ فایل دوباره بازیابی و hash بررسی شد.',
              '', '## حفاظت و محدودیت‌ها',
              '- گروه C، دیتابیس‌ها، Docker Volumeها، swap، داده مشتریان و بکاپ‌های لازم دست‌نخورده‌اند.',
              '- Docker image بدون استفاده، نسخه قبلی PostgreSQL است و برای بازگشت حفظ شد؛ عدد کلی reclaimable مجوز حذف لایه‌های مشترک نیست.',
              '- نسخه فعلی و قبلی Codex، Snapهای جاری و Puppeteer مرتبط با کد مشتریان حفظ شدند.',
              '- پوشه‌های کامل نسخه‌های قدیمی به دلیل فایل‌های داده/تنظیمات و مسیرهای بازگشت پیشنهاد حذف ندارند.',
              '- هدف ۳۰ GiB اثبات نشده است. ظرفیت با این پیشنهاد نیز باید جداگانه برای Supabase بررسی شود.',
              '- نتیجهٔ بررسی پایانی فقط‌خواندنی: '+json.dumps(final_health['comparison'],ensure_ascii=False),
              '- پیش از هر حذف B: تأیید همین manifest، بررسی دوباره وابستگی و hash، اتمام فرایند بکاپ، خط مبنای زنده جدید با توجه به کار هم‌زمان، و اجرا در دسته‌های کوچک لازم است.',
              '',f"SHA-256 فهرست دقیق JSON: `{hashlib.sha256(out.read_bytes()).hexdigest()}`",'']
    (E/'2026-12-09-cleanup-A-result-and-B-proposal.md').write_text('\n'.join(lines),encoding='utf-8')
    print(json.dumps({'allocated_bytes':allocated,'GiB':allocated/1024**3,'exact_entries':len(allfiles),'approved':False}))


if __name__=='__main__':main()
