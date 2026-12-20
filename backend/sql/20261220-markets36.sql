BEGIN;
SET LOCAL lock_timeout='4s';
SET LOCAL statement_timeout='15s';
LOCK TABLE public.games,public.telecom_providers IN SHARE ROW EXCLUSIVE MODE;
CREATE TEMP TABLE countries(iso text, country text, prefix text, digits int, pos int) ON COMMIT DROP;
INSERT INTO countries VALUES ('ir','ایران','98',10,1101),('tr','ترکیه','90',10,1102),('pk','پاکستان','92',10,1103),('tj','تاجیکستان','992',9,1104);
CREATE TEMP TABLE networks ON COMMIT DROP AS
SELECT 'prov_jn_country_'||prefix||'_'||tag AS id,upper(iso||tag) AS code,brand AS name,fa||' ('||country||')' AS persian_name
FROM countries JOIN (VALUES
 ('ir','mci','Hamrah Aval (MCI)','همراه اول'),('ir','mtn','Irancell','ایرانسل'),('ir','rtl','RighTel','رایتل'),
 ('tr','tc','Turkcell','ترکسل'),('tr','tt','Türk Telekom','ترک تلکام'),('tr','vf','Vodafone Türkiye','ودافون'),
 ('pk','jazz','Jazz','جاز'),('pk','zong','Zong','زونگ'),('pk','ufone','Ufone','یوفون'),('pk','tel','Telenor Pakistan','تلنور'),('pk','scom','SCOM','اسکام'),
 ('tj','tc','Tcell','تی‌سل'),('tj','bm','Babilon-Mobile','بابیلون موبایل'),('tj','mf','MegaFon','مگافون'),('tj','zet','ZET-Mobile','زت موبایل')
) v(iso,tag,brand,fa) USING(iso);
CREATE TEMP TABLE markets ON COMMIT DROP AS
SELECT 'svc_jn_market_'||iso||'_'||kind AS id,c.id AS category_id,g.name||' '||country AS name,g.image_key,kind,country,'+'||prefix AS dial,digits,pos
FROM countries CROSS JOIN (VALUES ('internet'),('sms'),('voice')) k(kind)
JOIN public.categories c ON c.id='cat_jn_'||kind AND c.is_active
JOIN public.games g ON g.id='svc_jn_'||kind AND g.is_active;
CREATE TEMP VIEW previous_catalog AS
 SELECT (SELECT md5(string_agg(to_jsonb(g)::text,'|' ORDER BY id)) FROM public.games g WHERE NOT EXISTS(SELECT FROM markets m WHERE m.id=g.id)) games,
 (SELECT md5(string_agg(to_jsonb(t)::text,'|' ORDER BY id)) FROM public.telecom_providers t WHERE NOT EXISTS(SELECT FROM networks n WHERE n.id=t.id)) providers,
 (SELECT md5(string_agg(to_jsonb(p)::text,'|' ORDER BY id)) FROM public.products p) products;
CREATE TEMP TABLE original ON COMMIT DROP AS SELECT * FROM previous_catalog;
INSERT INTO public.games(id,category_id,name,subtitle,image_key,service_type,requires_player_id,is_popular,is_active,home_order,market_kind,country_name,dial_prefix,national_length,delivery_verified)
SELECT id,category_id,name,country,image_key,'internet_package',false,false,true,pos,kind,country,dial,digits,false FROM markets
ON CONFLICT(id) DO NOTHING;
INSERT INTO public.telecom_providers(id,code,name,persian_name,is_active)
SELECT id,code,name,persian_name,true FROM networks ON CONFLICT(id) DO NOTHING;
DO $check$
BEGIN
 IF (SELECT count(*) FROM markets m JOIN public.games g USING(id) WHERE g.category_id=m.category_id AND g.name=m.name AND g.is_active AND NOT g.delivery_verified AND NOT g.is_popular AND g.market_kind=m.kind AND g.country_name=m.country AND g.dial_prefix=m.dial AND g.national_length=m.digits)<>12
 OR EXISTS(SELECT FROM markets m JOIN public.games g ON g.market_kind=m.kind AND g.dial_prefix=m.dial AND g.is_active AND g.id<>m.id)
 OR (SELECT count(*) FROM networks JOIN public.telecom_providers USING(id,code,name,persian_name) WHERE is_active)<>15
 OR EXISTS(SELECT FROM public.products WHERE game_id IN(SELECT id FROM markets) OR provider_id IN(SELECT id FROM networks))
 OR EXISTS(TABLE original EXCEPT TABLE previous_catalog)
 THEN RAISE EXCEPTION 'Catalog validation failed'; END IF;
END $check$;
DROP VIEW previous_catalog;
COMMIT;
