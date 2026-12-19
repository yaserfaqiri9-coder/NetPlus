import pg from 'pg';
import { ApiError, assert } from './security.mjs';
import { exactJson } from './json.mjs';

pg.types.setTypeParser(20,value=>BigInt(value));
pg.types.setTypeParser(114,value=>exactJson.parse(value));
pg.types.setTypeParser(3802,value=>exactJson.parse(value));

export function database(connectionString) {
  const pool = new pg.Pool({ connectionString, max: 4, idleTimeoutMillis: 10000,
    connectionTimeoutMillis: 3000, statement_timeout: 8000,
    idle_in_transaction_session_timeout: 10000, application_name: 'jahannet-api' });
  pool.on('error', () => console.error(JSON.stringify({ event: 'database_connection_error' })));
  let inFlight = 0;
  async function transaction(claims, fn) {
    if (inFlight >= 20) throw new ApiError(503, 'server_busy');
    inFlight++;
    let client,discard=false;
    try {
      client = await pool.connect(); await client.query('BEGIN');
      if (claims) {
        await client.query("SELECT set_config('request.jwt.claims',$1,true)", [JSON.stringify(claims)]);
        await client.query('SET LOCAL ROLE authenticated');
      }
      const value = await fn(client);
      await client.query('COMMIT'); return value;
    } catch (e) {
      if (client) await client.query('ROLLBACK').catch(() => {discard=true;});
      if(e.code==='57014'||e.code==='ECONNREFUSED'||e.code==='ETIMEDOUT'||e.message==='timeout exceeded when trying to connect')
        throw new ApiError(503,'server_busy');
      throw e;
    } finally { if (client) client.release(discard); inFlight--; }
  }
  const dataTables = new Set(['profiles','wallets','categories','banners','games','telecom_providers','products','catalog_products',
    'orders','order_status_history','ledger_transactions','deposit_requests','notifications','app_settings','payment_methods']);
  const catalog = new Set(['categories','banners','games','telecom_providers','products','app_settings']);
  const rpcNames = new Set(['jahan_allocation_replace','jahan_open_order_change','jahan_completed_order_change','jahan_completed_order_history','jahan_order_execution','jahan_cost','jahan_treasury_fund','jahan_treasury_reverse','jahan_treasury_report','select_initial_currency','select_google_currency','place_order_quoted_v2','place_afghan_recharge_v3','afghan_recharge_rate',
    'admin_catalog_sale_rate','admin_toman_sale_rate','admin_product_price_basis','admin_sales_week','admin_change_customer_currency','admin_adjust_wallet_balance_v2','admin_review_deposit_request','admin_update_order_status',
    'admin_set_customer_active','admin_dashboard_counts','admin_financial_summary','admin_report_ledger',
    'admin_report_audit','admin_fulfillment_cost','admin_set_fulfillment_cost','admin_save_payment_method',
    'admin_archive_payment_method','submit_deposit_request_v2']);
  let columns = new Map(); let functions = new Map();
  async function initialize() {
    const result = await pool.query(`SELECT c.relname table_name,a.attname column_name FROM pg_attribute a
      JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace
      WHERE n.nspname='public' AND c.relkind IN ('r','p','v') AND a.attnum>0 AND NOT a.attisdropped`);
    for (const row of result.rows) {
      if (!columns.has(row.table_name)) columns.set(row.table_name, new Set());
      columns.get(row.table_name).add(row.column_name);
    }
    const result2 = await pool.query(`SELECT p.proname,p.proargnames,p.pronargdefaults,p.proretset,
      t.typtype,format_type(p.prorettype,null) result_type,
      ARRAY(SELECT format_type(x,null) FROM unnest(p.proargtypes::oid[]) x) argtypes
      FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace JOIN pg_type t ON t.oid=p.prorettype
      WHERE n.nspname='public' AND p.prokind='f'`);
    for (const row of result2.rows) if (rpcNames.has(row.proname)) {
      assert(!functions.has(row.proname), 500, 'ambiguous_rpc'); functions.set(row.proname, row);
    }
  }
  const identifier = x => { assert(/^[a-z_][a-z0-9_]*$/.test(x)); return `"${x}"`; };
  function column(table, name) { assert(dataTables.has(table) && columns.get(table)?.has(name)); return identifier(name); }
  async function rpc(client, name, payload) {
    const fn = functions.get(name); assert(fn && payload && !Array.isArray(payload), 400, 'unknown_operation');
    // PostgreSQL returns NULL proargnames for zero-argument functions.
    const args = (fn.proargnames ?? []).slice(0, fn.argtypes.length); const keys = Object.keys(payload);
    assert(keys.every(key => args.includes(key)), 400, 'unknown_argument');
    const required = args.slice(0, args.length - fn.pronargdefaults);
    assert(required.every(key => Object.hasOwn(payload, key)), 400, 'missing_argument');
    const values = []; const bindings = [];
    for (const key of args) if (Object.hasOwn(payload,key)) {
      values.push(payload[key]); bindings.push(`${identifier(key)} => $${values.length}::${fn.argtypes[args.indexOf(key)]}`);
    }
    const call = `public.${identifier(name)}(${bindings.join(',')})`;
    if (fn.proretset || fn.typtype === 'c') {
      const out = await client.query(`SELECT to_jsonb(r) value FROM ${call} r`, values);
      return fn.proretset ? out.rows.map(x => x.value) : out.rows[0]?.value ?? null;
    }
    return (await client.query(`SELECT to_jsonb(${call}) value`, values)).rows[0].value;
  }
  return { pool, transaction, initialize, dataTables, catalog, columns, identifier, column, rpc };
}
