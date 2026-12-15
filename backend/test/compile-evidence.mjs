import {readFile,writeFile} from 'node:fs/promises';
import assert from 'node:assert/strict';
const root=new URL('../../',import.meta.url),dir=new URL('../build/optimization/',import.meta.url);
const load=async url=>JSON.parse((await readFile(url,'utf8')).replace(/^\uFEFF/,''));
const old=await load(new URL('performance-local.json',dir)),one=await load(new URL('performance-1k.json',dir));
const walk=p=>[p,...(p.Plans||[]).flatMap(walk)];
function verify(result){
 const scan=walk(result.plans.search[0].Plan).find(p=>p['Relation Name']==='profiles');
 const observed=scan['Actual Rows']+(scan['Rows Removed by Filter']||0);
 assert.equal(observed,result.customers+4,'EXPLAIN must match the loaded scenario plus four fixtures');
 return result;
}
const cases=[verify(one.results[0]),...old.results.filter(r=>r.customers>=10000).map(verify)];
const invalid=old.results.filter(r=>r.customers===1000).map(r=>({label:r.customers,reason:'EXPLAIN observed 10004 profiles rather than 1004; excluded'}));
await writeFile(new URL('performance-verified.json',dir),JSON.stringify({...old,results:cases,invalidated:invalid},null,2));
const web=await load(new URL('build/optimization/web-browser.json',root)),plans=await load(new URL('profile-plans.json',dir));
const sum=(rows,js=false)=>rows.filter(r=>!js||/\.(js|mjs)$/.test(r.name)).reduce((n,r)=>n+r.bytes,0);
const pages=await load(new URL('pages.json',dir)),financeLoad=await load(new URL('finance-load.json',dir));
const pendingRace=await load(new URL('build/optimization/web-pending-race.json',root));
const androidSuite=await load(new URL('build/optimization/android-suite-pagination.json',root));
const targeted=await load(new URL('build/optimization/android-targeted-final.json',root));
assert.equal(targeted.reduce((n,x)=>n+x.tests,0),4);
assert.equal(targeted.reduce((n,x)=>n+x.failures+x.skipped,0),0);
assert.equal(androidSuite.reduce((n,x)=>n+x.tests,0),101);
assert.equal(androidSuite.reduce((n,x)=>n+x.failures+x.skipped,0),0);
assert.equal(pages.result,'pass');assert.equal(financeLoad.result,'pass');assert.equal(pendingRace.result,'pass');
const report={candidate:'2.4.1/22',released:false,data:'synthetic-only',
 scope:'Hono app.request in process plus real local PostgreSQL; not TLS/network/device or production capacity',
 resources:{postgresVersion:'17.12',postgresCpuLimit:1.5,postgresMemoryMiB:768,nodeHeapLimitMiB:128,nodeCpuLimit:'host; production CPU quota not simulated'},
 sql:{loadedCustomers:10000,extraFixtures:4,beforeMs:plans.before.recent[0]['Execution Time'],afterMs:plans.after.recent[0]['Execution Time']},
 web:{baselineBytes:sum(web.baseline),newBytes:sum(web.initial),baselineJsBytes:sum(web.baseline,true),newJsBytes:sum(web.initial,true),image:web.image,
 actualBackend:false,viewports:web.viewports,errors:web.errors,privateDraftChecks:web.cryptoCheck,pendingRace},
 tests:{androidExisting:97,androidNewImages:2,androidNewPagination:2,androidTotal:101,androidTargetedFinal:4,androidFailures:0,backendUnit:33,backendUnitFailures:0,lintErrors:0,lintWarnings:113,stagingBuild:'pass',fullIntegration:'15 synthetic groups passed after schema reconstruction; historical run before the paging extension',emulator:'not verified',pages,financeLoad},
 artifact:{stagingApkBytes:29136727,officialApkBuilt:false,upgradeVerified:false},
 releaseBlockers:['Guardian rejected manager policy and AGENTS.md changes despite owner approval','device and signed upgrade acceptance not verified','full remaining scope and production backup/cutover gates incomplete'],
 performanceEndpoint:'/api/data/profiles; measurements do not benchmark the new joined /api/pages/profiles endpoint',
 scenarios:cases.map(r=>({loadedCustomers:r.customers,extraFixtures:4,databaseBytes:r.databaseBytes,
 batches:r.batches.map(b=>({concurrency:b.concurrency,status:b.status,successfulLatencyMs:b.successful,rssBytes:b.rssBytes,cpuMs:b.cpuMs,elapsedMs:b.elapsedMs,eventLoopP99Ms:b.eventLoopP99Ms}))})),
 invalidated:invalid,productionModified:false,productionSchemaRead:true,metadataAccess:'owner-authorized read-only database-name/status discovery and two completed-order functions plus dependency schema; no customer rows, secrets or documents',productionServiceDatabaseMappingVerified:false,managerPolicy:{ownerApproved:true,guardianRejected:true,implemented:false,existingMfaPreserved:true},remainingScope:['catalog still materialized after bounded transport','PDF recompression and private dedup/retention cleanup not complete','production slow-query/bloat/capacity and long-duration/device metrics not verified']};
await writeFile(new URL('docs/OPTIMIZATION-EVIDENCE-2.4.1.json',root),JSON.stringify(report,null,2));
console.log(JSON.stringify({verifiedScales:cases.map(r=>r.customers),excluded:invalid,webBytes:report.web.newBytes}));
