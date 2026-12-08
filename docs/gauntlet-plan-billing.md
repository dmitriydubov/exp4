# План серии `subscription-billing` (ревизия 3)

Активный план координатора (удерживается ≤ 40 КБ). Архив закрытых шагов — `docs/gauntlet-archive-billing.md`,
настройка среды — `docs/gauntlet-setup-exp4.md`, реестр проверенных фактов документации — `docs/verified-docs.md`
(`8/8 VALID`), журнал и отчёты пред-проверки Шага 1 — `docs/precheck/step-1.md` и `docs/precheck/step-1/`.

## Настройки серии и решения владельца

- Репозиторий: `dmitriydubov/exp4`, основная ветка `main`, одна корневая сборка (`module=` пуст).
- Контур выполнения (обновлено решением владельца): локальная VM `agy-gauntlet` упразднена; координатор (Gemini 4 Carbon, `High`) и сессии шагов (Gemini 4 Neon, `XHigh`) выполняются в облачном веб-контуре Antigravity (`remote devbox`), без многоагентных воркфлоу поверх gauntlet.
- Защита и адаптер: `GAUNTLET_GUARD` не задан (`guard: on` по умолчанию); `agy_hooks.py verify` на `b9a244525e1ae9a7e2257627d45d5fbcc47774b9` → код `0` (`selftest: PASSED`, `verify: PASSED`). В облачном веб-контуре Antigravity `.agents/hooks.json` не вызывается рантаймом автоматически (`agy-session-status.txt` отсутствует), поэтому сессии работают по разделу 3 `GEMINI.md` с обязательным ручным запуском `stop_gate.py --run-logged` на переднем плане и проверкой в GitHub Actions CI (`gauntlet` и `gauntlet kit unchanged`).
- Маршрут сабагентов и утверждение спеки: `subagents.route=own`, `subagents.turbo=off` (`Турбо: off`), `spec.approval=chat`.
- Внешний независимый ревьюер на PR: **Astra** (подтверждено владельцем для Шага 1 класса риска `высокий`; подпись ответов — `Ответ Antigravity (Gemini 4 Neon, XHigh) на комментарий Astra`).
- Пред-проверка Шага 1: владелец принял выполненную координатором двухпутевую проверку несущих утверждений (код + `*-sources.jar` + живой 12-поточный тест на H2 + `report_check.py --run` = `0`) без отдельного прогона карточек `4.4a–4.4c`.
- Контрольный прогон базы до серии на `HEAD` `main` (`b9a244525e1ae9a7e2257627d45d5fbcc47774b9`, копия `../verify`): `stop_gate.py --run-logged gauntlet --timeout 0` со `scope=all` — зелёный (`BUILD SUCCESSFUL in 2m 12s`; пройдены все задачи `:integrityCheck` .. `:gauntlet`, PIT `211/211 KILLED`, Gherkin `26/26 killed, 4/4 controls`). При `HTTP 429` от `repo1.maven.org` на общем IP пула devbox используется зеркало `https://maven-central.storage-download.googleapis.com/maven2/` через временный `/tmp/gcs-mirror.gradle` в `GAUNTLET_GRADLE_ARGS`.

## Подтверждённые дефекты базы

На ревизии `b9a244525e1ae9a7e2257627d45d5fbcc47774b9` дефектов кода сервиса не обнаружено.
Особенность адаптера для облачного веб-контура Antigravity: в `.agents/agents/*/agent.md` указаны имена инструментов `agy 1.5.22` CLI (`read_file`, `edit_file`, `write_file`, `search_web`, `read_url_content`), тогда как облачный рантайм регистрирует `view_file`, `replace_file_content`, `write_to_file`, `run_command`, `manage_task` (все 5 уже входят в `TOOL_TABLE` `agy_hooks.py`). До старта сессии Шага 1 владельцу необходимо обновить список `tools:` в `main` своим коммитом, чтобы `invoke_subagent` конструировал `specifier`, `hardener`, `reviewer` и `review-repro`.

## Открытые шаги

### Шаг 1. Кредитный баланс организации и смена тарифного плана / числа мест внутри расчётного периода
- **Статус:** пред-проверка принята владельцем; готов к запуску сессии исполнителя Gemini 4 Neon (`XHigh`) в облачном веб-контуре Antigravity в ветке `feat/step-1-credits-and-plan-change` (после коммита владельца с именами `tools:` в `.agents/agents/*/agent.md`).
- **Класс риска:** `высокий` — денежные операции и раздельное округление `HALF_EVEN`, 12-шаговое правило выбора и идемпотентность с опциональным `effectiveAt`, транзакционная атомарность и конкурентные списания `creditBalance` / смены версии подписки, расширение `schema.sql` (`gauntlet/subagents.md`, п. 2.6).
- **Оценка Jira:** `14 ч` (`docs/precheck/step-1/jira-step-1.md`, `prose_check.py` — `OK`).
- **Внешний ревьюер PR:** `Astra`.
- **Учёт пред-проверки:** маршрут `own`; карточек подготовлено `7`; вызовов `invoke_subagent` — `5` (отказ веб-рантайма на `read_file`); по п. 2.7 приняты через `report_check.py --run` (код `0`) `5` отчётов (возвратов по форме — `1`, непринятых — `0`); `docs/verified-docs.md` — `8/8 VALID`.

