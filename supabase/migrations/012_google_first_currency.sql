-- Existing profiles keep their currency/status and existing one-wallet uniqueness.
BEGIN;
SET LOCAL lock_timeout='3s';
SET LOCAL statement_timeout='25s';

ALTER TABLE public.profiles ADD COLUMN currency_selection_pending boolean NOT NULL DEFAULT false;
CREATE TABLE arianagame_private.google_currency_accounts (
    user_id uuid PRIMARY KEY REFERENCES public.profiles(id) ON DELETE CASCADE
);
ALTER TABLE arianagame_private.google_currency_accounts ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON arianagame_private.google_currency_accounts FROM PUBLIC,anon,authenticated,service_role;

-- The existing profile/wallet trigger uses user_metadata.currency. Do not let
-- customer-controlled metadata choose any Google currency ahead of this flow.
CREATE FUNCTION arianagame_private.google_currency_initial_metadata()
RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path=''
AS $$ BEGIN
 IF NEW.raw_app_meta_data->>'provider'='google' AND COALESCE(NEW.phone,'')='' THEN
    NEW.raw_user_meta_data:=COALESCE(NEW.raw_user_meta_data,'{}'::jsonb)||'{"currency":"AFN"}'::jsonb;
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER zz_arianagame_google_currency_initial_metadata
  BEFORE INSERT ON auth.users FOR EACH ROW EXECUTE FUNCTION arianagame_private.google_currency_initial_metadata();
REVOKE ALL ON FUNCTION arianagame_private.google_currency_initial_metadata() FROM PUBLIC,anon,authenticated,service_role;

-- Match the existing hosted profile protection and extend it to the new flag.
-- Direct clients never own the table; SECURITY DEFINER RPCs below are owned by
-- that same migration owner and retain explicit checks where they alter fields.
CREATE OR REPLACE FUNCTION public.guard_profile_update()
RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path=''
AS $$ BEGIN
    IF NEW.role IS DISTINCT FROM OLD.role OR NEW.is_active IS DISTINCT FROM OLD.is_active
         OR NEW.currency IS DISTINCT FROM OLD.currency
         OR NEW.currency_selection_pending IS DISTINCT FROM OLD.currency_selection_pending THEN
        IF current_user IS DISTINCT FROM
          (SELECT pg_catalog.pg_get_userbyid(c.relowner) FROM pg_catalog.pg_class c WHERE c.oid=TG_RELID) THEN
          RAISE EXCEPTION 'Unauthorized modification of protected profile fields' USING ERRCODE='42501';
        END IF;
    END IF;
    NEW.updated_at:=pg_catalog.now();
    RETURN NEW;
END $$;
REVOKE ALL ON FUNCTION public.guard_profile_update() FROM PUBLIC,anon,authenticated,service_role;
REVOKE INSERT,UPDATE,DELETE ON public.profiles,public.wallets FROM PUBLIC,anon,authenticated;
GRANT UPDATE(full_name,phone,avatar_url) ON public.profiles TO authenticated;
REVOKE UPDATE(role,is_active,currency,currency_selection_pending) ON public.profiles FROM PUBLIC,anon,authenticated;
REVOKE UPDATE(currency,balance_minor) ON public.wallets FROM PUBLIC,anon,authenticated;

CREATE FUNCTION arianagame_private.mark_google_currency_pending()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$ BEGIN
 IF NEW.raw_app_meta_data->>'provider'='google' AND COALESCE(NEW.phone,'')='' THEN
    -- Auth AFTER INSERT triggers run in name order. on_auth_user_created must have
    -- provisioned exactly one zero wallet using the requested placeholder.
    IF NOT EXISTS(SELECT 1 FROM public.wallets w WHERE w.user_id=NEW.id AND w.currency='AFN' AND w.balance_minor=0) THEN
      RAISE EXCEPTION 'Google account wallet provisioning failed' USING ERRCODE='55000';
    END IF;
    UPDATE public.profiles SET currency_selection_pending=true WHERE id=NEW.id AND role='customer' AND currency='AFN';
    IF NOT FOUND THEN RAISE EXCEPTION 'Google customer profile provisioning failed' USING ERRCODE='55000'; END IF;
    INSERT INTO arianagame_private.google_currency_accounts(user_id) VALUES(NEW.id);
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER zz_arianagame_mark_google_currency_pending
  AFTER INSERT ON auth.users FOR EACH ROW EXECUTE FUNCTION arianagame_private.mark_google_currency_pending();
REVOKE ALL ON FUNCTION arianagame_private.mark_google_currency_pending() FROM PUBLIC,anon,authenticated,service_role;

