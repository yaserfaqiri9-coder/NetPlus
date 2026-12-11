import assert from "node:assert/strict";
import {createHash,createHmac} from "node:crypto";
let handler;
const settings={SUPABASE_URL:"https://fixture.invalid",SUPABASE_SERVICE_ROLE_KEY:"fixture-service",SUPABASE_ANON_KEY:"fixture-public",ASSISTANCE_INGRESS_HMAC_KEY:"ab".repeat(32),ASSISTANCE_RATE_LIMIT_SECRET:"cd".repeat(32)};
globalThis.Deno={env:{get:k=>settings[k]},serve:f=>handler=f};
const id="00000000-0000-1000-8000-000000000001";
let level="aal2", calls=[], approvedType="account_provisioning", activeSession=true, failPassword=false, failCompletionOnce=false, pilotReady=true, methods=["password","totp"];
globalThis.fetch=async (url,opt) => {
 const path=new URL(url).pathname, data=opt.body?JSON.parse(opt.body):null;
 calls.push({path,data,auth:opt.headers.Authorization});
 if(path==="/auth/v1/user") return Response.json({id});
 if(path.endsWith("/assistance_operator_session_valid")) return Response.json(activeSession);
 if(path.endsWith("/assistance_manager_pilot_ready")) return pilotReady ? Response.json(true) : Response.json({}, {status:404});
 if(path.endsWith("/issue_verified_account_invitation")) return Response.json(id);
 if(path==="/auth/v1/admin/users/"+id && failPassword) return Response.json({message:"private fixture error"},{status:500});
 if(path.endsWith("/finish_assisted_recovery") && failCompletionOnce) {
   failCompletionOnce=false;
   return Response.json({message:"ambiguous fixture outcome"},{status:500});
 }
 if(path.endsWith("/list_pending_assistance")) return Response.json([{id}]);
 if(path.endsWith("/consume_account_assistance_token")) return Response.json([{id,phone_e164:"+93700123456",request_type:approvedType,target_user_id:id}]);
 return Response.json({ok:true});
};
await import("../functions/account-assistance/index.ts");
const jwt=()=>[btoa(JSON.stringify({alg:"fixture"})),btoa(JSON.stringify({sub:id,aal:level,session_id:id,amr:methods.map(method=>({method,timestamp:123}))})),"signature"].join(".");
async function send(body, headers={}) {
 return handler(new Request("https://fixture.invalid", {method:"POST",headers:{"Content-Type":"application/json",...headers},body:JSON.stringify(body)}));
}
const submit={action:"submit",name:"Synthetic Customer",phone:"+93700123456",currency:"USD",kind:"account_provisioning"};
assert.equal((await send(submit)).status,503);
assert.equal(calls.length,0);
const timestamp=String(Math.floor(Date.now()/1000));
function signedHeaders(body,time=timestamp) {
 const source="192.0.2.1", raw=createHash("sha256").update(JSON.stringify(body)).digest("hex");
 const sig=createHmac("sha256",Buffer.from(settings.ASSISTANCE_INGRESS_HMAC_KEY,"hex"))
   .update(["arianagame-submit-v1",time,source,raw].join("\n")).digest("hex");
 return {"x-ariana-ingress-source":source,"x-ariana-ingress-time":time,"x-ariana-ingress-signature":sig};
}
assert.equal((await send(submit,signedHeaders(submit,String(+timestamp-120)))).status,503);
assert.equal((await send(submit,{"x-ariana-ingress-source":"192.0.2.1"})).status,503);
assert.equal(calls.length,0);
assert.equal((await send(submit,signedHeaders(submit))).status,202);
assert.equal(calls.at(-1).data.p_source_digest.length,64);
assert.notEqual(calls.at(-1).data.p_source_digest,"192.0.2.1");
assert.equal((await send({action:"list"})).status,403);
level="aal1";
assert.equal((await send({action:"list"},{Authorization:"Bearer "+jwt()})).status,403);
level="aal2";
activeSession=false;
assert.equal((await send({action:"list"},{Authorization:"Bearer "+jwt()})).status,403);
activeSession=true;
const list=await send({action:"list"},{Authorization:"Bearer "+jwt()});
assert.equal(list.status,200);
assert.equal((await list.json()).recoveryEnabled,false);
assert.equal((await send({action:"review",id,approve:true},{Authorization:"Bearer "+jwt()})).status,403);
const issue=await send({action:"review",id,approve:true,identityVerified:true},{Authorization:"Bearer "+jwt()});
assert.equal(issue.status,200);
const {code}=await issue.json();
assert.equal(code.length,64);
assert.notEqual(calls.at(-1).data.p_token_digest,code);
const activation={action:"redeem",code,password:"synthetic-password-2026"};
assert.equal((await send(activation)).status,200);
assert.equal(calls.at(-1).path,"/auth/v1/admin/users");
assert.equal(calls.at(-1).data.phone_confirm,true);
assert.equal(calls.at(-2).data.p_digest.length,64);
assert.notEqual(calls.at(-2).data.p_digest,code);
assert.ok(!JSON.stringify(calls.at(-2).data).includes(activation.password));
approvedType="password_recovery";
assert.equal((await send(activation)).status,503);
assert.equal(calls.at(-1).data.p_allow_recovery,false);
settings.ASSISTANCE_RECOVERY_VERIFIED="true";
const ready=await send({action:"list"},{Authorization:"Bearer "+jwt()});
assert.equal((await ready.json()).recoveryEnabled,true);
failPassword=true;
let tail=calls.length;
const failed=await send(activation);
assert.equal(failed.status,400);
assert.deepEqual(await failed.json(),{ok:false});
assert.deepEqual(calls.slice(tail).map(x=>x.path.split("/").at(-1)),["consume_account_assistance_token","begin_assisted_recovery",id]);
failPassword=false;
failCompletionOnce=true;
tail=calls.length;
assert.equal((await send(activation)).status,200);
assert.deepEqual(calls.slice(tail).map(x=>x.path.split("/").at(-1)),["consume_account_assistance_token","begin_assisted_recovery",id,"finish_assisted_recovery","finish_assisted_recovery"]);
assert.ok(calls.slice(tail).filter(x=>x.path!=="/auth/v1/admin/users/"+id).every(x=>!JSON.stringify(x.data).includes(activation.password)));
console.log("PASS Edge: signed ingress, active AAL2 session, digest-only enrollment, recovery fencing and fail-closed retry. HTTP upstream mocked.");

