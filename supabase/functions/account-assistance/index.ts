// Supabase Edge (POST only). No body, token, password or upstream error logging.
// Unauthenticated submit requires a deployment-owned ingress HMAC over source, timestamp and raw body.
// An IP header such as X-Forwarded-For alone is never authority.
const env = (k: string) => Deno.env.get(k) ?? "";
const encoder = new TextEncoder();
const hex = (bytes: Uint8Array) => Array.from(bytes, b => b.toString(16).padStart(2,"0")).join("");
const digest = async (s: string) => hex(new Uint8Array(await crypto.subtle.digest("SHA-256",encoder.encode(s))));
const randomCode = () => hex(crypto.getRandomValues(new Uint8Array(32)));
const base = env("SUPABASE_URL");
const service = env("SUPABASE_SERVICE_ROLE_KEY");
const anon = env("SUPABASE_ANON_KEY");
const ingressKeyHex = env("ASSISTANCE_INGRESS_HMAC_KEY");
const recoveryEnabled = () => env("ASSISTANCE_RECOVERY_VERIFIED")==="true";
const managerPilotEnabled = () => env("ASSISTANCE_MANAGER_INVITATION_ENABLED")==="true";
const pepper = env("ASSISTANCE_RATE_LIMIT_SECRET");

function result(status: number, body: Record<string,unknown>) {
  return Response.json(body,{status,headers:{"Cache-Control":"no-store","X-Content-Type-Options":"nosniff"}});
}
async function request(path: string, method: string, data?: unknown, auth?: string) {
  const response = await fetch(base+path,{method,redirect:"error",signal:AbortSignal.timeout(8000),
    headers:{apikey:auth ? anon : service,Authorization:auth ?? "Bearer "+service,"Content-Type":"application/json"},
    body:data === undefined ? undefined : JSON.stringify(data)});
  if (!response.ok) throw new Error("upstream");
  return response.status === 204 ? null : await response.json();
}
const rpc = (name: string,b: unknown) => request("/rest/v1/rpc/"+name,"POST",b);
async function boundedJson(req: Request) {
  if (!req.headers.get("content-type")?.toLowerCase().startsWith("application/json") || !req.body) throw new Error("body");
  const reader = req.body.getReader();
  const parts: Uint8Array[] = [];
  let count=0;
  try {
    for (;;) {
      const {value,done}=await reader.read();
      if (done) break;
      count+=value.length;
      if (count>4096) { await reader.cancel(); throw new Error("body limit"); }
      parts.push(value);
    }
  } finally { reader.releaseLock(); }
  const all=new Uint8Array(count);
  let i=0;
  for(const p of parts){all.set(p,i);i+=p.length;}
  const json=JSON.parse(new TextDecoder("utf-8",{fatal:true}).decode(all));
  if (!json || typeof json!=="object" || Array.isArray(json)) throw new Error("body");
  return {body:json as Record<string, unknown>, raw:all};
}
const bytes = (value:string) => Uint8Array.from(value.match(/../g) ?? [], byte => parseInt(byte,16));
async function verifiedIngress(req:Request, raw:Uint8Array) {
  const source=req.headers.get("x-ariana-ingress-source") ?? "";
  const time=req.headers.get("x-ariana-ingress-time") ?? "";
  const signature=req.headers.get("x-ariana-ingress-signature") ?? "";
  if(!/^[a-f0-9]{64}$/.test(ingressKeyHex) || !/^[a-f0-9]{64}$/.test(pepper) ||
     !/^[a-f0-9:.]{2,45}$/.test(source) || !/^\d{10}$/.test(time) ||
     !/^[a-f0-9]{64}$/.test(signature) || Math.abs(Date.now()-1000*Number(time))>30000) return null;
  const rawDigest=hex(new Uint8Array(await crypto.subtle.digest("SHA-256",raw)));
  const key=await crypto.subtle.importKey("raw",bytes(ingressKeyHex),{name:"HMAC",hash:"SHA-256"},false,["verify"]);
  const ok=await crypto.subtle.verify("HMAC",key,bytes(signature),encoder.encode("arianagame-submit-v1\n"+time+"\n"+source+"\n"+rawDigest));
  return ok ? source : null;
}
const uuid = (v: unknown): v is string => typeof v==="string" && /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.test(v);
const afghan = (v: unknown): v is string => typeof v==="string" && /^\+937[0-9]{8}$/.test(v);

