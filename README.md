# ДЗ №3. Большие данные и NoSQL

## Запуск

```powershell
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
# При первом запуске нужно указать два непустых пароля в .env
docker compose up --build -d
docker compose wait hadoop-init
docker compose ps
```

## Hadoop

HDFS хранит три реплики на трёх DataNode. При блоке 32 МиБ файл от 200 МиБ делится минимум на семь блоков. 
MapReduce выполняется локально в Hadoop-клиенте и читает вход из HDFS. 
Битые строки попадают в `Malformed rows`, суммы считаются в целых копейках.
До опыта записана гипотеза. После остановки одного DataNode у каждого блока останутся две реплики. 
`fsck` покажет недорепликацию, чтение и агрегация продолжатся. После возврата узла число недореплицированных блоков вернётся к нулю.

```powershell
docker compose run --rm --no-deps hadoop-init fsck
docker compose run --rm --no-deps hadoop-init smoke
docker compose run --rm --no-deps hadoop-init compare
docker compose stop datanode3
docker compose run --rm --no-deps hadoop-init degraded
docker compose start datanode3
docker compose run --rm --no-deps hadoop-init restored
```

В обоих прогонах `Map output records` составил 4323642. Mapper выдаёт по записи на событие, затем combiner суммирует записи по типу на стороне map-задачи. 
С ним `Reduce input records` снизился с 4323642 до 65. Итоги совпали.

<details>
<summary>Скриншоты Hadoop</summary>

Файл занял семь блоков. У каждого блока по реплике на каждом из трёх узлов.

![Блоки HDFS и адреса реплик](docs/screenshots/hadoop-blocks.png)

Счётчики двух запусков и совпавшие итоги по типам событий.

![MapReduce с combiner и без него](docs/screenshots/hadoop-combiner.png)

При двух DataNode все семь блоков были недореплицированы. Файл прочитался полностью, задача завершилась. После возврата узла недореплицированных блоков стало ноль.

![Чтение и агрегация после отказа DataNode и восстановление реплик](docs/screenshots/hadoop-failover.png)

</details>

## ClickHouse

`events` содержит 10 млн событий за сентябрь–ноябрь 2026 года. Партиции по месяцу ограничивают чтение при фильтре по времени. 
Сортировка по типу, времени и пользователю группирует покупки и поддерживает выборки по типу и диапазону времени. 
Запросы выполняются как `analyst_ro` с лимитами 2 ГиБ, 30 с и 100 запросов в час

```powershell
docker compose exec -T clickhouse bash /opt/hw3/query.sh 01_hourly | Select-Object -First 16 -Wait
docker compose exec -T clickhouse bash /opt/hw3/query.sh 02_top_buyers
docker compose exec -T clickhouse bash /opt/hw3/query.sh 03_quantiles
```

<details>
<summary>Скриншоты ClickHouse</summary>

Число событий каждого типа за последние три часа из результата запроса.

![События по типу и часу](docs/screenshots/clickhouse-hourly.png)

Десять пользователей с наибольшей суммой покупок.

![Топ-10 пользователей по сумме purchase](docs/screenshots/clickhouse-buyers.png)

Квантили суммы 0,5, 0,9 и 0,99 по странам.

![Квантили amount по странам](docs/screenshots/clickhouse-quantiles.png)

</details>

## Redis

Лидерборд использует `ZADD` и `ZREVRANGE WITHSCORES`. При лимите 64 МиБ `noeviction` сохраняет существующий рейтинг и отклоняет записи, 
требующие дополнительной памяти. AOF записывает изменения на диск. Ключ каждого прогона доступен один час.

```powershell
docker compose run --rm --build redis-load --lab.operations=10000
docker compose exec -T redis redis-cli CONFIG GET appendonly maxmemory maxmemory-policy
docker compose exec -T redis redis-cli INFO memory persistence | Select-String '^used_memory_human:|^aof_enabled:|^aof_last_write_status:'
```

<details>
<summary>Скриншоты Redis</summary>

Выполнено 9900 записей и 100 чтений топа. Ошибок не было.

![Итог нагрузочного прогона Redis](docs/screenshots/redis-load.png)

Топ-10 игроков после прогона.

![Рейтинг и баллы лидеров](docs/screenshots/redis-top.png)

Лимит и потребление памяти, политика вытеснения и состояние AOF.

![Память Redis и состояние AOF](docs/screenshots/redis-aof.png)

</details>