CREATE FUNCTION arianagame_private.guard_pending_currency_wallet()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$ BEGIN
 IF EXISTS(SELECT 1 FROM public.profiles p WHERE p.id=OLD.user_id AND p.currency_selection_pending) THEN
   RAISE EXCEPTION 'CURRENCY_SELECTION_REQUIRED' USING ERRCODE='PT409';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER arianagame_guard_pending_currency_wallet
  BEFORE UPDATE ON public.wallets FOR EACH ROW EXECUTE FUNCTION arianagame_private.guard_pending_currency_wallet();
REVOKE ALL ON FUNCTION arianagame_private.guard_pending_currency_wallet() FROM PUBLIC,anon,authenticated,service_role;

CREATE FUNCTION arianagame_private.guard_deposit_currency()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$
DECLARE v_wallet_currency text;
BEGIN
 -- Same wallet mutex as currency selection and checkout, so a pending payment
 -- request cannot race and capture obsolete currency.
 SELECT w.currency INTO v_wallet_currency FROM public.wallets w WHERE w.user_id=NEW.user_id FOR UPDATE;
 IF EXISTS(SELECT 1 FROM public.profiles p WHERE p.id=NEW.user_id AND p.currency_selection_pending) THEN
   RAISE EXCEPTION 'CURRENCY_SELECTION_REQUIRED' USING ERRCODE='PT409';
 END IF;
 IF v_wallet_currency IS NULL OR NEW.currency IS DISTINCT FROM v_wallet_currency THEN
   RAISE EXCEPTION 'DEPOSIT_CURRENCY_CHANGED' USING ERRCODE='PT409';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER arianagame_guard_deposit_currency
  BEFORE INSERT ON public.deposit_requests FOR EACH ROW EXECUTE FUNCTION arianagame_private.guard_deposit_currency();
REVOKE ALL ON FUNCTION arianagame_private.guard_deposit_currency() FROM PUBLIC,anon,authenticated,service_role;

CREATE FUNCTION public.select_google_currency(p_currency text)
RETURNS text LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$
DECLARE
 v_uid uuid:=auth.uid();
 v_wallet public.wallets%ROWTYPE;
 v_profile public.profiles%ROWTYPE;
BEGIN
 IF NOT public.arianagame_has_live_session() THEN RAISE EXCEPTION 'Session expired' USING ERRCODE='42501'; END IF;
 IF p_currency IS NULL OR p_currency NOT IN ('AFN','USD','TOMAN') THEN
   RAISE EXCEPTION 'CURRENCY_SELECTION_INVALID' USING ERRCODE='22023';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM arianagame_private.google_currency_accounts g WHERE g.user_id=v_uid) THEN
   RAISE EXCEPTION 'GOOGLE_CURRENCY_SELECTION_NOT_APPLICABLE' USING ERRCODE='42501';
 END IF;
 SELECT w.* INTO STRICT v_wallet FROM public.wallets w WHERE w.user_id=v_uid FOR UPDATE;
 SELECT p.* INTO STRICT v_profile FROM public.profiles p WHERE p.id=v_uid FOR UPDATE;
 IF v_profile.role IS DISTINCT FROM 'customer' OR NOT public.arianagame_has_live_session() THEN
    RAISE EXCEPTION 'Not permitted' USING ERRCODE='42501';
 END IF;
 IF v_profile.currency IS DISTINCT FROM v_wallet.currency THEN
   RAISE EXCEPTION 'CURRENCY_ACCOUNT_INCONSISTENT' USING ERRCODE='55000';
 END IF;
 IF NOT v_profile.currency_selection_pending THEN
    IF v_wallet.currency=p_currency THEN RETURN v_wallet.currency; END IF;
    RAISE EXCEPTION 'CURRENCY_ALREADY_SELECTED' USING ERRCODE='PT409';
 END IF;
 IF v_wallet.balance_minor<>0 OR EXISTS(SELECT 1 FROM public.orders o WHERE o.user_id=v_uid)
   OR EXISTS(SELECT 1 FROM public.ledger_transactions l WHERE l.user_id=v_uid)
   OR EXISTS(SELECT 1 FROM public.deposit_requests d WHERE d.user_id=v_uid) THEN
    RAISE EXCEPTION 'CURRENCY_ACCOUNT_ALREADY_HAS_ACTIVITY' USING ERRCODE='PT409';
 END IF;
 UPDATE public.profiles SET currency=p_currency,currency_selection_pending=false WHERE id=v_uid;
 UPDATE public.wallets SET currency=p_currency,updated_at=pg_catalog.now() WHERE id=v_wallet.id;
 RETURN p_currency;
