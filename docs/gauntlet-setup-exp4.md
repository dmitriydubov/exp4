# Инструкция по настройке `exp4` (`subscription-billing`)

## 1. Среда: облачный веб-контур Google Antigravity (`remote devbox`)

- Координатор — отдельная облачная сессия Antigravity на модели Gemini 4 Carbon (`High`). Сессии шагов — отдельные облачные сессии Antigravity на модели Gemini 4 Neon (`XHigh`), по одной сессии и одной ветке от `origin/main` на каждый шаг серии.
- В `.agents/agents/*/agent.md` (и зеркально в `gauntlet/adapters/antigravity/project/.agents/agents/*/agent.md`) объявлены инструменты облачного рантайма Antigravity (`view_file`, `run_command`, `manage_task`, а для `specifier` и `hardener` также `replace_file_content` и `write_to_file`), входящие в `TOOL_TABLE` `agy_hooks.py` (`agy_hooks.py verify` → `PASSED`).
- В `settings.gradle` и `build.gradle` перед `gradlePluginPortal()` и `mavenCentral()` подключено официальное зеркало Google Maven Central (`https://maven-central.storage-download.googleapis.com/maven2/`), чтобы общий пул IP облачных VM не упирался в лимит `HTTP 429` на `repo1.maven.org`.
- Контейнеры для базовой сборки не требуются: реляционное хранилище работает на встроенной H2 в режиме PostgreSQL (`spring.datasource.url` в `src/main/resources/application.properties`).

## 2. Проверки в облачной сессии шага

- В облачном веб-контуре Antigravity хуки `.agents/hooks.json` не вызываются автоматически (`agy-session-status.txt` отсутствует): сессия сообщает об этом первой строкой, проверяет `printenv GAUNTLET_GUARD` и работает строго по разделу 3 `GEMINI.md` без опоры на хуки.
- Быстрый гейт: `ORG_GRADLE_PROJECT_publicRepositories=true python3 -B "$(git rev-parse --show-toplevel)/gauntlet/hooks/stop_gate.py" --run-logged gauntletFast` (`WaitMsBeforeAsync: 10000`).
- Закалка после `hardener`: `ORG_GRADLE_PROJECT_publicRepositories=true python3 -B "$(git rev-parse --show-toplevel)/gauntlet/hooks/stop_gate.py" --run-logged mutationGate --timeout 3300`.
- Финальный гейт перед PR: `ORG_GRADLE_PROJECT_publicRepositories=true python3 -B "$(git rev-parse --show-toplevel)/gauntlet/hooks/stop_gate.py" --run-logged gauntlet --timeout 0`.
- Окончательный контроль выполняют GitHub Actions чеки `gauntlet` и `gauntlet kit unchanged` на PR, а также внешний ревьюер **Astra**.

## 3. Состояние базы (`scan`)

- Сборка: одна корневая сборка Gradle 8.14.3, Java 21, Spring Boot 4.0.7, Spring Framework 7.0.8, H2 2.4.240, Jackson 3.1.4, JUnit 6.0.3, Cucumber 8.0.1.
- Пакеты `com.example.billing`: `domain`, `application`, `adapter.persistence`, `adapter.web`, `config`.
- Нарушений лимитов размера, антипаттернов, архитектуры, CRAP, дублей, мутаций PIT и Gherkin на базовой ревизии нет: предварительные шаги гигиены не требуются.

## 4. Известные особенности проекта

- Окончания строк зафиксированы в `.gitattributes` (`LF`).
- В `domain` и `adapter.web` все `record` несут пустое тело `{}`, а вычисления вынесены в `final`-классы, чтобы переопределение байткода PIT (`redefineClasses`) не порождало `RUN_ERROR`.
- Приёмка (`src/acceptanceTest/`) очищает таблицы H2 в `@Before` (`AcceptanceStateHook`), поэтому последовательные сценарии в одном JVM (`gherkinMutantsRun`) изолированы.
- Эксплуатационные таблицы (`README.md`, `docs/operations.md`) проверяются `python3 -B gauntlet/tools/prose_check.py`: в них не должно быть упоминаний `gauntlet`, ролей, веток, PR и других следов вне рабочего контура. Файлы координатора (`docs/gauntlet-*`, `docs/verified-docs.md`, `docs/precheck/**`) сессия шага не редактирует.
