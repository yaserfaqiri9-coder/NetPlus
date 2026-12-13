import { randomUUID } from 'node:crypto';
import { mkdir, open, readFile, unlink } from 'node:fs/promises';
import { join } from 'node:path';
import { assert, uuidPattern, boundedInteger } from './security.mjs';
import { json } from './json.mjs';

export const hawalaStatuses = ['pending','approved','processing','completed','rejected'];
export const hawalaCurrencies = ['AFN','USD','TOMAN','EUR','PKR','AED','TRY','IRR'];
const mimeExtensions = {'image/jpeg':'jpg','image/png':'png','image/webp':'webp','application/pdf':'pdf'};
const phone = value => typeof value === 'string' && /^\+[1-9][0-9]{6,14}$/.test(value);
export function hawalaPayload(value) {
  assert(value && typeof value === 'object' && !Array.isArray(value));
  const lengths = {sender_name:[2,100],sender_phone:[7,16],recipient_name:[2,100],recipient_phone:[7,16],
    destination_country:[2,80],destination_city:[2,80],amount:[1,15],currency:[3,5],description:[0,2000],receipt_id:[36,36]};
  assert(Object.keys(value).length === Object.keys(lengths).length && Object.keys(value).every(k => Object.hasOwn(lengths,k)));
  for (const [k,[min,max]] of Object.entries(lengths)) {
    assert(typeof value[k]==='string' && value[k].length>=min && value[k].length<=max && !/[\u0000-\u0008\u000b\u000c\u000e-\u001f]/.test(value[k]));
  }
  assert(phone(value.sender_phone) && phone(value.recipient_phone) && uuidPattern.test(value.receipt_id));
  assert(hawalaCurrencies.includes(value.currency));
  assert(/^(0|[1-9][0-9]{0,11})(\.[0-9]{1,2})?$/.test(value.amount) && BigInt(value.amount.replace('.',''))>0n,400,'invalid_amount');
  for(const key of ['sender_name','recipient_name','destination_country','destination_city']) assert(value[key].trim().length>=2);
  return value;
}
export function validateHawalaFile(bytes, mime) {
  assert(bytes.length>0 && bytes.length<=2097152,413,'invalid_file_size');
  const jpg=mime==='image/jpeg' && bytes[0]===255 && bytes[1]===216 && bytes[2]===255 && bytes.subarray(-2).equals(Buffer.from([255,217]));
  const png=mime==='image/png' && bytes.length>=24 && bytes.subarray(0,8).equals(Buffer.from([137,80,78,71,13,10,26,10]));
  const webp=mime==='image/webp' && bytes.length>=16 && bytes.subarray(0,4).toString()==='RIFF' && bytes.subarray(8,12).toString()==='WEBP' && bytes.readUInt32LE(4)+8===bytes.length;
  const pdf=mime==='application/pdf' && bytes.subarray(0,5).toString()==='%PDF-' && /%%EOF\s*$/.test(bytes.subarray(-1024).toString('latin1')) &&
    !/\/(?:JavaScript|JS|Launch|EmbeddedFile|RichMedia|OpenAction|AA)\b/i.test(bytes.toString('latin1'));
  assert(jpg||png||webp||pdf,400,'file_type_rejected');
  // Image dimensions are bounded before preview/decoding on a client.
  if(png) assert(bytes.readUInt32BE(16)>0 && bytes.readUInt32BE(20)>0 &&
    bytes.readUInt32BE(16)*bytes.readUInt32BE(20)<=25_000_000,400,'image_too_large');
  return mimeExtensions[mime];
}

