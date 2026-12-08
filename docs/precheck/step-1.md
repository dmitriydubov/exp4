# Журнал приёмки пред-проверки Шага 1 (`subscription-billing`)

- **Ревизия пред-проверки (`HEAD` `main`):** `b9a244525e1ae9a7e2257627d45d5fbcc47774b9`
- **Класс риска шага:** `высокий` (денежный баланс и расчёты `HALF_EVEN`, 12-шаговые правила выбора и идемпотентность, транзакции и конкурентные списания/смены тарифа, изменение реляционной схемы `schema.sql` — `gauntlet/subagents.md`, п. 2.6).
- **Модель и среда координатора:** Gemini 4 Carbon (`High`), удалённый контур Antigravity Jetski (`jetski_remote_agents_3p_devbox`), `subagents.route=own`, `subagents.turbo=off`.
- **Чистота базовой копии до начала проверок:** снимок дерева `009ce952d2b3e963a2cae93c6fd9eb8ac99098c8`, `git status --porcelain` пуст.

## 1. Вызовы сабагентов адаптера (`invoke_subagent`) и диагностика среды

Все четыре агента карточек из `.agents/agents/precheck-*/agent.md` были вызваны штатно через `invoke_subagent` (`Workspace: "inherit"`, без параметра `Model`):

| Карточка | `TypeName` | `conversationId` | Итог рантайма |
|---|---|---|---|
| `4.1a` (карта кода, 4.7, 4.8) | `precheck-mapper` | `18bfbe8a42eba751ab80fc013b12a9d9` | Отказ старта executor: `no tool converter registered for read_file` |
| `4.1b` (4.9, 4.10, 4.11) | `precheck-mapper` | `bae821ff510982667b75b970e2a32c54` | Отказ старта executor: `no tool converter registered for read_file` |
| `4.2` (фреймворк и БД) | `precheck-framework` | `d91cb1a9336a2a9afead01b9971f6884` | Отказ старта executor: `no tool converter registered for read_file` |
| `4.3` (критик и 4.12) | `precheck-critic` | `bf24454315f4eae5b7ccffe7cd0edce1` | Отказ старта executor: `no tool converter registered for read_file` |
| `4.4` (опровергатель) | `precheck-refuter` | `7f8720195a3779cbae6cc6714d938fd3` | Отказ старта executor: `no tool converter registered for read_file` |

Причина: шаблоны `.agents/agents/precheck-*/agent.md` используют имена инструментов `agy 1.5.22` CLI (`read_file`, `search_web`), тогда как в удалённом веб-рантайме Jetski инструмент чтения зарегистрирован как `view_file`, а бинарник `agy` CLI в этой VM отсутствует (`command -v agy` → `NO_AGY_CLI`). В соответствии с правилом 1 и разделом 2 `GEMINI.md` файлы `.agents/` не редактировались, запрещённые обходы (`self`, `research`, `define_subagent`) не применялись. По пп. 2.1 и 2.7 `gauntlet/subagents.md` проверка всех несущих утверждений и механическая верификация отчётов выполнены самим координатором, а отсутствие изолированного контекста опровергателя вынесено в `Не проверено (нет доступа)` и в список решений владельца.

## 2. Проверка реестра документации (`docs_registry.py`)

До карточки `4.2`:
- `docs_registry.py --verify docs/verified-docs.md --gauntlet-info /tmp/gauntlet-info.txt --dependencies /tmp/gradle-deps.txt` → `docs_registry: 3/3 VALID (stale=0, invalid=0)` (код `0`).
- Запросы `--query` по новым темам (`rollbackOn`, `FOR UPDATE`, `DuplicateKeyException`, `jackson`) → `0 valid match(es)` по каждому (код `0`).

После пополнения `docs/verified-docs.md` пятью доказанными фактами карточки `4.2`:
- `docs_registry.py --verify docs/verified-docs.md --gauntlet-info /tmp/gauntlet-info.txt --dependencies /tmp/gradle-deps.txt` → `docs_registry: 8/8 VALID (stale=0, invalid=0)` (код `0`).

## 3. Механическая приёмка отчётов (`report_check.py --run`) и контрольные пункты

