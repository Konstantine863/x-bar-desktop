# Git and release workflow (Windows desktop)

This document adapts the xbar-release rules to the desktop repository. English comes first, Russian follows after the separator. The same rule applies to commits, pull requests and release notes.

## Languages

- Commit: English subject and body, an empty line, then the Russian subject and body.
- Pull request: title `EN / RU`, body in English, a `---` line, body in Russian.
- Release notes and git-facing documentation: English version, `---`, Russian version.
- Russian interface names are allowed inside English text when they name a real UI element.

## Branches

- A release fix or feature that changes the version: branch `v<versionName>` and bump the version in the same pull request. The branch name must equal the new version name.
- Work planned for later, without a version bump: `fix/...` or `feat/...`.
- Documentation only: `docs/...` or `chore/...`.
- CI and workflow changes: `ci/...`.
- Merged branches are not deleted.

`main` is protected: no direct pushes (GitHub answers GH006), three required checks, administrators included, force pushes and deletions disabled. Every change goes through a branch and a pull request.

## Pull requests and checks

1. `git checkout -B <branch> main`, make the change, commit, `git push -u origin <branch>`.
2. Open a pull request with an `EN / RU` title and a bilingual body.
3. Wait for all three checks on the desktop repository:
   - **Build & unit tests** — `gradlew test`.
   - **Distributable smoke** — `createDistributable` and the image layout (X-BAR.exe, runtime, app jars).
   - **Release metadata** — `scripts/ci/Test-CiWorkflow.ps1` checks that the version in `build.gradle.kts` equals `AppVersion.kt`, every `docs/releases/v<version>.md` is bilingual, the workflows keep the three check names, and a release branch or tag matches the version.
4. A red check is never merged. An infrastructure failure is fixed with a retry or an assume-style skip, never by weakening an assertion.
5. Merge only with a merge commit: `merge_method: "merge"`. Never squash, never rebase.
6. After the merge: `git checkout main && git pull`, the tree must be clean.

The Android checks **Upgrade smoke (previous release -> current build)** and **Instrumented smoke tests (API 33)** do not apply to the desktop repository: there is no APK and no previous-release installer in CI. The three checks above are their desktop replacement.

## Version and release

1. Bump `version` and `packageVersion` in `build.gradle.kts`, and `VERSION` in `src/main/kotlin/xbar/desktop/ui/AppVersion.kt`, in a separate commit that contains nothing else.
2. Put bilingual notes into `docs/releases/v<versionName>.md`. Without this file the release workflow fails. The first line must be `## What's new in <versionName>`, and a `---` line must separate English from Russian.
3. Open a pull request from branch `v<versionName>`, wait for the three green checks, merge with a merge commit.
4. Tag the merge commit on `main`: `git tag -a v<versionName> -m "v<versionName>" && git push origin v<versionName>`.
5. `release.yml` checks the tag against the version, builds the MSI and the portable zip, writes SHA256SUMS.txt, and publishes a GitHub Release. The release title is the bare version number (`1.0.5`, not `v1.0.5`), the body comes from the notes file.

Release notes structure: what's new, thematic blocks, a files table with SHA-256, one build line. There is no section about checks. SHA-256 values are the digests of the published assets; if the notes are written before publishing, add the digests afterwards.

## Rollback

- A bad merge: a new branch with `git revert -m 1 <merge-sha>`, a pull request, green checks, merge.
- A bad release: the next patch tag from the reverted state. Old tags and old packages stay in place.

## Never do

- Push directly to `main`.
- Force-push or rewrite a released tag without an explicit request. If it is explicitly requested: `git bundle create --all` first, remove branch protection, force-push, restore protection with the three check names.
- Delete merged branches.
- Release without `docs/releases/v<version>.md`.
- Squash or rebase a pull request.
- Claim a check passed without reading its status.

## Common failures

- "3 of 3 required checks expected" with green checks usually means the branch is behind `main`: update it.
- GitHub API calls occasionally return an empty body or 500: use `--http1.1 --retry 3 --retry-all-errors`, send JSON bodies from a file with `--data-binary @file`.
- If a push is rejected, the change can be applied through the GitHub Contents API (base64 content plus sha), then a pull request, then merge.

---

# Git и релизы (Windows desktop)

Документ адаптирует правила xbar-release к десктопному репозиторию. Английский текст идёт первым, русский — после разделителя. То же правило действует для коммитов, pull request и описаний релизов.

## Языки

