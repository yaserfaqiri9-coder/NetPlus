BEGIN; SET LOCAL lock_timeout='3s';
DO $$ BEGIN IF current_database()<>'jahannet' THEN RAISE EXCEPTION 'wrong database'; END IF; END $$;
CREATE TRIGGER treasury_match_wallet AFTER INSERT ON public.ledger_transactions FOR EACH ROW EXECUTE FUNCTION jahannet_native.match_wallet_leg();
COMMIT;
