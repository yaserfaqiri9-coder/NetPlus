-- Disposable cluster with a minimal product fixture only.
DO $$ DECLARE p jsonb; BEGIN
 IF current_database()<>'netplus_price_fixture' THEN RAISE EXCEPTION 'fixture only'; END IF;
 BEGIN
   PERFORM public.admin_toman_sale_rate('TOMAN','AFN',10000,7,'');
   RAISE EXCEPTION 'non-manager accepted';
 EXCEPTION WHEN insufficient_privilege THEN NULL; END;
 PERFORM set_config('fixture.manager','yes',true);
 INSERT INTO products VALUES
 ('a','small',8,0,10000,true,true),('b','large',15,0,25000,true,true),
 ('c','hidden',30,0,40000,true,false),('d','inactive',32,0,60000,false,true),
 ('e','no toman',40,0,0,true,true),('f','dependent',10,5,30000,true,true);
 INSERT INTO jahannet_native.sale_price_sources VALUES ('f','USD','AFN',5);
 p:=public.admin_toman_sale_rate('TOMAN','AFN',10000,7,'');
 ASSERT jsonb_array_length(p->'items')=2;
 ASSERT (SELECT price_afn=8 FROM products WHERE id='a');
 UPDATE products SET price_afn=9 WHERE id='a';
 BEGIN
   PERFORM public.admin_toman_sale_rate('TOMAN','AFN',10000,7,p->>'preview');
   RAISE EXCEPTION 'stale preview accepted';
 EXCEPTION WHEN SQLSTATE 'PT409' THEN NULL; END;
 p:=public.admin_toman_sale_rate('TOMAN','AFN',10000,7,'');
 PERFORM public.admin_toman_sale_rate('TOMAN','AFN',10000,7,p->>'preview');
 ASSERT (SELECT array_agg(price_afn ORDER BY id) FROM products)=ARRAY[7,18,30,32,40,10]::bigint[];
 p:=public.admin_catalog_sale_rate('TOMAN','AFN',10000,10,'');
 PERFORM public.admin_catalog_sale_rate('TOMAN','AFN',10000,10,p->>'preview');
 ASSERT (SELECT array_agg(price_afn ORDER BY id) FROM products)=ARRAY[10,25,30,32,40,10]::bigint[];
 UPDATE products SET price_toman=20000 WHERE id='a';
 ASSERT (SELECT price_afn=20 FROM products WHERE id='a');
 ASSERT (SELECT count(*)=2 FROM audit_logs);
END $$;
