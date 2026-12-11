"""Align release checks with the native API; retain signer, MFA and cutover evidence gates."""
from pathlib import Path
import re
root=Path(__file__).resolve().parents[2]
p=root/'app/build.gradle.kts';s=p.read_text(encoding='utf-8')
s=s.replace('"SUPABASE_URL"','"API_URL"').replace('"SUPABASE_PUBLISHABLE_KEY"','"API_PROTOCOL"')
s=s.replace('backend.host.lowercase() in setOf("wplwkxppjsiddwkjwlot.supabase.co", "netplus.novatechsoft.com")','backend.host.lowercase() == "netplus.novatechsoft.com"')
s=s.replace('      "https://wplwkxppjsiddwkjwlot.supabase.co", "https://wplwkxppjsiddwkjwlot.supabase.co/",\n','')
s=re.sub(r'values.getProperty\("API_PROTOCOL"\)\?\.trim\(\)\?\.matches\(Regex\("sb_publishable_\[A-Za-z0-9_-\]\+"\)\) == true',
         'values.getProperty("API_PROTOCOL")?.trim() == "jahannet-v1"',s)
s=s.replace('Release requires a Supabase publishable key, not a server key.','Release requires the dedicated Jahan Net API protocol.')
s=s.replace('Private prelaunch requires a Supabase publishable key, not a server key.','Private prelaunch requires the dedicated Jahan Net API protocol.')
s=s.replace('host?.lowercase() != "wplwkxppjsiddwkjwlot.supabase.co"','host?.lowercase() != "netplus.novatechsoft.com"')
s=s.replace('check(evidence.getProperty("production_backend_url") == "https://netplus.novatechsoft.com" &&',
 '''check(evidence.getProperty("backend_architecture") == "postgresql-node-hono" &&
        evidence.getProperty("native_api_security_and_finance_verified") == "true" &&
        evidence.getProperty("legacy_supabase_services_stopped") == "true" &&
        evidence.getProperty("production_backend_url") == "https://netplus.novatechsoft.com" &&''')
p.write_text(s,encoding='utf-8')
(root/'.env.example').write_text('''# Public client configuration only. No database, OAuth, signing or server secrets.
API_URL=YOUR_API_URL
API_PROTOCOL=jahannet-v1
GOOGLE_CUSTOMER_SIGN_IN=false
ASSISTANCE_SUBMIT_URL=YOUR_ASSISTANCE_SUBMIT_URL
''',encoding='utf-8')
# Candidate uses the final API address and original Android callback. It is deliberately unsigned.
(root/'.env').write_text('''API_URL=https://netplus.novatechsoft.com
API_PROTOCOL=jahannet-v1
GOOGLE_CUSTOMER_SIGN_IN=true
''',encoding='utf-8')
p=root/'app/src/main/res/values/strings.xml';s=p.read_text(encoding='utf-8').replace('<string name="app_name">Net Plus</string>','<string name="app_name">جهان نت</string>');p.write_text(s,encoding='utf-8')
for p in (root/'app/src/main/java/com/example/ui').rglob('*.kt'):
 s=p.read_text(encoding='utf-8');out=s.replace('نت پلاس','جهان نت').replace('نت‌پلاس','جهان نت')
 if out!=s:p.write_text(out,encoding='utf-8')
print('Native release checks updated; permanent signer and real acceptance evidence remain mandatory')
