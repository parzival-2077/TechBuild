# REST API

Базовый путь `/api`. Тела и ответы — JSON, кроме PDF. В защищённых запросах: `Authorization: Bearer <JWT>`. Денежные значения — целые копейки. ID товаров/пользователей/сборок/заказов — числа. Все форматы DTO находятся в `shared/.../Models.kt`.

Ошибка: `{"message":"Понятное описание"}`. Основные статусы: 400 неверные данные, 401 отсутствующий/недействительный JWT, 403 недостаточные права, 404 нет доступной записи, 409 конфликт/недостаточный остаток, 429 ограничение попыток, 500 сбой сервиса. Создание пользователя, товара, сборки и заказа возвращает 201; остальные успешные операции — 200.

## Публичные запросы

| Метод | Путь | Тело или параметры | Ответ |
| --- | --- | --- | --- |
| GET | /health | — | `{status:"ok"}`, только при доступной БД |
| POST | /auth/register | email, password, name | Session: token, user |
| POST | /auth/login | email, password | Session |
| GET | /categories | — | Category[] |
| GET | /products | search, category, brand, min, max, stock, sort, spec, page, size | ProductPage |
| GET | /products/{id} | — | Активный Product |
| POST | /configurator/check | `{productIds:[1,2]}` | Validation |
| GET | /templates | — | Проверенные опубликованные Template[] |
| POST | /recommendations | `{budget:10000000,purpose:"gaming"}` | RecommendationResult |

Сортировка: name, price_asc, price_desc. Диапазон цены — в копейках. size по умолчанию 24, максимум 100; page начинается с 1. `stock=true` включает наличие. spec выполняет регистронезависимый поиск текста в JSONB, не DSL-запрос. Для полного административного каталога `admin=true`: сервер отдельно проверяет действительность токена и текущую роль; публичный флаг сам по себе прав не даёт.

Product: id, category, name, brand, description, price, stock, image, specs, active, sourceId. ProductPage: items, total, page, pages.

Validation: errors[], warnings[], total, watts?, recommendedWatts?, complete. Совместимость считается подтверждённой, если complete=true, errors и warnings пусты. Computed-свойство compatible клиент вычисляет из этих полей.

Назначения рекомендаций и шаблонов: gaming, work, editing, server. Рекомендация возвращает products[], validation? и message. Учитываются активные товары с положительной ценой и остатком; поиск ограничен числом кандидатов/узлов, не гарантирует глобальный оптимум.

## Авторизованный покупатель

| Метод | Путь | Вход | Ответ |
| --- | --- | --- | --- |
| GET | /me | — | User |
| PUT | /me | email, name, password? | Session с новым токеном |
| POST | /auth/logout | — | Health; отзыв всех JWT пользователя |
| GET | /builds | — | Собственные Build[] |
| POST | /builds | name, productIds[] | Build |
| PUT | /builds/{id} | name, productIds[] | Собственный Build |
| DELETE | /builds/{id} | — | Health |
| GET | /builds/{id}/pdf | — | application/pdf, attachment |
| GET | /cart | — | CartItem[] |
| PUT | /cart | productId, quantity | CartItem[]; quantity=0 удаляет |
| POST | /cart/build | productIds[] | CartItem[]; атомарное добавление комплекта |
| POST | /orders | recipient, phone, address, note, requestId | Order |
| GET | /orders | page, 50 записей | Собственные Order[] |
| POST | /orders/{id}/cancel | — | Собственный Order |

Поля role и active в PUT /me игнорируются: покупатель не может назначить себе права. Чужая сборка и отмена чужого заказа возвращают 404.

Пример оформления:

```json
{
  "recipient": "Иван Иванов",
  "phone": "+79000000000",
  "address": "Город, улица, дом",
  "note": "Позвонить перед передачей",
  "requestId": "a7d9dbaf-05df-441c-a315-e06b218c1029"
}
```

При повторе того же requestId в пределах пользователя возвращается существующий заказ. Новый requestId означает отдельную попытку оформления. Тело заказа содержит total, createdAt UTC, status, контакты, userId и items[]. В позиции фиксируются productId, name, price и quantity.

## Администратор

Каждый запрос заново проверяет текущую роль и активность в БД.

