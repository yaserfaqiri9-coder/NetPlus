BEGIN;
REVOKE ALL ON ALL TABLES IN SCHEMA public,auth,storage,arianagame_private FROM PUBLIC,anon,authenticated,service_role;
REVOKE ALL ON ALL FUNCTIONS IN SCHEMA public,auth,storage,arianagame_private FROM PUBLIC,anon,authenticated,service_role;
GRANT USAGE ON SCHEMA public,auth,storage TO authenticated;
GRANT SELECT ON public.profiles,public.wallets,public.categories,public.banners,public.games,
 public.telecom_providers,public.products,public.orders,public.order_status_history,
 public.ledger_transactions,public.deposit_requests,public.notifications,public.app_settings,public.payment_methods TO authenticated;
GRANT SELECT ON public.catalog_products TO authenticated;
GRANT EXECUTE ON FUNCTION arianagame_private.catalog_previews() TO authenticated;
GRANT INSERT,UPDATE,DELETE ON public.categories,public.banners,public.games,public.telecom_providers,public.products,public.app_settings TO authenticated;
GRANT UPDATE(full_name,phone) ON public.profiles TO authenticated;
GRANT INSERT ON public.notifications TO authenticated;
GRANT UPDATE(is_read) ON public.notifications TO authenticated;
GRANT SELECT,INSERT ON storage.objects TO authenticated;
GRANT SELECT ON storage.buckets TO authenticated;
GRANT EXECUTE ON FUNCTION auth.uid(),auth.jwt(),auth.role(),auth.email(),storage.foldername(text),storage.filename(text),storage.extension(text) TO authenticated;
DO $$
DECLARE r record;
BEGIN
 FOR r IN SELECT p.oid::regprocedure AS signature FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
  WHERE n.nspname='public' AND p.proname=ANY(ARRAY[
  'is_admin','arianagame_has_live_session','select_initial_currency','select_google_currency','place_order_quoted_v2',
  'admin_sales_week','admin_change_customer_currency','admin_adjust_wallet_balance_v2','admin_review_deposit_request','admin_update_order_status','admin_set_customer_active',
  'jahan_order_execution','jahan_cost','jahan_treasury_fund','jahan_treasury_reverse','jahan_treasury_report','admin_dashboard_counts','admin_financial_summary','admin_report_ledger','admin_report_audit',
  'admin_fulfillment_cost','admin_set_fulfillment_cost','admin_save_payment_method','admin_archive_payment_method','submit_deposit_request_v2'])
 LOOP EXECUTE format('GRANT EXECUTE ON FUNCTION %s TO authenticated',r.signature); END LOOP;
END $$;
DO $$
DECLARE r record;
BEGIN
 FOR r IN SELECT p.oid::regprocedure signature FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
  WHERE n.nspname='public' AND p.proname=ANY(ARRAY['assistance_operator_session_valid','list_pending_assistance',
  'admin_review_assistance_request','issue_verified_account_invitation','consume_account_assistance_token',
  'begin_assisted_recovery','finish_assisted_recovery'])
 LOOP EXECUTE format('GRANT EXECUTE ON FUNCTION %s TO jahannet_api',r.signature); END LOOP;
END $$;
COMMIT;