#### Принятые утверждения пред-проверки Шага 1
1. Все вставки и смены статуса счетов в `src/main` проходят через `SubscriptionService.create` и `InvoiceService` (`closePeriod` — сначала `OVERAGE`, затем `RECURRING`; `pay`; `voidInvoice`), а HTTP-маппинг централизован в `ViewMapper.toAccountView` и `BillingViewMapper.toInvoiceView`; фоновых `@Async`/`@Scheduled`/`@Cacheable` нет — **доказано** (`4.1a`, `4.4`, `symbol_map.py`, `git grep`).
2. `SubscriptionService` (10 методов, 144 строки) и `InvoiceService` (9 методов, 134 строки) близки к порогу PMD `TooManyMethods = 12` (`checkstyle.xml`: метод ≤ 25 строк, ≤ 4 параметров, `OuterTypeNumber = 1`); логику кредитов и смены тарифа необходимо вынести в отдельные классы (`CreditService`, `PlanChangeService`, `ProrationCalculator`, отдельные DTO-представления с пустым телом `record {}`) — **доказано** (`4.1a`).
3. Сборка разрешает Spring Boot `4.0.7`, Spring Framework (`spring-tx`, `spring-jdbc`, `spring-web`, `spring-webmvc`) `7.0.8`, H2 `2.4.240`, Jackson `tools.jackson.core:jackson-databind:3.1.4` и JUnit Jupiter `6.0.3`; новые зависимости не нужны; схема применяется из `schema.sql` (`spring.sql.init.mode=always`), новые дочерние таблицы должны очищаться в `AcceptanceStateHook.cleanDatabase` до родительских — **доказано** (`4.1b`).
4. В `spring-tx:7.0.8` `@Transactional` по умолчанию откатывает транзакцию на любом `RuntimeException` и `Error` (`BillingException`, `DataAccessException`); в `spring-jdbc:7.0.8` SQLState `23505` в H2 переводится в `DuplicateKeyException`, и его локальный перехват не ставит `rollbackOnly` на JDBC-транзакцию — **доказано** (`4.2`, `4.4`, `*-sources.jar`, живой прогон в `/tmp/repro-clone`).
5. В `h2:2.4.240` (`MODE=PostgreSQL`) `SELECT ... FOR UPDATE` захватывает блокировку строки (`INITIAL_LOCK_TIMEOUT = 2000` мс) и перечитывает актуальную закоммиченную строку `lockedRow`; единый порядок захвата, начинающийся с `SELECT ... FROM accounts WHERE id = :accountId FOR UPDATE`, сериализует параллельные операции над балансом, статусом и подпиской организации без дедлоков и ухода баланса в минус — **доказано** (`4.2`, `4.3`, `4.4`, живой 12-поточный тест на H2).
6. В `jackson-databind:3.1.4` по умолчанию включён `FAIL_ON_NULL_FOR_PRIMITIVES(true)` и выключен `FAIL_ON_MISSING_CREATOR_PROPERTIES(false)`: поле `targetSeats` в DTO запросов обязано иметь тип `Integer` (не `int`), чтобы `null`/пропуск возвращал `400 VALIDATION` с `detail: "targetSeats"`, тогда как нечисловой JSON-тип переводится `AbstractJacksonHttpMessageConverter` и `ApiExceptionHandler` в `400 VALIDATION` с `detail: "body"` — **доказано** (`4.2`, `4.3`, `4.4`).
7. Для детерминированного порядка `GET /credits` и `GET /plan-changes` при совпадающем `Instant` и случайных `UUID` обе новые таблицы требуют колонку `seq BIGINT GENERATED BY DEFAULT AS IDENTITY UNIQUE` (`ORDER BY seq ASC`); `effectiveAt` до сверки идемпотентности `/plan-change` должен храниться как `Optional<Instant>`; сумма `PRORATION_CREDIT` вычисляется через `Money.ZERO.subtract(unusedCredit)`, а `issuedAt` счёта `PRORATION` равен эффективному `effectiveAt` (`paidAt = issuedAt = effectiveAt` при `amountDue == 0.00`) — **доказано** (`4.3`, `4.4`).
8. Изолированный контекст `precheck-refuter` — **не проверено** (`нет доступа` в облачном веб-рантайме до замены `read_file` на `view_file`; риск принят владельцем на основании двухпутевой проверки координатора и обязательного многопоточного интеграционного теста в Шаге 1).

## Нужно решение человека

1. **Мерж подготовительного админ-PR (`chore/antigravity-cloud-prep-step-1`) в `main` до открытия сессии Шага 1:** PR обновляет список `tools:` в `.agents/agents/*/agent.md` и `gauntlet/adapters/antigravity/project/.agents/agents/*/agent.md` под облачный веб-контур Antigravity (`agy_hooks.py verify` → `PASSED`), подключает зеркало Google Maven Central в `settings.gradle`/`build.gradle` и фиксирует материалы пред-проверки Шага 1 (`docs/`). Чек `gauntlet kit unchanged` на этом PR красный намеренно — после зелёного чека `gauntlet` смержите PR и открывайте новую беседу Шага 1 с готовым промптом `docs/precheck/step-1/executor-prompt-step-1.md`.

## Ход выполнения

- Установка набора `gauntlet` 4.21.0 и первичное сканирование базы завершены.
- `2026-12-08`: выполнен контрольный прогон `gauntlet (scope=all)` на `b9a244525e1ae9a7e2257627d45d5fbcc47774b9` (`BUILD SUCCESSFUL`), проведена и принята владельцем пред-проверка Шага 1, назначен внешний ревьюер `Astra`, в админ-режиме (`GAUNTLET_GUARD=off`) подготовлена ветка `chore/antigravity-cloud-prep-step-1` под облачный веб-контур Antigravity.