Deno.serve(async req => {
  if (req.method!=="POST") return result(405,{ok:false});
  if (!base || !service || !anon) return result(503,{ok:false});
  try {
    const {body,raw}=await boundedJson(req);
    if (body.action==="submit") {
      const ip=await verifiedIngress(req,raw);
      if (!ip) return result(503,{ok:false});
      if (!afghan(body.phone) || typeof body.name!=="string" || body.name.length>100 ||
          !["AFN","USD","TOMAN"].includes(String(body.currency)) ||
          !["account_provisioning","password_recovery"].includes(String(body.kind))) return result(400,{ok:false});
      if (body.kind==="password_recovery" && !recoveryEnabled()) return result(503,{ok:false});
      await rpc("submit_account_assistance_request",{p_phone_e164:body.phone,p_full_name:body.name,
        p_requested_currency:body.currency,p_request_type:body.kind,p_source_digest:await digest(pepper+"\0"+ip)});
      return result(202,{ok:true});
    }
    if (body.action==="review" || body.action==="list" || body.action==="invite_verified" || body.action==="initiate_verified_recovery") {
      const auth=req.headers.get("authorization");
      if (!auth?.startsWith("Bearer ")) return result(403,{ok:false});
      const user=await request("/auth/v1/user","GET",undefined,auth);
      // Trust claims only after the hosted Auth server accepted this bearer token.
      const tokenBody=auth.slice(7).split(".")[1];
      const claims=JSON.parse(atob(tokenBody.replaceAll("-","+").replaceAll("_","/")));
      const methods=Array.isArray(claims.amr) ? new Set(claims.amr.map((v:unknown)=>
        typeof v==="object" && v!==null && "method" in v ? v.method : null)) : new Set();
      if (!uuid(user?.id) || claims.sub!==user.id || claims.aal!=="aal2" || !uuid(claims.session_id) ||
          !methods.has("password") || !methods.has("totp") || methods.has("oauth"))
        return result(403,{ok:false});
      if ((await rpc("assistance_operator_session_valid",{p_actor:user.id,p_session:claims.session_id}))!==true)
        return result(403,{ok:false});
      if (body.action==="list") {
        const available=managerPilotEnabled() && (await rpc("assistance_manager_pilot_ready",{}).catch(()=>false))===true;
        return result(200,{ok:true,recoveryEnabled:recoveryEnabled(),managerInvitationEnabled:available,
          managerRecoveryEnabled:available && recoveryEnabled(),requests:await rpc("list_pending_assistance",{p_actor:user.id})});
      }
      if (body.action==="invite_verified" || body.action==="initiate_verified_recovery") {
        const recovery=body.action==="initiate_verified_recovery";
        if (!managerPilotEnabled() || (recovery && !recoveryEnabled())) return result(503,{ok:false});
        if (body.identityVerified!==true || !afghan(body.phone) ||
            (!recovery && (typeof body.name!=="string" || body.name.trim().length<2 || body.name.trim().length>100 ||
             !["AFN","USD","TOMAN"].includes(String(body.currency)))) ||
            (recovery && (body.name!==undefined || body.currency!==undefined))) return result(400,{ok:false});
        const code=randomCode();
        const id=await rpc("issue_verified_account_invitation",{p_actor:user.id,p_session:claims.session_id,
          p_phone_e164:body.phone,p_full_name:typeof body.name==="string" ? body.name.trim() : null,
          p_currency:recovery ? null : body.currency,p_token_digest:await digest(code),
          p_request_type:recovery ? "password_recovery" : "account_provisioning",p_allow_recovery:recovery && recoveryEnabled()});
        if (!uuid(id)) return result(503,{ok:false});
        return result(200,{ok:true,code,expiresInSeconds:900});
      }
      if (!uuid(body.id) || typeof body.approve!=="boolean" ||
          (body.approve && body.identityVerified!==true)) return result(403,{ok:false});
      const code=body.approve ? randomCode() : null;
      await rpc("admin_review_assistance_request",{p_request_id:body.id,p_actor:user.id,
        p_approve:body.approve,p_token_digest:code ? await digest(code) : null,
        p_allow_recovery:recoveryEnabled()});
      return result(200,code ? {ok:true,code,expiresInSeconds:900} : {ok:true});
    }
    if (body.action==="redeem") {
      const {code,password}=body;
      if(typeof code!=="string" || !/^[a-f0-9]{64}$/.test(code) ||
         typeof password!=="string" || Array.from(password).length<6 || encoder.encode(password).length>72)
         return result(400,{ok:false});
      const permit=randomCode();
      const allowRecovery=recoveryEnabled();
      const rows=await rpc("consume_account_assistance_token",{p_digest:await digest(code),
        p_provisioning_digest:await digest(permit),p_allow_recovery:allowRecovery});
      const row=Array.isArray(rows) && rows.length===1 ? rows[0] : null;
      if(!row || !uuid(row.id) || !afghan(row.phone_e164)) return result(400,{ok:false});
      if(row.request_type==="account_provisioning"){
        await request("/auth/v1/admin/users","POST",{phone:row.phone_e164,password,phone_confirm:true,
          user_metadata:{arianagame_server_proof:permit}});
      } else if(row.request_type==="password_recovery" && uuid(row.target_user_id) &&
          allowRecovery) {
        const fence={p_request:row.id,p_target:row.target_user_id};
        await rpc("begin_assisted_recovery",fence);
        // Never reopen access if Auth fails or its write outcome is unknown.
        await request("/auth/v1/admin/users/"+row.target_user_id,"PUT",{password});
        // Completion is idempotent and can safely retry once after uncertain delivery.
        await rpc("finish_assisted_recovery",fence).catch(()=>rpc("finish_assisted_recovery",fence));
      } else return result(503,{ok:false});
      return result(200,{ok:true});
    }
    return result(400,{ok:false});
  } catch {
    return result(400,{ok:false});
  }
});
