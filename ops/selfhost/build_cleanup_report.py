"""Build the read-only, pre-approval cleanup evidence and exact proposal tables."""
import collections
import csv
import hashlib
import json
from pathlib import Path
import re

B = Path(__file__).resolve().parent/'evidence'


def load(name):
    return json.loads((B/name).read_text(encoding='utf-8'))


def fmt(n):
    return f'{n/2**30:.3f} GiB' if n >= 2**30 else f'{n/2**20:.2f} MiB'


def states(text):
    result={}
    for line in text.splitlines():
        parts=line.split(None,4)
        if len(parts)>=4:result[parts[0]]=parts[1:4]
    return result


def main():
    audit=load('2026-12-09-cleanup-deep-audit.json')
    archives=load('2026-12-09-cleanup-archives.json')
    baseline=load('2026-12-09-cleanup-baseline.json')
    final=load('2026-12-09-cleanup-after-audit.json')
    deleted=load('2026-12-09-cleanup-deleted-open.json')
    manifests=[load('2026-12-09-cleanup-proposed-A.json'),load('2026-12-09-cleanup-proposed-logs.json')]
    proposed=[]
    for m in manifests:
        for item in m['files']:
            proposed.append(dict(item,backup_verified=m['backup_restore_verified'],
                                 snapshot_id=m.get('backup_snapshot_id')))
    for i,x in enumerate(proposed,1):x['id']=f'A{i:03}'
    assert len({(x['device'],x['inode']) for x in proposed})==len(proposed)
    assert all(x['links']==1 for x in proposed)
    by_path={x['path']:x for x in proposed}
    records={x['path']:dict(x) for x in archives['archives']}
    for x in audit['large_files']+audit['candidates']:records[x['path']]=dict(records.get(x['path'],{}),**x)
    sizes={x['path']:x['allocated_bytes'] for x in audit['directories']}
    for path in ['/var/lib/docker','/var/lib/docker/volumes','/var/lib/postgresql','/var/lib/mysql',
                 '/var/lib/mysql-8.0','/var/backups/alshifa','/var/lib/snapd/snaps','/var/log',
                 '/home/ppluscent.com/.trash','/root/.codex/packages','/root/.cache/puppeteer']:
        records.setdefault(path,{'path':path,'allocated_bytes':sizes.get(path,0),'kind':'directory'})
    for x in proposed:records[x['path']]=dict(records.get(x['path'],{}),**x)
    rows=[]
    for path,x in records.items():
        refs=any([x.get('process_references'),x.get('open_or_mapped_file_count'),x.get('open_or_mapped'),
                  x.get('symlink_references'),x.get('config_references'),x.get('container_references')])
        protected=(path.startswith(('/usr/lib/','/usr/share/','/var/lib/docker/','/var/lib/postgresql/',
                                    '/var/lib/mysql/','/var/lib/mysql-8.0/','/var/lib/snapd/snaps/')) or
                   path in ['/var/lib/docker','/var/lib/docker/volumes','/var/lib/postgresql','/var/lib/mysql',
                            '/var/lib/mysql-8.0','/var/backups/alshifa','/var/lib/snapd/snaps','/swapfile','/cyberpanel.swap'] or
                   '/node_modules/' in path or re.search(r'/(uploads?|auth|\.ssh|\.git)(/|$)',path,re.I))
        if path in by_path:
            group='A';reason=x['reason'];risk='کم؛ بررسی مجدد پیش از حذف الزامی است'
            recovery='بازیابی فایل دقیق از Restic خارج از سرور؛ Hash، مسیر و مالکیت در شواهد ثبت است'
        elif protected or refs:
            group='C';reason='داده، وابستگی بسته، فایل باز یا ارجاع سرویس/پیوند؛ حذف مستقل ممنوع'
            risk='بالا؛ احتمال اختلال یا از دست رفتن اطلاعات';recovery='محفوظ بماند؛ برای حذف پیشنهاد نشده است'
        else:
            group='B';reason='عدم وابستگی کامل، ضرورت نگهداری یا نسخهٔ بازگشت سالم و بازیابی هنوز اثبات نشده'
            risk='نامشخص؛ نیازمند بررسی یا تصمیم مالک'
            recovery='حذف مسدود تا بکاپ رمزگذاری‌شدهٔ اختصاصی خارج از سرور و آزمون Restore همین مورد'
        rows.append({'id':x.get('id',''),'group':group,'path':path,'kind':x.get('kind','file'),
                     'allocated_bytes':x.get('allocated_bytes',0),
                     'verified_proposal_reclaimable_bytes':x.get('allocated_bytes',0) if group=='A' and x['backup_verified'] else 0,
                     'approved_deletion_bytes':0,'hard_links':x.get('links','not enumerated for directory'),
                     'sha256':x.get('sha256',''),'backup_snapshot_id':x.get('snapshot_id',''),
                     'process_refs':len(x.get('process_references',[])),
                     'open_refs':x.get('open_or_mapped_file_count',int(x.get('open_or_mapped',False))),
                     'external_symlink_refs':len(x.get('symlink_references',[])),
                     'config_refs':len(x.get('config_references',[])),
                     'container_refs':len(x.get('container_references',[])),
                     'reason':reason,'risk':risk,'recovery':recovery})
    rows.sort(key=lambda x:(x['group'],-x['allocated_bytes'],x['path']))
    counters=collections.Counter()
    for x in rows:
        counters[x['group']]+=1
        if not x['id']:x['id']=x['group']+f"{counters[x['group']]:05}"
    with (B/'2026-12-09-cleanup-classification.csv').open('w',encoding='utf-8-sig',newline='') as h:
        w=csv.DictWriter(h,fieldnames=list(rows[0]));w.writeheader();w.writerows(rows)
    with (B/'2026-12-09-cleanup-exact-A.csv').open('w',encoding='utf-8-sig',newline='') as h:
        selected=[x for x in rows if x['group']=='A']
        w=csv.DictWriter(h,fieldnames=list(rows[0]));w.writeheader();w.writerows(selected)
    total=sum(x['allocated_bytes'] for x in proposed)
    verified=all(x['backup_verified'] for x in proposed)
    before=states(audit['services_before']['stdout']);after=states(audit['services_after_audit']['stdout'])
    active_changes=[{'unit':k,'before':v,'after':after.get(k)} for k,v in before.items() if v[1]=='active' and after.get(k)!=v]
    free=int(final['disk']['stdout'].splitlines()[1].split()[3])
    critical_changes=[k for k in baseline['services'] if baseline['services'][k]['stdout']!=final['services'][k]['stdout']]
    http_before={x['domain']:(x['exit'],x['result'].split('\t')[:2]) for x in audit['https_baseline']}
    http_changes=[x['domain'] for x in final['https_after_audit'] if http_before[x['domain']]!=(x['exit'],x['result'].split('\t')[:2])]
    summary={'host':'vmi2995128','ip':'157.173.109.255','phase':'pre-approval; nothing deleted',
             'proposal_file_count':len(proposed),'unique_proposal_bytes':total,'offserver_restore_verified':verified,
             'free_bytes_at_baseline':free,'expected_free_bytes_if_proposal_approved':free+total,
             'classification_counts':dict(counters),'active_service_state_changes_during_audit':active_changes,
             'critical_service_pid_start_restart_state_changes':critical_changes,
             'https_status_tls_changes_after_backup':http_changes,
             'native_and_container_database_select1_pass_count':sum(x['exit']==0 and x['stdout'].strip()=='1' for x in final['database_select1'].values()),
             'https_checked':len(audit['https_baseline']),
             'https_transport_success':sum(x['exit']==0 for x in audit['https_baseline']),
             'root_disk_deleted_open_allocated_bytes':deleted['root_disk_deleted_open_allocated_bytes'],
             'reclaimed_bytes':0,'deletion_approved':False,'target_30GiB_proven':False,
             'whole_server_application_restore_proven':False}
    (B/'2026-12-09-cleanup-summary.json').write_text(json.dumps(summary,indent=2),encoding='utf-8')
    lines=['# گزارش پیش از اجرای پاک‌سازی امن نواتیک — ۹ دسامبر ۲۰۲۶','',
           '**وضعیت: فقط ممیزی و بکاپ. هیچ حذف، Restart، Update، تغییر تنظیمات یا انتقال Production انجام نشده است.**','',
           f"هویت: `{audit['hostname']}`، IP `157.173.109.255`، Ubuntu 24.04.3 LTS. زمان ممیزی: {audit['started_utc']} تا {audit['finished_utc']}.",'',
           '## نتیجهٔ قابل تصمیم‌گیری','',
           f"گروه A شامل {len(proposed)} فایل مشخص با مجموع **{total:,} بایت = {total/2**30:.6f} GiB** است. هر فایل inode مستقل و یک hard link دارد؛ مسیر والد در این جمع نیست. صحت بکاپ و بازیابی همهٔ این فایل‌ها: **{'موفق' if verified else 'در حال تکمیل؛ هنوز مجاز به اجرا نیست'}**.",'',
           f"فضای آزاد در خط مبنا {fmt(free)} است؛ با اجرای دقیق همین فهرست، حدود {fmt(free+total)} انتظار می‌رود. رشد عادی لاگ‌ها و فعالیت هم‌زمان سرور باعث اختلاف می‌شود. در این نوبت فضای آزادشده **صفر** است.",'',
           f"آخرین بررسی پس از بکاپ: {final['timestamp_utc']}. تفاوت PID، زمان شروع، NRestarts و وضعیت سرویس‌های اصلی: {len(critical_changes)}؛ تفاوت وضعیت HTTP/TLS دامنه‌ها: {len(http_changes)}. پنج SELECT 1 مجدداً موفق بود. حافظهٔ قابل استفاده حدود {int(final['memory']['stdout'].splitlines()[1].split()[-1])/2**30:.2f} GiB است.",'',
           'آزادسازی امن ۳۰ GiB اثبات نشد. کل حجم Docker، بکاپ‌ها، نسخه‌های قدیمی یا Trash را نمی‌توان فضای اضافی حساب کرد. افزایش هدف مجوز افزایش ریسک نیست.','',
           '## خط مبنای سلامت و محدودیت‌ها','',
           f"- {len(audit['directories'])} مسیر تا عمق پنج؛ حجم هر مسیر شامل همهٔ فرزندان عمیق‌تر است. اسکن du و find بدون خطا انجام شد.",
           f"- {audit['config_files_checked']} فایل تنظیمات برای ارجاع‌های مسیر، Cron، systemd، PM2 ذخیره‌شده و وب‌سرور بررسی شد؛ {len(audit['symlinks'])} پیوند ثبت شد. هیچ مقدار محرمانهٔ تنظیمات در گزارش نیست.",
           f"- {len(archives['archives'])} آرشیف ثبت شد؛ {len(archives['duplicate_groups'])} گروه آرشیف همسان با SHA-256 مشخص شد. مقایسهٔ Hash روی آرشیف‌های هم‌اندازهٔ حداقل ۱ MiB خارج از مسیر سیستم/دیتابیس/وابستگی/Upload و روی گزینه‌های ابزارهای حجیم انجام شد؛ تمام فایل‌های کوچک سیستم Hash نشده‌اند.",
           '- پنج اتصال دیتابیس با SELECT 1 موفق: PostgreSQL و MariaDB اصلی، MySQL الشفا، PostgreSQL آزمایشی Oil و PostgreSQL آزمایشی Net Plus. این آزمون، تأیید تمام گردش‌های مالی/ورود کاربران نیست.',
           '- ۱۲ کانتینر در حال اجرا؛ ۸ سرویس Net Plus دارای وضعیت healthy. پنج کانتینر متوقف MySQL به پوشه‌های واقعی بکاپ دیتابیس متصل‌اند؛ حذف آن‌ها پیشنهاد نشد.',
           f"- از {len(audit['https_baseline'])} دامنه، ۵۲ مورد پاسخ HTTP روی HTTPS دادند؛ این پاسخ‌ها شامل 401 و 410 مورد انتظار نیز هستند. ۸ مورد از ابتدا مشکل DNS/گواهی داشتند؛ فهرست پایین آمده است.",
           f"- تغییر وضعیت سرویس‌های active حین ممیزی: {len(active_changes)}. وضعیت MainPID، زمان شروع و NRestarts سرویس‌های اصلی و ایمیل در baseline ثبت شد؛ Postfix instance نیز در فهرست جامع سرویس‌ها موجود است.",
           '- وضعیت live برنامه‌های PM2 از پردازش‌ها و مسیرهای باز بررسی شد؛ dump.pm2 صرفاً توپولوژی ذخیره‌شده است و معادل تأیید online بودن همهٔ برنامه‌ها نیست.',
           '- چند unit از ابتدا failed بودند، از جمله certbot و logrotate؛ در این مأموریت اصلاح یا Restart نشدند.',
           f"- فایل‌های حذف‌شدهٔ باز روی دیسک اصلی فقط {deleted['root_disk_deleted_open_allocated_bytes']:,} بایت هستند. memfd مربوط به RAM است و در فضای دیسک قابل آزادسازی شمرده نشد.",
           '- هر دو Swap فعال‌اند. هیچ نسخهٔ disabled در Snap وجود ندارد.','',
           '## گروه A — فایل‌های پیشنهادی برای تأیید صریح','',
           'فهرست دقیق همهٔ مسیرها، inode، Hash و snapshot در manifestهای JSON و CSV همراه است. تنها همین فایل‌ها قابل طرح برای حذف هستند؛ نام الگوی زیر مجوز حذف گروهی نیست.','',
           '| بخش | تعداد | حجم یکتا | دلیل و حفاظت |','|---|---:|---:|---|',
           f"| دو فایل کش مستقل Snap | ۲ | {fmt(sum(x['allocated_bytes'] for x in proposed if x['path'].startswith('/var/lib/snapd/cache/')))} | نه بستهٔ نصب‌شده و نه hard link مشترک؛ نسخهٔ رمزگذاری‌شده و Restore فایل دقیق |",
           f"| ZIPهای اضافی AlShifa در پوشه‌های root | ۳ | {fmt(sum(x['allocated_bytes'] for x in proposed if x['path'].startswith('/root/')))} | SHA-256 همسان با دو نسخهٔ انتشار محفوظ در /var/www/alshifa-updates؛ بدون ارجاع شناسایی‌شده |",
           f"| لاگ‌های بسته‌شدهٔ OpenLiteSpeed | ۹۸ | {fmt(sum(x['allocated_bytes'] for x in proposed if x['path'].startswith('/usr/local/lsws/logs/')))} | فایل جاری و دو چرخش جدیدتر محفوظ؛ بدون FD باز/پیوند؛ بدون ارجاع نام فایل در ۱۰۵۱ تنظیم بررسی‌شده |",'',
           'ریسک گروه A کم است، صفر نیست؛ بلافاصله پیش از هر حذف باید Hash، inode، hard link، فایل باز، ارجاع و وضعیت سرویس دوباره تطبیق داده شود. تغییر هر شرط، آن فایل را از دسته خارج می‌کند.','',
           '## گروه B — نیازمند بررسی یا تصمیم مالک','',
           'حجم این ردیف‌ها فضای قطعی قابل آزادسازی نیست. بازیابی این موارد به‌صورت کامل تأیید نشده و در جمع A نیامده‌اند. نسخهٔ قبلی سالم هر نرم‌افزار باید مستقل تعیین و تأیید شود؛ صرف قدیمی بودن نسخه مجوز حذف نیست.','',
           '| مسیر | حجم اندازه‌گیری‌شده | مانع |','|---|---:|---|']
    bpaths=['/home/ppluscent.com/.trash','/root/.cache/puppeteer','/root/deployment-backups','/root/novatech-redesign-backups']
    for path in bpaths:lines.append(f'| `{path}` | {fmt(sizes.get(path,0))} | نیازمند تعیین ضرورت، بررسی وابستگی غیرمستقیم و بکاپ/Restore اختصاصی |')
    lines+=['| `supabase/postgres:17.6.1.136` — image `f519727303f0` | حدود ۱٫۱۶ GiB، اندازهٔ UNIQUE در Docker | کانتینر ندارد، اما image بازگشت نسخهٔ قبلی است؛ ذخیره/Restore مستقل image تأیید نشده |',
            '| نسخه‌های بدون ارجاع مستقیم در CSV | حجم هر مسیر جدا ثبت است | نبود ارجاع، عدم نیاز یا سلامت نسخهٔ بازگشت را اثبات نمی‌کند |',
            '| آرشیف‌ها و بکاپ‌های تکراری سایر مشتریان | در CSV دقیق | برخی شامل Upload هستند؛ Hash همسان به‌تنهایی مجوز حذف نیست |','',
            'کل root یا پوشهٔ release برای حذف پیشنهاد نشده است. بکاپ‌ها و نسخه‌های B فقط با سیاست نگهداری روشن، نگه‌داشت نسخهٔ فعال و حداقل یک نسخهٔ سالم قبلی، بکاپ رمزگذاری‌شدهٔ بیرون سرور و Restore مستقل قابل تبدیل به A هستند.','',
            '## گروه C — محفوظ و ممنوع‌الحذف','',
            '- تمام دیتابیس‌ها، Docker Volumeها و bind mountهای دیتابیس؛ از جمله /var/backups/alshifa/current-updates/*/mysql.',
            '- Uploadها، ایمیل‌ها، فایل‌های احراز هویت، کلیدها، Swap و فایل‌های سیستم و وابستگی‌های برنامه‌ها.',
            '- نسخه‌های فعال، مسیرهای مشترک node_modules و هر نسخه‌ای که پردازش، FD، Cron، systemd، PM2، Nginx، Docker یا symlink به آن ارجاع دارد.',
            '- لاگ‌های باز PM2، Docker و سیستم؛ هیچ truncate، logrotate اجباری یا تغییر پیکربندی پیشنهاد نشده است.',
            '- Codex daemon فعال 0.175.0 و نسخهٔ قبلی 0.174.0، بسته‌های Snap نصب‌شده و پنج کانتینر متوقفِ متصل به بکاپ دیتابیس.','',
            '## بکاپ و بازیابی','',
            '- مقصد، کمپیوتر فعلی و خارج از Contabo است: F:\\NetPlusBackups. ACL این پوشه فقط کاربر فعلی و SYSTEM را مجاز می‌کند.',
            '- داده مستقیماً از SSH به Restic رمزگذاری‌شده جریان یافت؛ فایل آرشیف حجیم روی دیسک سرور ساخته نشد. رمز در فایل خصوصی موجود و خارج از سورس/آرشیف است.',
            '- برای هر مجموعه check --read-data و restore --verify اجرا شد؛ هر ۱۰۳ فایل به فایل مستقل در محیط خصوصی Windows بازیابی و با SHA-256 منبع تطبیق داده شد. هیچ فایل یا باینری بازیابی‌شده اجرا نشد.',
            '- شواهد: 2026-12-09-cleanup-offsite-restore.json و 2026-12-09-cleanup-logs-offsite-restore.json.',
            '- دامنهٔ این اثبات، فایل‌های دقیق A است؛ بکاپ جامع و Restore کامل همهٔ نرم‌افزارها/دیتابیس‌های مشتریان با این کار تأیید نشده است. حذف اطلاعات غیرقابل بازتولید خارج از این دامنه ممنوع می‌ماند.',
            '- بکاپ‌های قبلی Net Plus هم با check --read-data بدون خطا بازبینی شدند؛ آن‌ها بکاپ دیگر مشتریان محسوب نمی‌شوند.','',
            '## اجرای پس از تأیید و برنامهٔ بازگشت','',
            '۱. تأیید فقط برای manifest دقیق A گرفته شود؛ هیچ دستور wildcard، prune عمومی، Restart یا تغییر تنظیمات اجرا نشود.',
            '۲. پیش از اجرا، هویت و خط مبنای زنده، سلامت backup، metadata و Hash همهٔ فایل‌ها و نبود عملیات Snap در حال اجرا تطبیق داده شود. لینک نمادین در مسیر والد، inode تغییرکرده، FD باز یا ارجاع جدید باعث توقف همان مورد شود.',
            '۳. فایل‌های تأییدشده در دسته‌های کوچک و با مسیر دقیق حذف شوند؛ پس از هر دسته df، وضعیت و PID سرویس‌ها، health کانتینرها، پنج SELECT 1 و پاسخ دامنه‌ها با خط مبنا مقایسه شود. هر افت جدید باعث توقف فوری می‌شود.',
            '۴. بازگشت: فایل دقیق از snapshot مستقل بازیابی، Hash تأیید و با مسیر و uid/gid/mode ثبت‌شده برگردانده شود. فایل تازهٔ هم‌نام بازنویسی نشود. برای این فایل‌ها Restart لازم نیست؛ اگر بازیابی بدون اختلال ممکن نباشد ادامهٔ حذف ممنوع است.',
            '۵. حجم واقعاً آزادشده فقط از اختلاف df قبل و بعد ثبت شود؛ تا قبل از اجرا صفر است.','',
            '## مشکلات HTTPS موجود پیش از هر حذف','', '| دامنه | خطای curl | نتیجه |','|---|---:|---|']
    for x in audit['https_baseline']:
        if x['exit']:lines.append(f"| `{x['domain']}` | {x['exit']} | {'DNS' if x['exit']==6 else 'اعتبارسنجی گواهی TLS'} |")
    lines+=['','## فایل‌های همراه','',
            '- 2026-12-09-cleanup-exact-A.csv: فهرست دقیق پیشنهادی؛ هیچ حذف تأییدشده‌ای وجود ندارد.',
            '- 2026-12-09-cleanup-classification.csv: طبقه‌بندی مسیرها و آرشیف‌های ممیزی‌شده، دلیل، ریسک و مسیر بازیابی.',
            '- 2026-12-09-cleanup-deep-audit.json: شواهد مسیرها، ارجاع‌ها، سرویس‌ها، Docker و HTTPS.',
            '- 2026-12-09-cleanup-archives.json: آرشیف‌ها و گروه‌های Hash همسان.',
            '- 2026-12-09-cleanup-summary.json: جمع بدون تکرار و وضعیت توقف پیش از تأیید.']
    (B/'2026-12-09-cleanup-preapproval-report.md').write_text('\n'.join(lines)+'\n',encoding='utf-8')
    print(json.dumps(summary,indent=2))


if __name__=='__main__':
    main()