const {createAssistanceIngress}=await import("../tools/assistance-ingress.mjs");
let lastEdge;
const incoming=new Request("https://ingress.example.invalid/submit",{method:"POST",headers:{
  "Content-Type":"application/json","X-Forwarded-For":"203.0.113.77","x-ariana-ingress-source":"203.0.113.88",
  "x-ariana-ingress-signature":"f".repeat(64),"Authorization":"Bearer client-value"
},body:JSON.stringify(submit)});
const ingress=createAssistanceIngress({edgeUrl:"https://stagefixture.supabase.co/functions/v1/account-assistance",
 keyHex:settings.ASSISTANCE_INGRESS_HMAC_KEY,fetcher:async (url,opt)=>{
  lastEdge=new Request(url,opt);
  return handler(lastEdge);
 }});
assert.equal((await ingress(incoming,"::ffff:192.0.2.1")).status,202);
assert.equal(lastEdge.headers.get("x-ariana-ingress-source"),"192.0.2.1");
assert.equal(lastEdge.headers.has("authorization"),false);
assert.equal(lastEdge.headers.has("x-forwarded-for"),false);
assert.equal((await ingress(new Request("https://ingress.example.invalid/",{method:"POST",headers:{
 "Content-Type":"application/json"
},body:JSON.stringify({action:"list"})}),"192.0.2.1")).status,403);
console.log("PASS server ingress adapter: canonical socket IP, drops incoming headers, only submits, end-to-end to mocked Edge.");

const authorization={"Authorization":"Bearer "+jwt()};
delete settings.ASSISTANCE_RECOVERY_VERIFIED;
const invite={action:"invite_verified",phone:"+93700123457",name:"Synthetic Invite",currency:"USD",identityVerified:true};
const directRecovery={action:"initiate_verified_recovery",phone:"+93700123456",identityVerified:true};
assert.equal((await send(invite,authorization)).status,503);
let caps=await (await send({action:"list"},authorization)).json();
assert.equal(caps.managerInvitationEnabled,false);
assert.equal(caps.managerRecoveryEnabled,false);
settings.ASSISTANCE_MANAGER_INVITATION_ENABLED="true";
pilotReady=false;
caps=await (await send({action:"list"},authorization)).json();
assert.equal(caps.managerInvitationEnabled,false);
pilotReady=true;
caps=await (await send({action:"list"},authorization)).json();
assert.equal(caps.managerInvitationEnabled,true);
assert.equal(caps.managerRecoveryEnabled,false);
level="aal1";
assert.equal((await send(invite,{"Authorization":"Bearer "+jwt()})).status,403);
level="aal2";
assert.equal((await send(invite)).status,403);
assert.equal((await send({...invite,identityVerified:false},authorization)).status,400);
const inviteResponse=await send(invite,authorization);
assert.equal(inviteResponse.status,200);
const inviteData=await inviteResponse.json();
assert.match(inviteData.code,/^[a-f0-9]{64}$/);
assert.equal(inviteData.expiresInSeconds,900);
assert.equal(calls.at(-1).data.p_request_type,"account_provisioning");
assert.equal(calls.at(-1).data.p_allow_recovery,false);
assert.notEqual(calls.at(-1).data.p_token_digest,inviteData.code);
assert.equal((await send(directRecovery,authorization)).status,503);
assert.equal((await send({...submit,kind:"password_recovery"},signedHeaders({...submit,kind:"password_recovery"}))).status,503);
settings.ASSISTANCE_RECOVERY_VERIFIED="true";
caps=await (await send({action:"list"},authorization)).json();
assert.equal(caps.managerRecoveryEnabled,true);
assert.equal((await send({...directRecovery,currency:"AFN"},authorization)).status,400);
assert.equal((await send(directRecovery,authorization)).status,200);
assert.equal(calls.at(-1).data.p_request_type,"password_recovery");
assert.equal(calls.at(-1).data.p_allow_recovery,true);
assert.equal(calls.at(-1).data.p_full_name,null);
assert.equal(calls.at(-1).data.p_currency,null);
console.log("PASS manager pilot: explicit deployment flags, migration readiness, live authenticated AAL2, digest-only invitation without public ingress, separate gated recovery.");

methods=["oauth","totp"];
assert.equal((await send({action:"list"},{Authorization:"Bearer "+jwt()})).status,403);
methods=["password"];
assert.equal((await send({action:"list"},{Authorization:"Bearer "+jwt()})).status,403);
methods=["password","totp"];
assert.equal((await send({action:"list"},{Authorization:"Bearer "+jwt()})).status,200);
console.log("PASS manager AMR: password plus TOTP required, Google OAuth never grants manager access.");
