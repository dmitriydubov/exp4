# subscription-billing

Сервис биллинга подписок и квот потребления для корпоративных клиентов: тарифные планы, организации с кредитным балансом,
жизненный цикл подписок, смена тарифа и числа мест внутри периода, идемпотентный приём событий потребления, выставление,
зачёт кредитов, оплата и аннулирование счетов, транзакционный аудит.

Стек: Java 21, Gradle 8.14 (`./gradlew`), Spring Boot 4.0.7, Spring JDBC (`JdbcClient`), H2 (режим PostgreSQL), JUnit 6.

```bash
./gradlew test
./gradlew bootRun
```

Эксплуатационные параметры, схема таблиц и перечень событий аудита описаны в [`docs/operations.md`](docs/operations.md).

## Пакеты `com.example.billing`

| Пакет | Назначение | Разрешённые зависимости |
|---|---|---|
| `domain` | `Money`, `Plan`, `Account`, `Subscription`, `UsageRecord`, `Invoice`, `AuditEvent`, `CreditLedgerEntry`, `PlanChangeQuote`, `PlanChange`, `SubscriptionPolicy`, `InvoiceCalculator`, `ProrationCalculator` | нет |
| `application` | транзакционные сервисы, порты хранилищ, валидация входа, `BillingException` | `domain` |
| `adapter.persistence` | SQL-репозитории на `JdbcClient` поверх `schema.sql` | `application`, `domain` |
| `adapter.web` | HTTP-контроллеры, JSON-представления, маппинг ошибок | `application`, `domain` |
| `config` | сборка бинов инфраструктуры (`Clock`, `IdGenerator`, репозитории) и сервисов | `adapter`, `application`, `domain` |

## Инварианты и соглашения

- Деньги хранятся в `Money` (`NUMERIC(14, 2)`), всегда два десятичных знака, округление `HALF_EVEN`. В JSON денежные поля передаются строкой `"120.50"`; значения с числом дробных знаков больше двух отвергаются.
- Время читается только через бин `Clock` (UTC). Расчётный период подписки — полуинтервал дат `[periodStart, periodEnd)` в UTC: один календарный месяц для `MONTHLY` и один год для `ANNUAL`.
- У организации есть неотрицательный баланс `creditBalance` (по умолчанию `"0.00"`). Начисление `POST /api/accounts/{accountId}/credits` идемпотентно по `(accountId, idempotencyKey)`: `201` при первом начислении (`GRANT`), `200` (`replayed: true`) при повторе с тем же `Money` и `reason.trim()` (длина `reason` — 1..200 кодовых точек Unicode), `409 IDEMPOTENCY_CONFLICT` при расхождении, `422 ACCOUNT_SUSPENDED` для нового ключа у приостановленной организации.
- При выпуске любого нового счёта (`POST /api/subscriptions`, `close-period` в порядке `OVERAGE` → `RECURRING`, `PRORATION`) автоматически применяется `creditApplied = min(creditBalance, subtotal)`, `total = subtotal - creditApplied`; при `total == 0.00` счёт выходит сразу `PAID` (`paidAt = issuedAt`), иначе `OPEN` (`paidAt = null`). Аннулирование (`POST /api/invoices/{invoiceId}/void`) `OPEN`-счёта с `creditApplied > 0.00` возвращает списанный кредит на баланс (`INVOICE_VOID_RESTORED`).
- У активной организации (`AccountStatus.ACTIVE`) одновременно допускается не более одной неотменённой подписки (`ACTIVE` или `PAUSED`).
- Стоимость периода по тарифу составляет `seats × basePrice`, включённая квота периода — `seats × includedUnits`.
- Смена тарифа и/или числа мест внутри расчётного периода (`/plan-change/quote` без изменений БД, `/plan-change` идемпотентно по `(subscriptionId, idempotencyKey)`) сохраняет границы `[periodStart, periodEnd)`, раздельно округляет `unusedCredit` и `proratedCharge` по `HALF_EVEN`: при `netAmount > 0.00` выпускает счёт `PRORATION` (`issuedAt = effectiveInstant`, строки `PRORATION_CREDIT` и `PRORATION_CHARGE`), при `netAmount < 0.00` зачисляет `PLAN_CHANGE_CREDIT`, при `netAmount == 0.00` счёт и кредитные записи не создаёт.
- Приём потребления идемпотентен по паре `(subscriptionId, idempotencyKey)`: первая запись возвращает `201` (`replayed: false`), повтор с теми же `metric`, `units`, `recordedAt` — `200` (`replayed: true`), повтор с другими параметрами — `409 IDEMPOTENCY_CONFLICT`.
- Закрытие периода (`close-period`) доступно для `ACTIVE`-подписки при `today >= periodEnd` (UTC): период подписки сдвигается вперёд с проверкой оптимистической версии `version`, при `usedUnits > seats × includedUnits` выпускается счёт `OVERAGE`, затем счёт `RECURRING` следующего периода.
- Транзакции, изменяющие `creditBalance` или статус организации, а также оформление подписки, операции со счетами (`pay`, `void`), `close-period` и `/plan-change`, сериализуются блокировкой строки `accounts` (`SELECT ... FOR UPDATE`) в порядке `accounts → subscriptions → invoices`; переходы `pause`/`resume`/`cancel` опираются на оптимистическую версию `subscriptions.version`.
- Любой отказ возвращается в формате `{"error": "<КОД>", "detail": "<подробность>"}`: `400 VALIDATION` (`detail` — имя поля или `body`), `404 NOT_FOUND`, `409` конфликт уникальности или версии, `422` нарушение бизнес-правила.