Все пять отчётов прошли `python3 -B gauntlet/tools/report_check.py --run` на чистом дереве ревизии `b9a244525e1ae9a7e2257627d45d5fbcc47774b9` с кодом выхода `0` (один возврат по форме на черновике `4.2`: исправлен синтаксис стрелки `→` в строке `опровергло бы:`):

| Отчёт | Код `report_check.py --run` | Цитаты | Команды | Контрольный пункт и ответ |
|---|---|---|---|---|
| `4.1a-code-map.report.md` | `0` (`ошибок 0`) | `10/10` | `11/11` | `toAccountView`: 4 (`AccountController:3`, `ViewMapper:1`); `toInvoiceView`: 8 (`AccountController:1`, `BillingViewMapper:4`, `InvoiceController:3`); `wc -l`: `SubscriptionService=144`, `InvoiceService=134`, `ApiViews=149` — совпало |
| `4.1b-schema-deps-fixtures.report.md` | `0` (`ошибок 0`) | `10/10` | `6/6` | `spring.sql.init.mode=always` (`application.properties:8`), `DELETE FROM` в `AcceptanceStateHook.java`: `7`, `BillingTestFixture.now = 2027-03-10T12:00:00Z` — совпало |
| `4.2-framework-db.report.md` | `0` (`ошибок 0`, после 1 правки формы) | `8/8` | `1/1` (+9 первоисточников `*-sources.jar` и `javap`) | Разрешённая версия `tools.jackson.core:jackson-databind` = `3.1.4` (`prefer 3.2.1 -> 3.1.4`) — совпало |
| `4.3-design-critic.report.md` | `0` (`ошибок 0`) | `14/14` | `0/0` | `ApiExceptionHandler.handleUnreadable` (`detail: "body"`), `ScalarValidator.requireSeats` (`1..10_000`) — совпало |
| `4.4-refuter-verification.report.md` | `0` (`ошибок 0`, покрытие `3 из 4`) | `5/5` | `5/5` | Живой прогон `PrecheckRefuterLiveProbeTest` в отдельном клоне `/tmp/repro-clone` (`BUILD SUCCESSFUL in 13s`) + широкий поиск SQL/аннотаций — совпало |

## 4. Перепроверка утверждений об отсутствии и проверка другой дорогой

- **Отсутствие иных точек записи в `invoices`:** `git grep -n invoices src/main/java/com/example/billing/adapter/persistence/` → только `JdbcInvoiceRepository.java` (строки `20, 26, 57, 76`); `git grep -n "::insert" src/` и `git grep -n "::updateStatus" src/` → 0 совпадений.
- **Отсутствие кэшей, фоновых пулов и ручных транзакций:** `git grep -i -c EnableCaching src/`, `EnableAsync`, `EnableScheduling`, `@Cacheable`, `@Async`, `@Scheduled`, `TransactionTemplate`, `PlatformTransactionManager` → 0 совпадений (код `1`).
- **Отсутствие Liquibase/Flyway и секретов/ПДн:** `git grep -c liquibase`, `flyway`, `secret`, `token`, `Bearer` по `src/` и `build.gradle` → 0 совпадений (код `1`).
- **Живой эксперимент другой дорогой (`/tmp/repro-clone`, удалён после прогона):** 12 параллельных потоков с `SELECT ... FOR UPDATE` на H2 `2.4.240` (`MODE=PostgreSQL`) списали из баланса `50.00` ровно `50.00` без отрицательного остатка и без `CONCURRENT_UPDATE_1` / `LOCK_TIMEOUT_1`; `BillingException` откатил транзакцию; локальный `catch (DuplicateKeyException)` внутри транзакции дочитал победителя и закоммитил транзакцию; `JsonMapper` (`3.1.4`) вернул `null` на пустом/`null` `Integer` и выбросил `JacksonException` на строке `"abc"`.

## 5. Остаток «Не проверено»

- Изолированный запуск карточек `4.4a–4.4c` в отдельном контексте сабагента `precheck-refuter` — `нет доступа` в удалённом контуре Jetski (`no tool converter registered for read_file`, нет `agy` CLI). Готовые карточки `docs/precheck/step-1/4.4{a,b,c}-*.task.md` сохранены без доказательств координатора.
