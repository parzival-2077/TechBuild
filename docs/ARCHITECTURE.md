# Архитектура и модель данных

Клиент Compose Web выполняется в браузере как WASM. Nginx выдаёт статические файлы и направляет `/api` в Ktor. PostgreSQL находится в закрытой сети Compose. Сервер использует Kotlin Serialization, Exposed DSL, HikariCP и Flyway. Рабочая БД обязательна; запасного хранилища в памяти нет. JWT содержит ID и версию токена, роль и активность читаются из БД. BCrypt хранит только хеш пароля, cost 12.

```mermaid
flowchart TD
    Browser["Браузер: Compose WASM"] --> Nginx["Nginx: файлы и /api"]
    Nginx --> Ktor["Ktor: авторизация и REST"]
    Ktor --> Logic["Совместимость, заказы, PDF"]
    Logic --> ORM["Exposed и HikariCP"]
    ORM --> DB["PostgreSQL"]
    Flyway["Flyway: миграции"] --> DB
```

## Таблицы

| Таблица | Назначение и основные связи |
| --- | --- |
| users | email UNIQUE, name, password_hash, role, active, token_version |
| categories | Стабильный строковый ID, название |
| products | FK category, цена в копейках, остаток, изображение, описание, JSONB specs, active, source_id UNIQUE |
| builds | FK user_id, название |
| build_items | FK build_id ON DELETE CASCADE, FK product_id, составной PK |
| cart_items | FK user_id и product_id, quantity 1..99, составной PK |
| orders | FK user_id, контакты, статус, сумма, дата UTC, request_id; UNIQUE(user_id,request_id) |
| order_items | FK order_id, FK product_id; снимок названия, цены и количества |
| templates | Название, назначение, описание, published |
| template_items | FK template_id ON DELETE CASCADE, FK product_id, составной PK |
| compatibility_rules | Категории FK, поля, оператор, активность |
| audit_log | FK actor_id, действие, цель, время |

```mermaid
erDiagram
    users ||--o{ builds : owns
    users ||--o{ orders : places
    users ||--o{ cart_items : holds
    builds ||--o{ build_items : contains
    products ||--o{ build_items : selected
    orders ||--|{ order_items : contains
    products ||--o{ order_items : references
    products ||--o{ cart_items : added
    categories ||--o{ products : classifies
    templates ||--o{ template_items : contains
    products ||--o{ template_items : selected
```

## Характеристики

Ниже показана форма данных, а не загружаемый товар или складской остаток:

```json
{
  "socket": "AM5",
  "chipset": "B650",
  "cpu_families": ["Raphael"],
  "memory_type": "DDR5",
  "form_factor": "ATX",
  "max_memory_gb": 128,
  "memory_slots": 4,
  "m2_slots": 2,
  "m2_formats": ["2280"],
  "sata_ports": 4,
  "source_url": "https://manufacturer.example/specification"
}
```

CPU: socket, family, power_w. GPU: power_w, length_mm, recommended_psu_w. RAM: memory_type, capacity_gb, modules. БП: power_w. Корпус: motherboard_formats (массив), max_gpu_mm, max_cooler_mm. Кулер: sockets (массив), height_mm, tdp_w. Накопитель: interface (NVMe/SATA), m2_format для NVMe. Плата: поля примера выше. Числа могут быть JSON-числами или числовыми строками; значения с единицами измерения в нормализованных числовых полях не принимаются.

Original хранит исходные названия/значения из файла. Импорт нормализует только явно доступные параметры. Не выводит совместимость по названию товара. При нулевом числе портов информация не считается подтверждённой; проверка предупреждает о недостатке данных.

## Транзакции и конкурентность

Изменение корзины и оформление блокируют строку пользователя. Оформление дополнительно блокирует товары в порядке ID, проверяет наличие, записывает заголовок и позиции, уменьшает остатки и очищает корзину внутри одной транзакции. Повтор с тем же request_id возвращает существующий заказ.

Отмена блокирует заказ, проверяет допустимый переход и возвращает остатки товаров в порядке ID. Повторная отмена не выполняет увеличение остатков. Архивирование не разрушает внешние ключи. Сохранённые сборки используют актуальные цены; заказы используют снимки.

Все обращения к БД происходят через Exposed. JDBC-операции выполняются на Dispatchers.IO, а хеширование пароля — Dispatchers.Default. Hikari ограничивает количество соединений. HTTP-нагрузку и время первоначальной загрузки необходимо измерить в целевой среде.

Ограничения: на один слот конфигуратора выбирается один товар. Алгоритм не рассчитывает потребление конкретных задач, переходные пики БП, разводку кабелей, точную ревизию BIOS или размеры жидкостного радиатора. Проверяются параметры, заданные ТЗ и фактически присутствующие в каталоге; отсутствие сведений отображается пользователю.
