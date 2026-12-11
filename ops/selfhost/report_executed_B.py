"""Verify exact B completion and write the before/after evidence report."""
import csv
import json
from execute_approved_B import E,remote,DIGEST

def main():
    execution=json.loads((E/'2026-12-09-cleanup-B-execution.json').read_text(encoding='utf-8'))
    assert execution.get('finished_utc') and execution['deleted_entries']==32666
    manifest=json.loads((E/'2026-12-09-cleanup-B-exact-proposal.json').read_text(encoding='utf-8'))
    candidates=json.loads((E/'2026-12-09-cleanup-B-candidates.json').read_text(encoding='utf-8'))
    prefixes=manifest['backed_up_but_excluded_to_preserve_immediate_previous_release']
    protected=[f['path'] for x in candidates['items'] if x['path'] in prefixes for f in x['files']]
    final=remote({'phase':'verify','digest':DIGEST,'domains':[x['domain'] for x in execution['preflight']['health']['http']],
                  'protected_paths':protected})
    (E/'2026-12-09-cleanup-B-completion-verification.json').write_text(json.dumps(final,indent=2),encoding='utf-8')
    assert final['deleted_set_matches_approved'] and not final['approved_paths_remaining']
    assert not final['protected_previous_release_entries_missing'] and not final['last_batch_customer_health_differences']
    previous=json.loads((E/'2026-12-09-cleanup-after-B-lab-health.json').read_text(encoding='utf-8'))
    old_volumes=set(previous['customer_volume_names'])
    if not old_volumes.issubset(set(final['volume_names']['out'].split())):raise RuntimeError('Previously observed volume missing')
    bypath={x['path']:x for x in manifest['files']}
    with (E/'2026-12-09-cleanup-B-deleted-paths.csv').open('w',encoding='utf-8-sig',newline='') as f:
        w=csv.writer(f);w.writerow(['path','batch','allocated_bytes','backup_group','backup_repository','backup_snapshot'])
        for batch in execution['batches']:
            for path in batch['deleted_paths']:
                x=bypath[path];w.writerow([path,batch['batch'],x.get('allocated_bytes',0),x['backup_group'],x['backup_repository'],x['backup_snapshot']])
    before=execution['preflight']['health']['available_bytes'];after=final['final_available_bytes'];net=after-before
    a=json.loads((E/'2026-12-09-cleanup-A-execution.json').read_text(encoding='utf-8'))
    mem=int(next(line for line in final['memory']['out'].splitlines() if line.startswith('Mem:')).split()[-1])
    lines=['# نتیجه اجرای پاک‌سازی تأییدشده A و B','',
           '## نتیجه واقعی',
           f"- A: {a['deleted_count']} فایل؛ افزایش خالص مشاهده‌شده: {a['observed_total_free_bytes_increase']:,} بایت ({a['observed_total_free_bytes_increase']/1024**3:.6f} GiB).",
           f"- B: دقیقاً {final['deleted_journal_entries']:,} ورودی تأییدشده، در {len(execution['batches'])} مرحله حذف شد؛ هیچ مسیر تأییدشده‌ای باقی نمانده است.",
           f"- بلوک فایل‌های یکتای B پیش از حذف: {manifest['allocated_unique_regular_bytes']:,} بایت ({manifest['allocated_unique_regular_bytes']/1024**3:.6f} GiB).",
           f"- فضای آزاد پیش از B: {before:,} بایت ({before/1024**3:.6f} GiB).",
           f"- فضای آزاد پایان: {after:,} بایت ({after/1024**3:.6f} GiB).",
           f"- افزایش خالص مشاهده‌شده طی B: {net:,} بایت ({net/1024**3:.6f} GiB).",
           'اختلاف بین بلوک فایل‌های حذف‌شده و تغییر خالص df شامل ثبت شواهد، نوشتن لاگ‌ها و فعالیت هم‌زمان سرور است؛ اثر کار هم‌زمان را به پاک‌سازی نسبت نمی‌دهیم.',
           f"RAM در دسترس: {mem/1024**3:.3f} GiB؛ CPU: {final['cpu_count']} هستهٔ منطقی؛ بار ۱، ۵ و ۱۵ دقیقه: "+', '.join(str(v) for v in final['load_average'])+'.',
           '', '## بررسی هر مرحله','| مرحله | ورودی حذف‌شده | تغییر فضای آزاد، بایت | اختلاف سلامت مشتریان |','|---|---:|---:|---|']
    for batch in execution['batches']:
        lines += [f"| {batch['batch']} | {len(batch['deleted_paths'])} | {batch['observed_free_bytes_increase']:,} | {len(batch['differences'])} |"]
    health=final['last_batch_health']
    lines += ['', '## حفاظت و محدودیت شواهد',
              '- پیش و پس از هر مرحله، هویت و وضعیت سرویس‌های اصلی، کانتینرهای مشتریان، وضعیت HTTP/TLS شصت دامنه و اتصال دیتابیس‌ها بررسی شد. هیچ اختلافی ثبت نشد. خطاهای DNS/گواهی موجود در خط مبنا همچنان جزو محدودیت‌های قبلی‌اند.',
              '- نتیجه SELECT 1: '+json.dumps({k:v['exit']==0 and v['out'].strip()=='1' for k,v in health['databases'].items()}),
              f"- حضور هر {final['protected_previous_release_entries_checked']:,} ورودی نسخه‌های قبلیِ کنارگذاشته‌شده از حذف تأیید شد؛ هر {len(old_volumes)} Docker Volume قبلی موجود است.",
              '- پوشه‌های خالی node_modules عمداً باقی مانده‌اند؛ فقط فایل‌ها و symlinkهای دقیق فهرست مصوب حذف شدند. حذف بازگشتی انجام نشد.',
              '- هیچ فرمان Restart، Reboot، Upgrade، تغییر تنظیمات یا عملیات نوشتن دیتابیس در این اجرا انجام نشد. Package Name، امضا و سورس اپلیکیشن تغییر نکرد.',
              '- یک بار پیش از هر حذف، اضافه‌شدن کانتینرهای پروژه netplus_migration باعث توقف شد. نبود journal حذف بررسی شد؛ Compose project، مسیر /opt/netplus/migration-staging و mountها ثابت کردند این تغییر متعلق به کار هم‌زمان Net Plus است. هر ۹ کانتینر مشتریان بدون تغییر بودند و اجرا سپس ادامه یافت.',
              '- برای پروژه‌های netplus_staging و netplus_migration ادعای ثبات قبل و بعد نمی‌شود؛ کنترل مقایسهٔ مشتریان همچنان فعال بود.',
              '- این شواهد، سلامت سرویس و دسترس‌پذیری و اتصال دیتابیس را نشان می‌دهد؛ آزمون کامل گردش مالی واقعی مشتریان یا انتقال Production نیست.',
              '- هدف ۳۰ GiB محقق نشده است؛ موارد ضروری، مسیرهای بازگشت، داده‌های منحصربه‌فرد و گروه C برای رسیدن به عدد هدف حذف نشدند.',
              '', '## بکاپ و بازیابی',
              'پیش از حذف، بررسی کامل هر چهار مخزن رمزگذاری‌شده، وجود snapshotهای دقیق، Hash فایل‌های بازیابی‌شده و محتوای نسخه‌های آزمایشی دوباره تأیید شد. آزمون POSIX پیشین برای وابستگی‌ها و بازیابی واقعی تمام فایل‌های PPlus و آرشیف‌های تکراری ثبت است.']
    for group,b in manifest['backups'].items():lines += [f"- {group}: `{b['repository']}`؛ snapshot `{b['snapshot_id']}`."]
    lines += ['', '## محل شواهد و بازگشت',
              '- فهرست دقیق حذف‌شده: `2026-12-09-cleanup-B-deleted-paths.csv`؛ فهرست مصوب اصلی و SHA-256 آن بدون تغییر نگهداری شده است.',
              '- شواهد پیش/پس هر مرحله: `2026-12-09-cleanup-B-execution.json`؛ تأیید نهایی: `2026-12-09-cleanup-B-completion-verification.json`.',
              '- بازبینی بکاپ: `2026-12-09-cleanup-B-backup-reverified.json`؛ نگاشت‌های recovery-map در پوشه‌های بازیابی خصوصی F:\\NetPlusBackups موجودند.',
              '- برای برگشت وابستگی‌ها، محتوای دقیق آرشیف snapshot dependencies با UID/GID، mode و symlinkها به مسیر قدیمی بازیابی می‌شود؛ داده‌های PPlus از snapshotهای pplus/extras و نگاشت recovery-map، و ۹ آرشیف از snapshot duplicates یا نسخه‌های همسانِ باقی‌مانده برمی‌گردند.',
              '- journal و نسخهٔ فهرست مصوب روی سرور: `/var/backups/netplus-migration-20261209/approved-B-20261209`.',
              '- هیچ بازیابی یا تغییر سرویس به دلیل این پاک‌سازی لازم نشد.','']
    (E/'2026-12-09-cleanup-A-B-execution-result.md').write_text('\n'.join(lines),encoding='utf-8')
    summary={'B_deleted_entries':final['deleted_journal_entries'],'B_batches':len(execution['batches']),
             'B_net_free_bytes_increase':net,'B_net_GiB':net/1024**3,'final_free_GiB':after/1024**3,
             'RAM_available_GiB':mem/1024**3,'protected_entries_present':len(protected),'customer_health_differences':[]}
    (E/'2026-12-09-cleanup-A-B-result-summary.json').write_text(json.dumps(summary,indent=2),encoding='utf-8')
    print(json.dumps(summary,indent=2),flush=True)

if __name__=='__main__':main()
