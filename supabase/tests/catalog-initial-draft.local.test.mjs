import fs from 'node:fs/promises';
import assert from 'node:assert/strict';
import { PGlite } from '@electric-sql/pglite';

const db = new PGlite();
const here = path => new URL(path, import.meta.url);
const preview = await fs.readFile(here('../tools/catalog-initial-draft-preview.sql'), 'utf8');
assert.match(preview, /ROLLBACK;\s*$/);
// Persist only in the isolated test database to analyze the exact planned rows and RLS.
const fixtureApply = preview.replace(/ROLLBACK;\s*$/, 'COMMIT;');
const admin = '00000000-0000-4000-8000-000000000101';
const customer = '00000000-0000-4000-8000-000000000102';
const q = (sql, params = []) => db.query(sql, params);

try {
  await db.exec(`CREATE ROLE anon; CREATE ROLE authenticated; CREATE ROLE service_role BYPASSRLS;
      CREATE SCHEMA auth;
      CREATE TABLE auth.users(id uuid PRIMARY KEY,email text, raw_user_meta_data jsonb);
      CREATE FUNCTION auth.uid() RETURNS uuid LANGUAGE sql STABLE AS $$
          SELECT NULLIF(current_setting('request.jwt.claim.sub',true),'')::uuid $$;
      CREATE FUNCTION auth.role() RETURNS text LANGUAGE sql STABLE AS $$ SELECT current_user::text $$;`);
  for (const migration of ['001_initial_schema.sql','002_rls_policies.sql','003_financial_rpc_functions.sql']) {
    await db.exec((await fs.readFile(here('../migrations/' + migration), 'utf8'))
      .replace(/CREATE EXTENSION IF NOT EXISTS pgcrypto;/ig, ' '));
  }
  await q('INSERT INTO auth.users VALUES ($1,$2,$3),($4,$5,$6)',
    [admin,'manager@example.invalid','{}',customer,'customer@example.invalid','{}']);
  await db.exec(`ALTER TABLE public.profiles DISABLE TRIGGER trg_guard_profile_update;
      UPDATE public.profiles SET role='admin' WHERE id='${admin}';
      ALTER TABLE public.profiles ENABLE TRIGGER trg_guard_profile_update;
      GRANT USAGE ON SCHEMA public,auth TO authenticated;
      GRANT SELECT ON public.categories,public.games,public.products TO authenticated;
      GRANT UPDATE ON public.products TO authenticated;`);

  await db.exec(preview);
  assert.equal((await q('SELECT count(*)::integer AS n FROM public.games')).rows[0].n,0,'preview must leave no writes');
  await db.exec(fixtureApply);
  const draftState = (await q('SELECT id,is_active,price_afn,price_usd_minor,price_toman FROM public.products ORDER BY id')).rows;
  assert.equal(draftState.length,5);
  assert.ok(draftState.every(r => !r.is_active && Number(r.price_afn) === 0 &&
    Number(r.price_usd_minor) === 0 && Number(r.price_toman) === 0));
  const serviceState = (await q('SELECT id,image_key,is_active FROM public.games ORDER BY id')).rows;
  assert.equal(serviceState.length,5);
  assert.ok(serviceState.every(r => r.image_key === 'neutral_catalog' && r.is_active));
  for (const table of ['banners','telecom_providers','app_settings']) {
    assert.equal((await q('SELECT count(*)::integer AS n FROM public.'+table)).rows[0].n,0,
      'not creating unapproved promos, provider offers, or contact/payment instructions');
  }

  await db.exec('SET ROLE authenticated');
  await q("SELECT set_config('request.jwt.claim.sub',$1,false)",[customer]);
  assert.equal((await q('SELECT count(*)::integer AS n FROM public.games')).rows[0].n,5);
  assert.equal((await q('SELECT count(*)::integer AS n FROM public.categories')).rows[0].n,3);
  assert.equal((await q('SELECT count(*)::integer AS n FROM public.products')).rows[0].n,0);
  await assert.rejects(q("SELECT public.place_order_atomic('draft_pubg_uc','5192847301','','local-draft-order-test')"));
  assert.equal((await q("UPDATE public.products SET title='unauthorized change' WHERE id='draft_pubg_uc' RETURNING id")).rows.length,0);
  await q("SELECT set_config('request.jwt.claim.sub',$1,false)",[admin]);
  assert.equal((await q('SELECT count(*)::integer AS n FROM public.products')).rows[0].n,5);
  assert.equal((await q("UPDATE public.products SET title='Manager draft title',price_afn=99 WHERE id='draft_pubg_uc' RETURNING id")).rows.length,1);
  await db.exec('RESET ROLE');
  await db.exec(fixtureApply);
  assert.equal((await q("SELECT title,price_afn,is_active FROM public.products WHERE id='draft_pubg_uc'")).rows[0].title,'Manager draft title');
  assert.equal(Number((await q("SELECT price_afn FROM public.products WHERE id='draft_pubg_uc'")).rows[0].price_afn),99);
  assert.equal((await q('SELECT count(*)::integer AS n FROM public.products')).rows[0].n,5);
  assert.equal((await q('SELECT count(*)::integer AS n FROM public.orders')).rows[0].n,0);
  assert.equal((await q('SELECT count(*)::integer AS n FROM public.ledger_transactions')).rows[0].n,0);

  await db.exec(`DELETE FROM public.products WHERE id IN ('draft_internet_package','draft_cod_cp');
      DELETE FROM public.games WHERE id IN ('game_internet','game_cod');
      DELETE FROM public.categories WHERE id='cat_internet';
      INSERT INTO public.categories(id,slug,title,type,is_active) VALUES
        ('owner_internet','internet','Manager Internet Category','internet',true);
      INSERT INTO public.games(id,category_id,name,subtitle,service_type) VALUES
        ('custom_internet','owner_internet','Manager Internet Service','','internet_package'),
        ('owner_cod','cat_games','Call of Duty Mobile','','game_topup');`);
  await db.exec(fixtureApply);
  assert.equal((await q("SELECT title FROM public.categories WHERE slug='internet'")).rows[0].title,'Manager Internet Category');
  assert.equal((await q("SELECT count(*)::integer AS n FROM public.games WHERE id IN ('game_internet','game_cod')")).rows[0].n,0);
  console.log('PASS isolated PostgreSQL catalog preview, safe drafts, RLS visibility, manager editing, no checkout/debit, idempotency, and existing catalog preservation.');
} finally {
  await db.close();
}
