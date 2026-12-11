import json
from pathlib import Path
from execute_approved_B import remote,DIGEST,E
r=json.loads((E/'2026-12-09-cleanup-B-execution.json').read_text(encoding='utf-8'))
d=remote({'phase':'inspect','digest':DIGEST,'domains':[x['domain'] for x in r['preflight']['health']['http']]})
(E/'2026-12-09-cleanup-B-halt-inspection.json').write_text(json.dumps(d,indent=2),encoding='utf-8')
a={x['id']:x for x in d['baseline']['customer_containers']};b={x['id']:x for x in d['current']['customer_containers']}
print(json.dumps({'removed':list(a.keys()-b.keys()),'added':list(b.keys()-a.keys()),'changed':[{'before':a[k],'after':b[k]} for k in a.keys()&b.keys() if a[k]!=b[k]],'order_only':a==b,'names':d['container_names'],'deletion_journal_exists':d['deletion_journal_exists'],'differences':d['differences']},indent=2))