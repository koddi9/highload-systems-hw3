INSERT INTO default.events
WITH
    rand(1) % 100 AS type_roll,
    multiIf(type_roll < 55, 'view',
            type_roll < 80, 'click',
            type_roll < 90, 'add_to_cart',
            type_roll < 98, 'purchase', 'refund') AS kind,
    (rand(2) % 10000) / 10000 AS amount_roll,
    (SELECT count() FROM default.events) AS existing_rows
SELECT
    toDateTime('2026-09-01 00:00:00', 'UTC') + toIntervalSecond(rand(3) % (91 * 86400)),
    kind,
    number % 100000 + 1,
    ['RU', 'KZ', 'BY', 'AM', 'UZ'][rand(4) % 5 + 1],
    toDecimal64(if(kind IN ('view', 'click'), 0, 1 + pow(amount_roll, 3) * 999), 2)
FROM numbers(10000000)
-- Resume initialization by filling the missing rows.
WHERE number >= existing_rows
SETTINGS max_insert_threads = 1;
