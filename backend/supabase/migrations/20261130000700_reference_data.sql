-- BLOXA V2 — 0007 Reference data required in every environment (idempotent).
-- Categories, approved credit rewards, starter avatar catalog and official store listings.

insert into public.game_categories (slug, name, sort_order) values
  ('adventure', 'Adventure', 10), ('obby', 'Obstacle Course', 20), ('puzzle', 'Puzzle', 30),
  ('racing', 'Racing', 40), ('simulation', 'Simulation', 50), ('sports', 'Sports', 60),
  ('building', 'Building', 70), ('arcade', 'Arcade', 80)
on conflict (slug) do nothing;

insert into public.credit_rewards (id, description, amount, daily_cap) values
  ('daily_login',     'Daily login reward',        25, 1),
  ('game_completed',  'Completed a game session',  10, 10),
  ('first_publish',   'Published your first game', 200, 1)
on conflict (id) do nothing;

insert into public.avatar_catalog (slug, name, slot, rarity, appearance, is_default) values
  ('hair-short-brown',   'Short Hair',      'hair',      'common',    '{"shape":"hair_short","primary":"#5B3A29","secondary":"#3E271B"}', true),
  ('face-smile',         'Smile',           'face',      'common',    '{"shape":"face_smile","primary":"#1F2430","secondary":"#FFFFFF"}', true),
  ('shirt-tee-teal',     'Teal Tee',        'shirt',     'common',    '{"shape":"shirt_tee","primary":"#14B8A6","secondary":"#0F766E"}', true),
  ('pants-jeans',        'Jeans',           'pants',     'common',    '{"shape":"pants_straight","primary":"#2F4A7A","secondary":"#203558"}', true),
  ('shoes-sneakers',     'Sneakers',        'shoes',     'common',    '{"shape":"shoes_sneaker","primary":"#F5F5F5","secondary":"#9CA3AF"}', true),
  ('hat-cap-coral',      'Coral Cap',       'hat',       'common',    '{"shape":"hat_cap","primary":"#FB7185","secondary":"#BE123C"}', false),
  ('hat-beanie-violet',  'Violet Beanie',   'hat',       'uncommon',  '{"shape":"hat_beanie","primary":"#8B5CF6","secondary":"#6D28D9"}', false),
  ('hat-crown-gold',     'Pixel Crown',     'hat',       'epic',      '{"shape":"hat_crown","primary":"#FACC15","secondary":"#CA8A04"}', false),
  ('hair-spiky-blue',    'Spiky Hair',      'hair',      'uncommon',  '{"shape":"hair_spiky","primary":"#3B82F6","secondary":"#1D4ED8"}', false),
  ('face-cool',          'Cool Shades',     'face',      'rare',      '{"shape":"face_shades","primary":"#111827","secondary":"#38BDF8"}', false),
  ('shirt-hoodie-orange','Orange Hoodie',   'shirt',     'uncommon',  '{"shape":"shirt_hoodie","primary":"#F97316","secondary":"#C2410C"}', false),
  ('shirt-jacket-black', 'Night Jacket',    'shirt',     'rare',      '{"shape":"shirt_jacket","primary":"#1F2937","secondary":"#F59E0B"}', false),
  ('pants-cargo-olive',  'Cargo Pants',     'pants',     'uncommon',  '{"shape":"pants_cargo","primary":"#65733A","secondary":"#4B5527"}', false),
  ('shoes-boots-red',    'Trail Boots',     'shoes',     'rare',      '{"shape":"shoes_boot","primary":"#B91C1C","secondary":"#450A0A"}', false),
  ('back-cape-indigo',   'Indigo Cape',     'back',      'epic',      '{"shape":"back_cape","primary":"#4F46E5","secondary":"#312E81"}', false),
  ('back-wings-sky',     'Sky Wings',       'back',      'legendary', '{"shape":"back_wings","primary":"#E0F2FE","secondary":"#7DD3FC"}', false),
  ('acc-headphones',     'Headphones',      'accessory', 'uncommon',  '{"shape":"acc_headphones","primary":"#E11D48","secondary":"#1F2937"}', false),
  ('acc-scarf-mint',     'Mint Scarf',      'accessory', 'common',    '{"shape":"acc_scarf","primary":"#6EE7B7","secondary":"#059669"}', false)
on conflict (slug) do nothing;

insert into public.marketplace_items (catalog_item_id, price_credits)
select c.id, p.price
from (values ('hat-cap-coral', 40), ('hat-beanie-violet', 75), ('hat-crown-gold', 600),
             ('hair-spiky-blue', 80), ('face-cool', 150), ('shirt-hoodie-orange', 90),
             ('shirt-jacket-black', 180), ('pants-cargo-olive', 70), ('shoes-boots-red', 160),
             ('back-cape-indigo', 500), ('back-wings-sky', 1200), ('acc-headphones', 85),
             ('acc-scarf-mint', 35)) as p (slug, price)
join public.avatar_catalog c on c.slug = p.slug
on conflict (catalog_item_id) do nothing;
