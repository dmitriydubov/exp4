# План серии `subscription-billing` (ревизия 1)

Активный план координатора (удерживается ≤ 40 КБ). Архив закрытых шагов — `docs/gauntlet-archive-billing.md`,
настройка среды — `docs/gauntlet-setup-exp4.md`, реестр проверенных фактов документации — `docs/verified-docs.md`.

## Настройки серии и решения владельца

- Репозиторий: `dmitriydubov/exp4`, основная ветка `main`, одна корневая сборка (`module=` пуст).
- Модели: координатор — Gemini 4 Carbon (`High`), сессии шагов — Gemini 4 Neon (`XHigh`); Antigravity CLI в VM `agy-gauntlet`, без многоагентных воркфлоу поверх gauntlet.
- Маршрут карточек пред-проверки и ревьюера: `subagents.route=own`, `subagents.turbo=off` (свои сабагенты Antigravity из `.agents/agents/`: `precheck-*`, `specifier`, `hardener`, `reviewer`).
- Утверждение спецификации: `spec.approval=chat` (остановка шага 3 до ответа владельца).
- Состояние базы до серии: полный прогон `./gradlew gauntlet -Pgauntlet.scope=all` на стартовой ревизии зелёный (0 нарушений Checkstyle, PMD, ArchUnit, CRAP, DRY, PIT 100 %, Gherkin 100 %); шаги гигиены не требуются. Координатор повторяет контрольный прогон на актуальном `HEAD` `main` при старте `coordinate`.

## Подтверждённые дефекты базы

На стартовой ревизии дефектов не обнаружено.

## Открытые шаги

Ожидается постановка задачи владельцем в сессии `coordinate`.

## Нужно решение человека

Открытых вопросов нет.

## Ход выполнения

- Установка набора `gauntlet` 4.21.0 и первичное сканирование базы завершены.
