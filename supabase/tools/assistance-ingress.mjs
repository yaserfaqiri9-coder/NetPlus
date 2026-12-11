import {createHash, createHmac} from 'node:crypto';
import {isIP} from 'node:net';

export function createAssistanceIngress({edgeUrl, keyHex, fetcher = fetch}) {
  if (!/^https:\/\/[a-z0-9-]+\.supabase\.co\/functions\/v1\/account-assistance$/.test(edgeUrl)
    || !/^[a-f0-9]{64}$/i.test(keyHex)) throw Error('Invalid ingress configuration');
  return async (request, peer) => {
    const source = String(peer).replace(/^::ffff:(?=\d+\.)/i,'');
    const denied = () => new Response(null,{status:403});
    if (!isIP(source) || request.method !== 'POST' ||
        request.headers.get('content-type')?.split(';')[0] !== 'application/json') return denied();
    const body = await request.text();
    if (Buffer.byteLength(body)>8192) return denied();
    try { if (JSON.parse(body)?.action !== 'submit') return denied(); } catch { return denied(); }
    const time = String(Math.floor(Date.now()/1000));
    const hash = createHash('sha256').update(body).digest('hex');
    const signature = createHmac('sha256',Buffer.from(keyHex,'hex'))
      .update(['arianagame-submit-v1',time,source,hash].join('\n')).digest('hex');
    return fetcher(edgeUrl,{method:'POST',redirect:'error',body,headers:{
      'content-type':'application/json','x-ariana-ingress-source':source,
      'x-ariana-ingress-time':time,'x-ariana-ingress-signature':signature
    }});
  };
}
