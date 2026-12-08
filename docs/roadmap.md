# Cursor Phone — roadmap

Трекер: **GitHub** (Jira не используем).

- Доска: https://github.com/users/Odryelle/projects/1  
- Issues: https://github.com/Odryelle/cursor-phone/issues  
- Идеи без срока: [ideas.md](ideas.md)  
- Облачные агенты по этому репо: [how-to-cloud-agents.md](how-to-cloud-agents.md)  

## Issue: Open / Closed

| Состояние Issue | Значение | Риск, если путать |
|---|---|---|
| **Open** | Работа ещё актуальна: не сделана, в процессе или ждёт решения | Если забыли закрыть после релиза — люди думают, что баг ещё жив |
| **Closed** | По этой задаче решили больше не работать: сделали, отменили или не будет | Если закрыли рано — кажется, что уже починено, а в APK ещё нет |

Open/Closed — грубый флаг «живёт ли задача». Не показывает, начали ли писать код.

## Project: Todo / In Progress / Done

| Колонка | Значение | Риск, если путать |
|---|---|---|
| **Todo** | В бэклоге, ещё не взяли | Карточка в Todo при уже идущей работе — кажется, что никто не занят |
| **In Progress** | Сейчас в работе | Забыли сдвинуть с Todo — статус для людей врёт |
| **Done** | Сделано для этой доски | Done без Closed Issue — или наоборот Closed без Done: два источника правды разъезжаются |

Правило простое: **взяли в работу → In Progress; выложили в APK / приняли → Done и Closed.**

## Эпики

| Эпик | Issue | BO | Project |
|---|---|---|---|
| Стабилизация после код-ревью | [#1](https://github.com/Odryelle/cursor-phone/issues/1) (+ [#4](https://github.com/Odryelle/cursor-phone/issues/4)–[#9](https://github.com/Odryelle/cursor-phone/issues/9)) | [BO-01](BO-01-stabilizaciya.md) | Todo |
| Английский интерфейс | [#2](https://github.com/Odryelle/cursor-phone/issues/2) | [BO-02](BO-02-english.md) | Todo |
| Release / LTS | [#3](https://github.com/Odryelle/cursor-phone/issues/3) | [BO-03](BO-03-lts.md) | Todo |
| Агент с репозиторием | [#10](https://github.com/Odryelle/cursor-phone/issues/10) | [BO-04](BO-04-agent-with-repo.md) | Todo |

Источник замечаний по стабилизации: код-ревью GPT от 08.12.2026 (модель ревью ≠ модель разработки).