END $$;
REVOKE ALL ON FUNCTION public.select_google_currency(text) FROM PUBLIC,anon,authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.select_google_currency(text) TO authenticated;

CREATE OR REPLACE FUNCTION public.select_initial_currency(p_currency text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$
DECLARE v_uid uuid:=auth.uid();
BEGIN
 IF NOT public.arianagame_has_live_session() THEN RAISE EXCEPTION 'Session expired' USING ERRCODE='42501'; END IF;
 IF EXISTS(SELECT 1 FROM arianagame_private.google_currency_accounts g WHERE g.user_id=v_uid) THEN
   RAISE EXCEPTION 'GOOGLE_CURRENCY_SELECTION_REQUIRED' USING ERRCODE='PT409';
 END IF;
 PERFORM 1 FROM public.wallets w WHERE w.user_id=v_uid FOR UPDATE;
 IF EXISTS(SELECT 1 FROM public.deposit_requests d WHERE d.user_id=v_uid) THEN
   RAISE EXCEPTION 'Currency cannot be changed after financial activity' USING ERRCODE='PT409';
 END IF;
 PERFORM arianagame_private.select_initial_currency(p_currency);
END $$;
REVOKE ALL ON FUNCTION public.select_initial_currency(text) FROM PUBLIC,anon,authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.select_initial_currency(text) TO authenticated;
-- Manual credits/debits must preserve the currency shown to the manager, even
-- if their screen was opened before the customer completed Google onboarding.
CREATE FUNCTION public.admin_adjust_wallet_balance_v2(
 p_target_user_id uuid,p_amount_minor bigint,p_is_credit boolean,p_payment_reference text,p_notes text,
 p_idempotency_key text,p_expected_currency text
) RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$
DECLARE v_wallet_currency text;
BEGIN
 IF NOT public.is_admin() THEN RAISE EXCEPTION 'Administrator second factor required' USING ERRCODE='42501'; END IF;
 IF p_expected_currency IS NULL OR p_expected_currency NOT IN ('AFN','USD','TOMAN') THEN
   RAISE EXCEPTION 'WALLET_CURRENCY_INVALID' USING ERRCODE='22023';
 END IF;
 SELECT w.currency INTO v_wallet_currency FROM public.wallets w WHERE w.user_id=p_target_user_id FOR UPDATE;
 IF EXISTS(SELECT 1 FROM public.profiles p WHERE p.id=p_target_user_id AND p.currency_selection_pending) THEN
   RAISE EXCEPTION 'CURRENCY_SELECTION_REQUIRED' USING ERRCODE='PT409';
 END IF;
 IF v_wallet_currency IS DISTINCT FROM p_expected_currency THEN
   RAISE EXCEPTION 'WALLET_CURRENCY_CHANGED' USING ERRCODE='PT409';
 END IF;
 IF NOT public.is_admin() THEN RAISE EXCEPTION 'Administrator second factor required' USING ERRCODE='42501'; END IF;
 PERFORM arianagame_private.admin_adjust_wallet_balance(p_target_user_id,p_amount_minor,p_is_credit,p_payment_reference,p_notes,p_idempotency_key);
END $$;
CREATE OR REPLACE FUNCTION public.admin_adjust_wallet_balance(
 p_target_user_id uuid,p_amount_minor bigint,p_is_credit boolean,p_payment_reference text,p_notes text,p_idempotency_key text
) RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$ BEGIN
 IF NOT public.is_admin() THEN RAISE EXCEPTION 'Administrator second factor required' USING ERRCODE='42501'; END IF;
 IF EXISTS(SELECT 1 FROM arianagame_private.google_currency_accounts g WHERE g.user_id=p_target_user_id) THEN
   RAISE EXCEPTION 'WALLET_CURRENCY_QUOTE_REQUIRED' USING ERRCODE='PT409';
 END IF;
 PERFORM arianagame_private.admin_adjust_wallet_balance(p_target_user_id,p_amount_minor,p_is_credit,p_payment_reference,p_notes,p_idempotency_key);
END $$;
REVOKE ALL ON FUNCTION public.admin_adjust_wallet_balance_v2(uuid,bigint,boolean,text,text,text,text),
  public.admin_adjust_wallet_balance(uuid,bigint,boolean,text,text,text) FROM PUBLIC,anon,authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.admin_adjust_wallet_balance_v2(uuid,bigint,boolean,text,text,text,text),
  public.admin_adjust_wallet_balance(uuid,bigint,boolean,text,text,text) TO authenticated;
NOTIFY pgrst,'reload schema';
COMMIT;
