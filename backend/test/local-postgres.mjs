// Explicit opt-in, disposable local Docker only. Never reads .env or connects to a remote host.
import {spawnSync} from 'node:child_process';
import {randomBytes} from 'node:crypto';
import {mkdtemp,writeFile,readFile,readdir,mkdir,unlink} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import {join,resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
import pg from 'pg';
import assert from 'node:assert/strict';
const root=fileURLToPath(new URL('../../',import.meta.url)),out=join(root,'backend/build/optimization');
const name='jahannet-optimization-lab',label='com.novatech.jahannet.synthetic',port=55492;
const image='postgres:17-alpine@sha256:69bacad2d537e24ac7f3e54cf875c3f0c2e8a985a40db3f63d27ab777748cd67';
function docker(args,input){
 const r=spawnSync('docker',args,{input,encoding:'utf8',maxBuffer:8*1024*1024});
 if(r.status!==0)throw new Error('Docker operation failed: '+args[0]+' '+r.stderr.slice(0,1200));
 return r.stdout.trim();
}
if(process.argv[2]!=='--setup')throw new Error('Use --setup for the isolated synthetic container');
await mkdir(out,{recursive:true});
assert.equal(spawnSync('docker',['inspect',name],{stdio:'ignore'}).status!==0,true,'Lab already exists; inspect it rather than replace it');
const privateDir=await mkdtemp(join(tmpdir(),'jahannet-synthetic-'));
const password=randomBytes(32).toString('hex'),envPath=join(privateDir,'postgres.env'),configPath=join(privateDir,'connection.json');
await writeFile(envPath,'POSTGRES_DB=jahannet\nPOSTGRES_PASSWORD='+password+'\n',{mode:0o600});
const connection={host:'127.0.0.1',port,database:'jahannet',user:'postgres',password,max:2,application_name:'synthetic-only'};
await writeFile(configPath,JSON.stringify(connection),{mode:0o600});
docker(['run','-d','--name',name,'--label',label+'=20261214','--memory=768m','--memory-swap=768m','--cpus=1.5','--pids-limit=128',
 '--security-opt=no-new-privileges:true','--publish','127.0.0.1:'+port+':5432','--env-file',envPath,
 '--log-driver=local','--log-opt=max-size=5m',image,'-c','shared_buffers=64MB','-c','max_connections=24','-c','work_mem=4MB',
 '-c','log_min_duration_statement=100','-c','track_io_timing=on']);
await unlink(envPath);
for(let n=0;n<60;n++){
 if(spawnSync('docker',['exec',name,'pg_isready','-U','postgres','-d','jahannet'],{stdio:'ignore'}).status===0)break;
 await new Promise(r=>setTimeout(r,1000));
}
const pool=new pg.Pool(connection);
try{
 assert.equal((await pool.query('select current_database() n')).rows[0].n,'jahannet');
 const bootstrap=`
 CREATE ROLE anon NOLOGIN; CREATE ROLE authenticated NOLOGIN; CREATE ROLE service_role NOLOGIN BYPASSRLS;
 CREATE ROLE jahannet_owner NOLOGIN NOINHERIT; CREATE ROLE jahannet_api NOLOGIN NOINHERIT;
 GRANT jahannet_owner,jahannet_api TO postgres;
 GRANT authenticated TO jahannet_owner WITH ADMIN OPTION;
 ALTER DATABASE jahannet OWNER TO jahannet_owner;
 CREATE SCHEMA extensions AUTHORIZATION jahannet_owner; CREATE EXTENSION pgcrypto WITH SCHEMA extensions;
 GRANT USAGE ON SCHEMA extensions TO jahannet_owner,authenticated,jahannet_api;
 SET ROLE jahannet_owner; SET search_path=public,extensions;
 CREATE SCHEMA auth; CREATE SCHEMA storage;
 CREATE FUNCTION auth.role() RETURNS text LANGUAGE sql STABLE AS $$ SELECT current_user::text $$;
 CREATE FUNCTION auth.jwt() RETURNS jsonb LANGUAGE sql STABLE AS $$ SELECT coalesce(nullif(current_setting('request.jwt.claims',true),''),'{}')::jsonb $$;
 CREATE FUNCTION auth.uid() RETURNS uuid LANGUAGE sql STABLE AS $$ SELECT (auth.jwt()->>'sub')::uuid $$;
 CREATE FUNCTION auth.email() RETURNS text LANGUAGE sql STABLE AS $$ SELECT auth.jwt()->>'email' $$;
 CREATE TABLE auth.users(id uuid PRIMARY KEY,instance_id uuid,aud text,role text,email text,phone text UNIQUE,
 encrypted_password text,banned_until timestamptz,phone_confirmed_at timestamptz,email_confirmed_at timestamptz,
 raw_user_meta_data jsonb DEFAULT '{}',raw_app_meta_data jsonb DEFAULT '{}',created_at timestamptz DEFAULT now(),updated_at timestamptz DEFAULT now());
 CREATE TABLE auth.identities(id uuid PRIMARY KEY DEFAULT gen_random_uuid(),user_id uuid REFERENCES auth.users(id) ON DELETE CASCADE,
 provider text NOT NULL,provider_id text,identity_data jsonb,created_at timestamptz DEFAULT now(),updated_at timestamptz DEFAULT now());
 CREATE TABLE auth.mfa_factors(id uuid PRIMARY KEY DEFAULT gen_random_uuid(),user_id uuid REFERENCES auth.users(id) ON DELETE CASCADE,
 factor_type text,status text,friendly_name text,secret text,created_at timestamptz DEFAULT now(),updated_at timestamptz DEFAULT now());
 CREATE TABLE auth.sessions(id uuid PRIMARY KEY,user_id uuid REFERENCES auth.users(id) ON DELETE CASCADE,created_at timestamptz NOT NULL DEFAULT now(),
 updated_at timestamptz,aal text,factor_id uuid REFERENCES auth.mfa_factors(id),not_after timestamptz);
 CREATE TABLE storage.objects(id uuid PRIMARY KEY DEFAULT gen_random_uuid(),bucket_id text NOT NULL,name text NOT NULL,
 owner uuid,metadata jsonb,created_at timestamptz DEFAULT now(),UNIQUE(bucket_id,name));
 CREATE TABLE storage.buckets(id text PRIMARY KEY,name text NOT NULL,public boolean,file_size_limit bigint,allowed_mime_types text[]);
 CREATE FUNCTION storage.foldername(name text) RETURNS text[] LANGUAGE sql IMMUTABLE AS $$ SELECT string_to_array(name,'/') $$;
 CREATE FUNCTION storage.filename(name text) RETURNS text LANGUAGE sql IMMUTABLE AS $$ SELECT (string_to_array(name,'/'))[array_length(string_to_array(name,'/'),1)] $$;
 CREATE FUNCTION storage.extension(name text) RETURNS text LANGUAGE sql IMMUTABLE AS $$ SELECT reverse(split_part(reverse(name),'.',1)) $$;
 ALTER TABLE storage.objects ENABLE ROW LEVEL SECURITY;
 ALTER TABLE storage.buckets ENABLE ROW LEVEL SECURITY;
 ALTER TABLE auth.users ENABLE ROW LEVEL SECURITY; ALTER TABLE auth.identities ENABLE ROW LEVEL SECURITY;
 ALTER TABLE auth.sessions ENABLE ROW LEVEL SECURITY; ALTER TABLE auth.mfa_factors ENABLE ROW LEVEL SECURITY;
 CREATE PUBLICATION supabase_realtime;
 GRANT USAGE ON SCHEMA public,auth,storage TO anon,authenticated,service_role,jahannet_api;
 GRANT SELECT,INSERT,UPDATE,DELETE ON storage.objects TO authenticated;
 ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT,INSERT,UPDATE,DELETE ON TABLES TO authenticated;
 `;
 // A single client preserves SET ROLE across all migration statements.
 const q=await pool.connect();
 try{
 await q.query(bootstrap);
 for(const file of (await readdir(join(root,'supabase/migrations'))).filter(x=>/^\d+_.*\.sql$/.test(x)).sort()){
  await q.query(await readFile(join(root,'supabase/migrations',file),'utf8'));
 }
 const sqlFiles=['native.sql','order-execution.sql','treasury.sql','guest-catalog.sql','registration.sql','manager-passkeys.sql','api-grants.sql',
 '20261213-hawala.sql','20261213-registration-photos.sql','20261214-wallet-retry.sql','completed-order-contract.sql'];
 await q.query("SET jahannet.hawala_migration='reviewed'; SET jahannet.financial_migration='reviewed'");
 for(const file of sqlFiles)await q.query(await readFile(join(root,'backend/sql',file),'utf8'));
 await q.query("CREATE TABLE jahannet_native.synthetic_lab_marker(id text PRIMARY KEY); INSERT INTO jahannet_native.synthetic_lab_marker VALUES('local-docker-only-20261214'); RESET ROLE");
 }finally{q.release();}
 await writeFile(join(out,'config-path.txt'),configPath);
 await writeFile(join(out,'setup.json'),JSON.stringify({container:name,image,port,cpus:1.5,memoryMiB:768,synthetic:true,productionTouched:false,postgres:(await pool.query('select version() v')).rows[0].v},null,2));
 console.log('Local synthetic schema ready; credentials kept outside source. No production connection.');
}finally{await pool.end();}
