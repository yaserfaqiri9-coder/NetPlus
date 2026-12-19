import test from 'node:test';
import assert from 'node:assert/strict';
import {configuredPush,payload} from '../src/push.mjs';
import {mkdtempSync,writeFileSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';

test('FCM rejects missing credentials, user accounts, wrong audience and cross-package registration',async()=>{
  assert.equal(configuredPush({}),null);
  const dir=mkdtempSync(join(tmpdir(),'jn-wif-'));
  const config=join(dir,'fixture.json');
  try {
    const email='sender-fixture@jahan-net-865a1.iam.gserviceaccount.com';
    const env={GOOGLE_APPLICATION_CREDENTIALS:config,JAHANNET_FCM_PRINCIPAL:email,
      JAHANNET_FCM_STAGE:'release',JAHANNET_FCM_PACKAGE:'com.aistudio.arianagame.k7m2px'};
    const fixture={type:'external_account',audience:'//iam.googleapis.com/projects/696740191280/locations/global/workloadIdentityPools/test/providers/test',
      token_url:'https://sts.googleapis.com/v1/token',credential_source:{file:join(dir,'absent')},
      subject_token_type:'urn:ietf:params:oauth:token-type:jwt',
      service_account_impersonation_url:'https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/'+email+':generateAccessToken'};
    for(const invalid of [{type:'authorized_user'},{type:'service_account'},{audience:'other'},
      {token_url:'https://invalid.invalid/'},{credential_source:{executable:{}}}]){
      writeFileSync(config,JSON.stringify({...fixture,...invalid}));
      assert.equal(configuredPush(env),null);
    }
    writeFileSync(config,JSON.stringify(fixture));
    const release=configuredPush(env);
    assert.equal(release.options.appId,'1:696740191280:android:a283f483e936ac8ef821f5');
    assert.equal(configuredPush({...env,JAHANNET_FCM_STAGE:'isolated'}),null);
    const stage=configuredPush({...env,JAHANNET_FCM_STAGE:'isolated',JAHANNET_FCM_PACKAGE:env.JAHANNET_FCM_PACKAGE+'.staging'});
    assert.equal(stage.options.appId,'1:696740191280:android:15a40a7dbb9c62e5f821f5');
    assert.equal(await release.send({package_name:stage.options.packageName}),'failed');
    assert.equal(await stage.send({package_name:release.options.packageName}),'failed');
    const message=payload({registration:'synthetic',package_name:stage.options.packageName,event_id:'event',binding:'binding'}).message;
    assert.equal(message.fid,'synthetic');
    assert.equal(message.android.priority,'HIGH');
    assert.equal(message.android.restricted_package_name,stage.options.packageName);
    assert(!('topic' in message || 'token' in message || 'notification' in message));
  } finally {rmSync(config,{force:true});rmSync(dir,{recursive:true,force:true});}
});