export function hawalaRoutes(app,db,{body,writes,manager,withUser,config}) {
  async function hawalaManager(q) { assert((await q.query('SELECT public.jahan_hawala_is_manager() ok')).rows[0].ok===true,403,'manager_mfa_required'); }
  const receiptPath = row => {
    assert(uuidPattern.test(row.id) && uuidPattern.test(row.user_id) && Object.hasOwn(mimeExtensions,row.mime));
    return join(config.filesRoot,'hawala',row.user_id,row.id+'.'+mimeExtensions[row.mime]);
  };
  app.get('/api/hawala/settings',async c => json(c,await withUser(c,async q =>
    (await q.query('SELECT enabled,whatsapp,imo,revision FROM public.hawala_settings WHERE id')).rows[0])));
  app.post('/api/manager/hawala/settings',async c => {
    writes(); const b=await body(c);
    assert(typeof b.enabled==='boolean' && Number.isSafeInteger(b.revision) && b.revision>=0 &&
      (b.whatsapp==='' || phone(b.whatsapp)) && (b.imo==='' || phone(b.imo)));
    return json(c,await withUser(c,async q => {
      await hawalaManager(q);
      return (await q.query('SELECT public.jahan_hawala_save_settings($1,$2,$3,$4) value',[b.revision,b.enabled,b.whatsapp,b.imo])).rows[0].value;
    }));
  });
  app.post('/api/hawala/receipts',async c => {
    writes();
    const mime=c.req.header('content-type')?.split(';')[0];
    const bytes=Buffer.from(await c.req.arrayBuffer());
    const extension=validateHawalaFile(bytes,mime);
    const id=randomUUID(),user=c.get('claims').sub;
    const directory=join(config.filesRoot,'hawala',user),file=join(directory,id+'.'+extension);
    let created=false;
    try {
      await withUser(c,async q => {
        await q.query('SELECT public.jahan_hawala_register_receipt($1,$2,$3)',[id,mime,bytes.length]);
        await mkdir(directory,{recursive:true,mode:0o700});
        const fd=await open(file,'wx',0o600); created=true;
        try { await fd.writeFile(bytes); await fd.sync(); } finally { await fd.close(); }
      });
    } catch(e) { if(created) await unlink(file).catch(()=>{}); throw e; }
    return json(c,{id,mime,size:bytes.length},201);
  });
  app.get('/api/hawala/receipts/:id',async c => {
    const id=c.req.param('id'); assert(uuidPattern.test(id));
    // Access checks and the audit record commit before any private bytes leave the service.
    const row=await withUser(c,async q =>
      (await q.query('SELECT public.jahan_hawala_access_receipt($1) value',[id])).rows[0].value);
    const bytes=await readFile(receiptPath(row));
    c.header('Content-Type',row.mime); c.header('X-Content-Type-Options','nosniff');
    c.header('Content-Disposition','attachment; filename="receipt-'+row.id+'.'+mimeExtensions[row.mime]+'"');
    c.header('Content-Length',String(bytes.length));
    return c.body(bytes);
  });
  app.delete('/api/hawala/receipts/:id',async c => {
    writes(); const id=c.req.param('id'); assert(uuidPattern.test(id));
    const row=await withUser(c,async q => {
      const row=(await q.query('SELECT id,user_id,mime FROM public.hawala_receipts WHERE id=$1',[id])).rows[0];
      assert(row && row.user_id===c.get('claims').sub,404,'receipt_not_found');
      await q.query('SELECT public.jahan_hawala_remove_receipt($1)',[id]);
      return row;
    });
    // Retaining a file on a filesystem error is safer than deleting before transaction commit.
    await unlink(receiptPath(row)).catch(e => { if(e.code!=='ENOENT') console.error('hawala_receipt_cleanup_required'); });
    return json(c,{ok:true});
  });
  app.post('/api/hawala',async c => {
    writes(); const b=await body(c); assert(typeof b.key==='string' && uuidPattern.test(b.key));
    hawalaPayload(b.payload);
    return json(c,await withUser(c,async q =>
      (await q.query('SELECT public.jahan_hawala_submit($1,$2::jsonb) value',[b.key,JSON.stringify(b.payload)])).rows[0].value),201);
  });
  function filters(c,search=true) {
    const status=c.req.query('status')||'',currency=c.req.query('currency')||'',term=c.req.query('q')||'';
    assert((!status||hawalaStatuses.includes(status)) && (!currency||hawalaCurrencies.includes(currency)) && term.length<=100);
    return {status,currency,term:search?'%'+term.replace(/[\\%_]/g,x=>'\\'+x)+'%':'%'};
  }
  app.get('/api/hawala',async c => {
    const {status,currency,term}=filters(c),offset=boundedInteger(c.req.query('offset'),100000,0);
    const rows=await withUser(c,async q => (await q.query(
      "SELECT id,user_id,request_key,sender_name,sender_phone,recipient_name,recipient_phone,destination_country,destination_city,amount::text,currency,description,receipt_id,status,admin_note,rejection_reason,revision,created_at,updated_at FROM public.hawala_requests WHERE ($1='' OR status=$1) AND ($2='' OR currency=$2) AND (sender_name ILIKE $3 OR recipient_name ILIKE $3 OR sender_phone ILIKE $3 OR recipient_phone ILIKE $3) ORDER BY created_at DESC,id DESC LIMIT 50 OFFSET $4",
      [status,currency,term,offset])).rows);
    return json(c,rows);
  });
  app.get('/api/manager/hawala/report',async c => {
    const {status,currency}=filters(c,false);
    return json(c,await withUser(c,async q => {
      await hawalaManager(q);
      return (await q.query("SELECT status,currency,count(*)::text count,sum(amount)::text amount FROM public.hawala_requests WHERE ($1='' OR status=$1) AND ($2='' OR currency=$2) GROUP BY status,currency ORDER BY currency,status",[status,currency])).rows;
    }));
  });
  app.get('/api/hawala/:id',async c => {
    const id=c.req.param('id'); assert(uuidPattern.test(id));
    return json(c,await withUser(c,async q => {
      const row=(await q.query("SELECT (to_jsonb(r)-'payload') || jsonb_build_object('amount',r.amount::text) value FROM public.hawala_requests r WHERE id=$1",[id])).rows[0]?.value;
      assert(row,404,'request_not_found');
      const history=(await q.query('SELECT revision,status,note,reason,created_at FROM public.hawala_history WHERE request_id=$1 ORDER BY revision',[id])).rows;
      return {request:row,history};
    }));
  });
  app.post('/api/manager/hawala/:id',async c => {
    writes(); const id=c.req.param('id'),b=await body(c); assert(uuidPattern.test(id));
    assert(hawalaStatuses.includes(b.status) && Number.isSafeInteger(b.revision) && b.revision>=0 &&
      typeof b.note==='string' && b.note.length<=2000 && typeof b.reason==='string' && b.reason.length<=500);
    return json(c,await withUser(c,async q => {
      await hawalaManager(q);
      return (await q.query('SELECT public.jahan_hawala_review($1,$2,$3,$4,$5) value',[id,b.revision,b.status,b.note,b.reason])).rows[0].value;
    }));
  });
}