- Коммит: английские тема и тело, пустая строка, затем русские тема и тело.
- Pull request: заголовок `EN / RU`, тело на английском, строка `---`, тело на русском.
- Описания релизов и git-документация: английская версия, `---`, русская версия.
- Русские названия интерфейса допустимы в английском тексте, если это реальный элемент UI.

## Ветки

- Релизная доработка или фикс с изменением версии: ветка `v<versionName>` и бамп версии в том же pull request. Имя ветки обязано совпадать с новой версией.
- Работа «на потом» без бампа версии: `fix/...` или `feat/...`.
- Только документация: `docs/...` или `chore/...`.
- CI и workflow: `ci/...`.
- Смерженные ветки не удаляются.

`main` защищён: прямые push запрещены (GitHub отвечает GH006), три обязательных чека, администраторы включены, force-push и удаление запрещены. Любое изменение — через ветку и pull request.

## Pull request и чеки

1. `git checkout -B <branch> main`, изменение, коммит, `git push -u origin <branch>`.
2. Открыть pull request с заголовком `EN / RU` и двуязычным телом.
3. Дождаться трёх чеков десктопного репозитория:
   - **Build & unit tests** — `gradlew test`.
   - **Distributable smoke** — `createDistributable` и состав образа (X-BAR.exe, runtime, jar-файлы приложения).
   - **Release metadata** — `scripts/ci/Test-CiWorkflow.ps1` проверяет, что версия в `build.gradle.kts` совпадает с `AppVersion.kt`, каждый `docs/releases/v<version>.md` двуязычен, в workflow остаются три имени чеков, а релизная ветка или тег совпадает с версией.
4. Красный чек не мержится. Инфраструктурное падение лечится повтором или assume-пропуском, но не ослаблением проверки.
5. Мерж только merge-коммитом: `merge_method: "merge"`. Никакого squash и rebase.
6. После мержа: `git checkout main && git pull`, дерево должно быть чистым.

Android-чеки **Upgrade smoke (previous release -> current build)** и **Instrumented smoke tests (API 33)** к десктопному репозиторию неприменимы: здесь нет APK и нет установщика прошлого релиза в CI. Три чека выше — их десктопная замена.

## Версия и релиз

1. Поднять `version` и `packageVersion` в `build.gradle.kts` и `VERSION` в `src/main/kotlin/xbar/desktop/ui/AppVersion.kt` отдельным коммитом, в котором нет ничего другого.
2. Положить двуязычные заметки в `docs/releases/v<versionName>.md`. Без этого файла workflow релиза падает. Первая строка — `## What's new in <versionName>`, английский и русский разделяет строка `---`.
3. Открыть pull request из ветки `v<versionName>`, дождаться трёх зелёных чеков, смержить merge-коммитом.
4. Поставить тег на merge-коммит в `main`: `git tag -a v<versionName> -m "v<versionName>" && git push origin v<versionName>`.
5. `release.yml` проверяет тег против версии, собирает MSI и портативный архив, пишет SHA256SUMS.txt и публикует GitHub Release. Заголовок релиза — голый номер версии (`1.0.5`, не `v1.0.5`), тело берётся из файла заметок.

Структура описания релиза: что нового, тематические блоки, таблица файлов с SHA-256, одна строка сборки. Раздела о проверках нет. SHA-256 — digest опубликованных ассетов; если заметки пишутся до публикации, хеши дополняются после релиза.

## Откат

- Плохой мерж: новая ветка с `git revert -m 1 <merge-sha>`, pull request, зелёные чеки, мерж.
- Плохой релиз: следующий патч-тег из откаченного состояния. Старые теги и пакеты остаются на месте.

## Чего не делать

- Пушить напрямую в `main`.
- Force-push и переписывать выпущенный тег без явной просьбы. Если просьба есть: сначала `git bundle create --all`, снять защиту ветки, force-push, вернуть защиту с тремя именами чеков.
- Удалять смерженные ветки.
- Выпускать релиз без `docs/releases/v<version>.md`.
- Делать squash или rebase pull request.
- Заявлять, что чек прошёл, не прочитав его статус.

## Частые сбои

- «3 of 3 required checks expected» при зелёных чеках обычно значит, что ветка отстала от `main`: обновить её.
- Вызовы GitHub API иногда возвращают пустое тело или 500: использовать `--http1.1 --retry 3 --retry-all-errors`, JSON-тело отправлять файлом через `--data-binary @file`.
- Если push отклонён, изменение можно применить через GitHub Contents API (base64-содержимое и sha), затем pull request и мерж.
