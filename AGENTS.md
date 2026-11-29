# Agent instructions

Read these first:

@README.md
@CONTRIBUTING.md

## Rules

- **Never create accounts, change data or load-test goodpuppy.app.** It runs on its author's own computer.
  Develop and test against `tools/mock-server`. Signing in to the real site, even read-only, needs the owner's
  say-so each time.
- Commit and push finished changes, with [Conventional Commits](CONTRIBUTING.md#commits) messages.
- The repository is public. Never commit secrets, real account data or anything taken from a real account.
- The release keystore in `~/.config/goodpuppy-android/` is the only copy. Don't move, replace or commit it.
- Updates must keep people signed in. Don't change the Android application id, the preferences file `goodpuppy`
  and its keys, or the class names of the worker, service and receivers. On desktop, don't change the package
  identifiers in `src/desktopApp/build.gradle.kts`, the data directory or its file names.
- Behaviour shared by the apps goes in `src/shared/src/commonMain`. New user-visible text goes in `i18n/`, in every
  language: Spanish and English in `Strings.kt`, the others in their own files.
- Before pushing, run (with the mock up):
  `GP_MOCK_URL=http://127.0.0.1:8090 ./gradlew :shared:testAndroidHostTest :androidApp:assembleDebug :shared:compileTestKotlinIosSimulatorArm64`
  and then, on its own, `GP_MOCK_URL=http://127.0.0.1:8090 ./gradlew :desktopApp:test`
- Turn on the commit hook (`git config core.hooksPath .githooks`); don't bypass it. Format with `tools/lint.sh --fix`.
- macOS CI minutes are expensive: start the iOS workflow only when an `.ipa` is needed.