## HTTP API

| Метод и путь | Запрос | Ответ и коды отказа |
|---|---|---|
| `POST /api/plans` | `{"code", "name", "tier", "cycle", "basePrice", "includedUnits", "overageUnitPrice"}` | `201` тариф; `409 DUPLICATE_PLAN_CODE` |
| `GET /api/plans?activeOnly=false` | — | `200` список тарифов |
| `GET /api/plans/{code}` | — | `200` тариф; `404 NOT_FOUND` |
| `POST /api/plans/{code}/deactivate` | — | `200` деактивированный тариф |
| `POST /api/accounts` | `{"externalRef", "name"}` | `201` организация (с `creditBalance`); `409 DUPLICATE_EXTERNAL_REF` |
| `GET /api/accounts/{accountId}` | — | `200` организация (с `creditBalance`); `404 NOT_FOUND` |
| `POST /api/accounts/{accountId}/suspend` | — | `200` организация (`SUSPENDED`, с `creditBalance`) |
| `POST /api/accounts/{accountId}/activate` | — | `200` организация (`ACTIVE`, с `creditBalance`) |
| `POST /api/accounts/{accountId}/credits` | `{"idempotencyKey", "amount", "reason"}` | `201` начисление `GRANT` / `200` повтор; `409 IDEMPOTENCY_CONFLICT`; `422 ACCOUNT_SUSPENDED` |
| `GET /api/accounts/{accountId}/credits` | — | `200` журнал движений баланса в порядке совершения (`seq ASC`); `404 NOT_FOUND` |
| `GET /api/accounts/{accountId}/invoices` | — | `200` счета организации (с `creditApplied`) по времени выпуска |
| `POST /api/subscriptions` | `{"accountId", "planCode", "seats", "startDate"}` | `201` `{"subscription", "initialInvoice"}`; `409 ACTIVE_SUBSCRIPTION_EXISTS`; `422 ACCOUNT_SUSPENDED`, `PLAN_INACTIVE` |
| `GET /api/subscriptions/{subscriptionId}` | — | `200` подписка |
| `POST /api/subscriptions/{subscriptionId}/pause` | — | `200` подписка; `422 SUBSCRIPTION_NOT_ACTIVE` |
| `POST /api/subscriptions/{subscriptionId}/resume` | — | `200` подписка; `422 SUBSCRIPTION_NOT_PAUSED` |
| `POST /api/subscriptions/{subscriptionId}/cancel` | — | `200` подписка; `422 SUBSCRIPTION_ALREADY_CANCELED` |
| `POST /api/subscriptions/{subscriptionId}/plan-change/quote` | `{"targetPlanCode", "targetSeats", "effectiveAt"}` | `200` расчёт пропорции без изменений БД; `404 NOT_FOUND`; `422 SUBSCRIPTION_NOT_ACTIVE`, `ACCOUNT_SUSPENDED`, `PLAN_INACTIVE`, `CYCLE_CHANGE_NOT_SUPPORTED`, `NO_EFFECTIVE_CHANGE`, `CHANGE_OUTSIDE_PERIOD`, `UNPAID_INVOICE_EXISTS`, `QUOTA_ALREADY_EXCEEDED` |
| `POST /api/subscriptions/{subscriptionId}/plan-change` | `{"idempotencyKey", "targetPlanCode", "targetSeats", "effectiveAt"}` | `201` новая смена / `200` повтор; `409 IDEMPOTENCY_CONFLICT`, `CONCURRENT_MODIFICATION`; `422 SUBSCRIPTION_NOT_ACTIVE`, `ACCOUNT_SUSPENDED`, `PLAN_INACTIVE`, `CYCLE_CHANGE_NOT_SUPPORTED`, `NO_EFFECTIVE_CHANGE`, `CHANGE_OUTSIDE_PERIOD`, `UNPAID_INVOICE_EXISTS`, `QUOTA_ALREADY_EXCEEDED` |
| `GET /api/subscriptions/{subscriptionId}/plan-changes` | — | `200` история смен подписки в порядке применения (`seq ASC`); `404 NOT_FOUND` |
| `POST /api/subscriptions/{subscriptionId}/close-period` | — | `200` `{"subscription", "renewalInvoice", "overageInvoice"}`; `422 SUBSCRIPTION_NOT_ACTIVE`, `PERIOD_NOT_ENDED` |
| `POST /api/subscriptions/{subscriptionId}/usage` | `{"idempotencyKey", "metric", "units", "recordedAt"}` | `201` новая запись / `200` повтор; `409 IDEMPOTENCY_CONFLICT`; `422 SUBSCRIPTION_NOT_ACTIVE`, `USAGE_OUTSIDE_PERIOD` |
| `GET /api/subscriptions/{subscriptionId}/usage` | — | `200` записи потребления подписки |
| `GET /api/subscriptions/{subscriptionId}/quota` | — | `200` снимок квоты текущего периода |
| `GET /api/invoices/{invoiceId}` | — | `200` счёт со строками и `creditApplied` |
| `POST /api/invoices/{invoiceId}/pay` | — | `200` оплаченный счёт (`PAID`); `422 INVOICE_NOT_OPEN` |
| `POST /api/invoices/{invoiceId}/void` | — | `200` аннулированный счёт (`VOID`) с возвратом `creditApplied`; `422 INVOICE_NOT_OPEN` |
| `GET /api/audit-events?entityType=…&entityId=…` | — | `200` события аудита сущности в порядке записи |