| Метод | Путь | Тело / параметры |
| --- | --- | --- |
| POST | /admin/products | Product без обязательного id |
| PUT | /admin/products/{id} | Полный Product |
| DELETE | /admin/products/{id} | Архивирование |
| POST | /admin/import | Исходный JSON-массив каталога, до 8 МБ |
| GET | /admin/users | page, 50 записей |
| PUT | /admin/users/{id} | email, name, role, active |
| GET | /admin/orders | page, 50 записей |
| PUT | /admin/orders/{id} | `{status:"processing"}` |
| GET | /admin/templates | — |
| POST | /admin/templates | TemplateInput |
| PUT | /admin/templates/{id} | TemplateInput |
| DELETE | /admin/templates/{id} | — |
| GET | /admin/rules | — |
| POST | /admin/rules | Rule |
| PUT | /admin/rules/{id} | Rule |
| DELETE | /admin/rules/{id} | — |
| POST | /admin/categories | `{id:"monitor",name:"Мониторы"}` |
| PUT | /admin/categories/{id} | Category; код в URL не изменяется |
| DELETE | /admin/categories/{id} | Только пустая дополнительная категория |

TemplateInput: name, purpose, description, productIds, published. Rule: id?, name, leftCategory, leftKey, rightCategory, rightKey, operator, enabled. Операторы: equal, contains, gte, lte.

Импорт возвращает inserted, updated, warnings. Пустые id/названия пропускаются с предупреждением. Дублирующиеся source id и некорректные цены отклоняют весь импорт. Остатки из исходного формата не назначаются автоматически.

Число попыток регистрации и входа ограничено 12 в минуту на адрес. За прокси поддерживается X-Real-IP, который доверенный nginx должен перезаписывать; API не следует публиковать напрямую вместе с доверием этому заголовку.

## Подбор компонентов

`POST /api/configurator/options` — публичный подбор с серверной проверкой совместимости до пагинации. Тело: category, selectedIds, search, page, size, inStock, compatibleOnly (по умолчанию true), includeUnknown (по умолчанию false). Ответ: items с product/errors/warnings, total/page/pages, hiddenConflicts/hiddenUnknown. Замена не сравнивается с прежним компонентом того же слота; унаследованный конфликт других слотов не скрывает подходящие кандидаты.

`Validation.conflictCategories` содержит категории для подсветки ошибок. `GET /api/products?admin=true&missingPrice=true` требует действительный JWT администратора и возвращает товары с нулевой ценой; фильтр применяется до пагинации.

## Согласие при регистрации

POST /api/auth/register дополнительно требует personalDataConsent=true, consentVersion="2026-12-17.1", privacyVersion="2026-12-17.1". Отсутствие явного согласия либо устаревшие версии дают 400 до создания пользователя. POST /api/auth/login этих полей не требует. Документы — в shared Legal.kt. V4 сохраняет снимки документов и серверное время принятия в personal_data_consents в транзакции регистрации.

## Сессии и защита запросов (2026.12.17.1)

Все POST, PUT, PATCH, DELETE требуют `X-TechBuild-CSRF: 1`. При наличии Origin он должен в точности совпадать с PUBLIC_ORIGIN, по умолчанию https://localhost:8443. Cross-site Fetch Metadata отклоняется. CORS для сторонних сайтов не включён.

Регистрация, вход и PUT /me возвращают Session и устанавливают `__Secure-techbuild_refresh`: HttpOnly, Secure, SameSite=Strict, Path=/api/auth, срок до 30 дней. Access JWT действует 15 минут. GET-запросы к данным по-прежнему проверяют Bearer JWT, а не cookie.

| Метод | Путь | Поведение |
| --- | --- | --- |
| POST | /auth/refresh | Использует refresh cookie, возвращает Session и заменяет cookie. Старый refresh становится использованным. Повторное предъявление отзывает все сеансы аккаунта и возвращает 401. |
| POST | /auth/logout | Требует JWT, отзывает все access/refresh сеансы аккаунта и очищает cookie. |
| PUT | /me | UserEdit: currentPassword дополнительно обязателен при смене email или password. При этих изменениях прежние сеансы отзываются. |
| DELETE | /me | Требует JWT и DeleteAccount: password и confirmation="УДАЛИТЬ". Удаляет профиль, согласия, корзину, сборки и сессии, стирает контакты в заказах. |
| GET | /admin/audit?page=1 | Только администратор. До 100 AuditEvent на страницу: id, actorId?, action, target, createdAt. |

При удалении новые заказы и заказы в обработке отменяются с возвратом остатка, отправленные и завершённые сохраняют статус. Заказы и их позиции сохраняются без связи с пользователем и без контактов. Самоудаление администратора возвращает 409: сначала другой администратор должен сменить его роль на покупателя. Обработка удаления транзакционная; неверный пароль или подтверждение не изменяют данные.

Лимит refresh — 120 в минуту на адрес при наличии cookie; вход/регистрация — 12 в минуту. Ответы API отправляются с Cache-Control: no-store. Журнал не содержит пароли, JWT, refresh-токены, email и адреса доставки.
