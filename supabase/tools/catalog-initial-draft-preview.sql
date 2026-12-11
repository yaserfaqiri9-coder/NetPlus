-- Local preview only. Leave owner-edited services and prices alone.
BEGIN;
INSERT INTO public.categories(id,slug,title,type) VALUES
 ('cat_games','games','بازی‌ها','games'),('cat_internet','internet','انترنت','internet'),
 ('cat_recharge','recharge','کریدت','recharge') ON CONFLICT DO NOTHING;

WITH services(id,category_id,name,kind) AS (VALUES
 ('game_pubg','cat_games','PUBG Mobile','game_topup'),
 ('game_cod','cat_games','Call of Duty Mobile','game_topup'),
 ('game_freefire','cat_games','Free Fire','game_topup'),
 ('game_internet','cat_internet','Internet','internet_package'),
 ('game_recharge','cat_recharge','Mobile','mobile_recharge'))
INSERT INTO public.games(id,category_id,name,subtitle,service_type,image_key,is_active)
SELECT s.id,s.category_id,s.name,'',s.kind,'neutral_catalog',true FROM services s
JOIN public.categories c ON c.id=s.category_id
WHERE NOT EXISTS(SELECT 1 FROM public.games g WHERE lower(g.name)=lower(s.name))
ON CONFLICT DO NOTHING;

WITH drafts(id,game) AS (VALUES
 ('draft_pubg_uc','game_pubg'),('draft_cod_cp','game_cod'),('draft_freefire','game_freefire'),
 ('draft_internet_package','game_internet'),('draft_recharge','game_recharge'))
INSERT INTO public.products(id,game_id,title,price_afn,price_usd_minor,price_toman,is_active)
SELECT d.id,d.game,g.name,0,0,0,false FROM drafts d JOIN public.games g ON g.id=d.game
WHERE g.image_key='neutral_catalog' ON CONFLICT DO NOTHING;
ROLLBACK;
