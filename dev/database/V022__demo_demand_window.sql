-- The demonstration contains paid orders before installation. Only its own SKU
-- fixtures represent 60 days of history and have a one-piece ERP equivalent.
UPDATE mall_product p JOIN mall_product_sku k ON k.product_id=p.id
SET p.unit='件', p.create_time=CURRENT_DATE-INTERVAL 60 DAY, k.create_time=CURRENT_DATE-INTERVAL 60 DAY
WHERE p.create_by='p16-demo' AND k.create_by='p16-demo'
  AND p.product_code='DEMO-P16-BOOK' AND k.sku_code IN ('DEMO-P16-BLUE','DEMO-P16-GREEN');
