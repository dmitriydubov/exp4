# Инструкция по настройке `exp4` (`subscription-billing`)

## 1. Среда: VM `agy-gauntlet`, Antigravity CLI

- Координатор — контур `agy-coord`: `agy-vm coord exp4`, Gemini 4 Carbon (`High`). Сессии шагов — контур `agy-exec`:
  `agy-vm step exp4 <id> <ветка> xhigh`, Gemini 4 Neon (`XHigh`). В окне сессии `Agent Mode` — `auto`.
- Контейнеры для базовой сборки не требуются: реляционное хранилище работает на встроенной H2 в режиме PostgreSQL
  (`spring.datasource.url` в `src/main/resources/application.properties`), поэтому `./gradlew gauntlet` проходит в VM
  без запуска `dockerd`.

## 2. Проверка установки на старте сессии

- Хуки адаптера: `agy-vm` проверяет их при открытии сессии (`agy_hooks.py verify` — PASSED, `/hooks`).
- Быстрый гейт: `python3 -B "$(git rev-parse --show-toplevel)/gauntlet/hooks/stop_gate.py" --run-logged gauntletFast`.
- Полный контрольный прогон базы: `./gradlew gauntlet -Pgauntlet.scope=all`.

## 3. Состояние базы (`scan`)

- Сборка: одна корневая сборка Gradle 8.14.3, Java 21, Spring Boot 4.0.7, JUnit 6.0.3, Cucumber 8.0.1.
- Пакеты `com.example.billing`: `domain`, `application`, `adapter.persistence`, `adapter.web`, `config`.
- Нарушений лимитов размера, антипаттернов, архитектуры, CRAP, дублей, мутаций PIT и Gherkin на базовой ревизии нет:
  предварительные шаги гигиены и рефакторинга не требуются, серия готова к поведенческим задачам.

## 4. Известные особенности проекта

- Окончания строк зафиксированы в `.gitattributes` (`LF`).
- В `domain` и `adapter.web` все `record` несут пустое тело `{}`, а вычисления вынесены в `final`-классы, чтобы
  переопределение байткода PIT (`redefineClasses`) не порождало `RUN_ERROR`.
- Приёмка (`src/acceptanceTest/`) очищает таблицы H2 в `@Before` (`AcceptanceStateHook`), поэтому последовательные
  сценарии в одном JVM (`gherkinMutantsRun`) изолированы.
- Эксплуатационные таблицы (`README.md`, `docs/operations.md`) проверяются `python3 gauntlet/tools/prose_check.py`:
  в них не должно быть упоминаний `gauntlet`, ролей, веток, PR и других следов вне рабочего контура. Файлы координатора
  (`docs/gauntlet-*`, `docs/verified-docs.md`, `docs/precheck/**`) сессия шага не редактирует.
