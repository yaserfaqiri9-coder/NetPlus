import {configuredPush,startDelivery} from './push.mjs';
import { serve } from '@hono/node-server';
import { database } from './db.mjs';
import { createApp } from './app.mjs';

const db=database(process.env.DATABASE_URL);
await db.initialize();
let push=null;
if (process.env.WRITE_AUTHORITY==='jahannet') {
  try { push=configuredPush(process.env); }
  catch { console.error('push_configuration_unavailable'); }
}
const stopDelivery=startDelivery(db,push);
const app=createApp(db,{
  push,
  baseUrl:'https://netplus.novatechsoft.com',
  recoveryEnabled:process.env.WRITE_AUTHORITY==='jahannet',
  writeAuthority:process.env.WRITE_AUTHORITY==='jahannet',
  managerPasskeys:process.env.JAHANNET_MANAGER_PASSKEYS==='enabled',
  managerCodes:process.env.JAHANNET_MANAGER_AUTH==='totp-v1',
  managerSecondary:process.env.JAHANNET_MANAGER_AUTH==='dual-static-password-v2',
  // Temporary reviewed enrollment only; existing manager policy remains until real owner acceptance.
  managerSecondaryEnrollment:process.env.JAHANNET_MANAGER_SECONDARY_ENROLLMENT==='enabled',
  androidUpgrade:process.env.JAHANNET_ANDROID_UPGRADE==='37',
  filesRoot:'/var/lib/jahannet/files',
  revision:process.env.JAHANNET_RELEASE_SHA,
});
const server=serve({fetch:app.fetch,hostname:'127.0.0.1',port:Number(process.env.PORT||18185)});
server.maxConnections=64;server.requestTimeout=15000;server.headersTimeout=10000;server.keepAliveTimeout=5000;
let closing=false;
async function stop(){if(closing)return;closing=true;stopDelivery();server.close(async()=>{await db.pool.end();process.exit(0);});setTimeout(()=>process.exit(1),10000).unref();}
process.on('SIGTERM',stop);process.on('SIGINT',stop);
