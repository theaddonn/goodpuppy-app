# Contributing

An unofficial client for [goodpuppy.app](https://goodpuppy.app/app/home), written in Kotlin Multiplatform with
Compose Multiplatform: one code base for Android, iOS, Linux, Windows and macOS. It signs in with a normal GoodPuppy account, uses the same API as
the website and looks like it, with every screen in eleven languages.

## Build

Needs JDK 21, the Android SDK (`sdk.dir` in `local.properties`, or `ANDROID_HOME`), also for iOS and desktop
builds, and [just](https://just.systems) 1.27 or newer.

Every command is a recipe in the [justfile](justfile), which the commit hook and CI use too. `just` lists them.

```sh
just apk        # src/androidApp/build/outputs/apk/release/
```

iOS, on a Mac with Xcode 26.4 and [XcodeGen](https://github.com/yonaskolb/XcodeGen):

```sh
just ipa                                                         # GoodPuppy-unsigned.ipa
cd src/iosApp && xcodegen generate && open GoodPuppy.xcodeproj   # or work in Xcode, which runs Gradle itself
```

Desktop, each installer only on its own system (the installer carries the JDK that runs Gradle, so use 21):

```sh
just package    # Linux: .deb and .tar.gz; Windows: .msi; macOS: .dmg
```

The results are in `src/desktopApp/build/compose/binaries/main/`. Installed copies are matched for upgrades by the
package name `goodpuppy`, the Windows `upgradeUuid` and the macOS `bundleID`: never change them.

Linux and Windows can type-check the iOS Kotlin (`./gradlew :shared:compileKotlinIosArm64`) but can't link or
run it. Without a Mac, the iOS workflow builds the app.

## Lint and format

```sh
just lint     # check
just fmt      # format
just hooks    # once per clone: check before each commit
```

Kotlin is checked with [ktlint](https://pinterest.github.io/ktlint/) (rules in `.editorconfig`), shell scripts,
including those in the justfile, with `shellcheck` if it is installed.

### CI

| Workflow | Runs | Does |
|---|---|---|
| `lint.yml` | Every push and pull request | `just lint` |
| `android.yml` | Every push and pull request | Tests against the mock, debug APK; desktop tests and app image on Linux; blocks goodpuppy.app on the runners |
| `ios.yml` | By hand (*Run workflow*), and for releases | The unsigned `.ipa` |
| `desktop.yml` | By hand, and for releases | Desktop tests on all three systems; `.deb`, `.tar.gz`, `.msi`, `.dmg` |
| `release.yml` | A pushed `v*` tag | Tests, signed APK, unsigned `.ipa` and desktop installers, GitHub release |

The workflows run recipes too; those only they need start with `ci-`.

## Releasing

1. Set the new version in `src/androidApp/build.gradle.kts` (`versionName`, and raise `versionCode`),
   `src/iosApp/project.yml` (`MARKETING_VERSION`, and `CURRENT_PROJECT_VERSION` to match `versionCode`) and
   `APP_VERSION` in `Graph.kt`, which the desktop installers take theirs from. `just versions` shows all of them.
2. Commit, push and wait for CI.
3. `just release-check`. It checks that the versions agree and are new, that `main` is clean and pushed, that CI
   passed and that the signing secrets are set (these two need a signed-in [gh](https://cli.github.com)). It
   publishes nothing.
4. `git tag -m "GoodPuppy 1.2.3" v1.2.3 && git push origin v1.2.3`

The workflow signs with the release key from the repository's Actions secrets (`ANDROID_KEYSTORE_BASE64`,
`ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`).

## Testing without touching the real service

The server is a small personal machine, so development runs against a mock
([tools/mock-server](tools/mock-server/README.md)):

```sh
just check          # before pushing: lint, tests and builds; starts the mock if it isn't running
just test           # the same without lint
just mock           # the mock, for the two below
just run-desktop    # the desktop app
just run-android    # the app on a running Android emulator
```

The mock is on port 8090; `just mock_port=9000 check` uses another. To run single Gradle tasks with the mock up:

```sh
GP_MOCK_URL=http://127.0.0.1:8090 ./gradlew :shared:testAndroidHostTest     # on a Mac also :shared:iosSimulatorArm64Test
GP_MOCK_URL=http://127.0.0.1:8090 ./gradlew :desktopApp:test
GP_MOCK_URL=http://127.0.0.1:8090 ./gradlew :shared:jvmTest
```

Run the test tasks that use the mock one at a time: they reset it under each other.

Without `GP_MOCK_URL` the tests that need a server skip themselves. Add `-Pgoodpuppy.minifyDebug` to check the
shrunk Android build. A debug iOS build takes the server from the `GP_BASE_URL` environment variable, as does the
desktop app when started by Gradle, which then keeps its files apart from an installed copy's. Only these builds
may be pointed elsewhere.

## How it's put together

| Path | Contents |
|---|---|
| `src/shared/src/commonMain/` | Nearly everything, see below |
| `src/shared/src/androidMain/`, `iosMain/`, `jvmMain/` | HTTP engine, font, system bars; on iOS also notifications, storage and background refresh |
| `src/androidApp/` | Activity, notifications, worker, foreground service |
| `src/iosApp/` | The Swift entry point and the XcodeGen project |
| `src/desktopApp/` | The desktop app: window and tray (`ui/`), notifications (`notify/`), storage and system calls (`system/`) |
| `tools/` | The mock server and CI helpers |
| `justfile` | Every command, also for the commit hook and CI |

In `commonMain`:

| Package | Contents |
|---|---|
| `data/` | API client (Ktor), models, session storage, realtime stream |
| `notify/` | One sync path for the whole app, the diff that decides what is news, what each notification says |
| `ui/` | Theme (the site's CSS variables), components (its CSS classes), screens (its routes) and how they move (`Motion.kt`) |
| `i18n/` | The site's strings in Spanish and English, the app's own, and its translations of both |
| `platform/` | The interface each system implements |

### One app, three shapes

The layout follows the window's width, not the system (`ui/Window.kt`): a tablet is wide too, and a desktop window
can be dragged narrow.

| Width | Navigation | Pages | Sheets |
|---|---|---|---|
| Under 600 dp | Bar along the bottom | One column (`Screen`) | Slide up from the bottom |
| 600 to 960 dp | Rail down the left | Header and columns (`Pane`) | Dialogs |
| 960 dp and wider | Sidebar with the group in it, settings by your name | Header and columns (`Pane`) | Dialogs |

A window under 500 dp high (a phone on its side) keeps sheets at the bottom. A tab has to work in all three:
check a narrow and a wide window. Hover, tooltips, scrollbars, autofocus and the
focus ring are for desktops only (`LocalDesktop`).

A page stays composed while it animates away. In a screen, load and navigate from `PageEffect`, not
`LaunchedEffect`, so that a page which is leaving can't send anyone elsewhere.

## Commits

Commit messages follow [Conventional Commits](https://www.conventionalcommits.org/):
`type(optional scope): summary`, for example `fix(notify): retry a failed status lookup`.

| Type | For |
|---|---|
| `feat` | Something new for the user |
| `fix` | A bug fix |
| `docs` | Documentation only |
| `refactor` | Restructuring without a change in behaviour |
| `style` | Formatting only |
| `test` | Tests only |
| `build` | Gradle, dependencies, signing |
| `ci` | GitHub Actions workflows |
| `chore` | Anything else |

Mark a breaking change with `!` after the type, as in `feat!: …`.

## Languages

The phone's language is picked on first start, and can be changed in Settings. Spanish and English are the
website's wording (`Strings.kt`); the other languages have a file each, translated for the app and not yet
proofread by native speakers. To add one, add its file, its entry in `Language.kt` and its code in
`src/iosApp/GoodPuppy/Info.plist`; a test checks that no text or placeholder is missing.

The server is only ever told `es` or `en`, the two the website has.

## Notifications

| You hear about | Who |
|---|---|
| A redemption to approve, with **Approve** / **Reject** buttons | Owners |
| Your redemption being approved or rejected | Puppies |
| A puppy cancelling a request | Owners |
| Points added or removed | The puppy, and other Owners |
| A new reward in the shop | Puppies |
| Someone joining or leaving, role changes, pause and resume | Everyone |

The website has no push service, so the phone has to find out by itself, and the two systems allow different things:

| | Android | iOS |
|---|---|---|
| In the background | A check about every 15 minutes (later in battery saver) | A check **when iOS decides to**: often hours apart, and never after you swipe the app away in the app switcher |
| Instant notifications | Optional (Settings): a foreground service holds the realtime stream, with a permanent silent notification you can hide from Settings. Uses more battery; some phone makers kill it | Not possible |
| Approve / Reject | Buttons on the notification | Long-press the notification |
| Choosing what to hear about | Per kind, in Android's settings | All or nothing, in iOS's settings |

Timely notifications on iOS would need Apple's push service and a server that sends through it, which neither
the site nor this app has.

### Desktop

The app hears about changes for as long as it runs, holding the realtime stream and checking every 15 minutes in
case it missed something. Nothing arrives once it has quit. Closing the window keeps it in the tray, where there
is one, and it can start at login.

The tray icon is a paw. Its menu and tooltip have the points: your own as a puppy, each puppy's as an owner.

| | Linux | Windows | macOS |
|---|---|---|---|
| Notifications | The desktop's own (D-Bus) | Tray messages | Through AppleScript, so they count as Script Editor's |
| Approve / Reject | Buttons, where the notification server has them | In the app | In the app |
| A click opens the app | Yes | Yes | No |
| Tray | KDE and most panels (StatusNotifierItem), else an X11 tray; GNOME needs an extension | Yes | Menu bar |
| Tray icon | One colour, the panel's own; coloured on an X11 tray | Coloured | One colour, the menu bar's own |

While the app is open, it updates live either way. While something waits for an Owner's answer, the window's
title starts with how many.

| Keys (⌘ instead of Ctrl on a Mac) | Do |
|---|---|
| Ctrl+1 to Ctrl+5 | Go to the page in that place in the sidebar |
| Ctrl+N | A new reward in the shop, otherwise adding or removing points (Owners) |
| Ctrl+F | Search the ledger |
| Ctrl+, | Settings |
| F5, Ctrl+R | Refresh |
| Tab, Shift+Tab, Enter | Move about and press |
| Esc | Close a dialog, go back |
| Ctrl+W | Close the window (to the tray, if that is chosen) |
| Ctrl+Q | Quit |

The keys that get about (pages, new, search, settings) wait while a dialog is open.

Things you do in the app don't notify you. Things you do on the website with the same account can.

## Links to the site

**Android** claims the site's pages (`/join?c=…`, `/app/…`, sign-in and so on; not terms and privacy). Since
Android 12 a link goes straight to an app only if the website vouches for it, so **opening links with no setup
needs one file on the site**: the author has to serve [docs/assetlinks.json](docs/assetlinks.json) at
`https://goodpuppy.app/.well-known/assetlinks.json`, as `application/json` and without redirects. The fingerprint
in it belongs to the release signing key. Until then each phone allows it once: *Settings → Open GoodPuppy links
here*, then *Add link → goodpuppy.app*. On Android 11 and older, Android just asks which app to use.

**iOS** opens `goodpuppy://join?c=CODE` and `goodpuppy://open/{home,ledger,shop,settings}`, but **not** the site's
`https` links: there is no per-user switch for those. It would take all three of
[docs/apple-app-site-association](docs/apple-app-site-association) served by the site (with your Team ID), a paid
Apple developer account, and the Associated Domains entitlement (commented out in `src/iosApp/project.yml`).

## Known limits

- On desktop, only Linux has been run by hand. Windows and macOS are built and unit-tested in CI; their tray,
  notifications, start at login and installers are untried. The macOS build is for Apple silicon only.
- Desktop installers are unsigned, there is no self-update, and `goodpuppy://` links are not registered with the
  system.
- The desktop app keeps the session token, and the copy of the last data, unencrypted in a file only the user can
  read, not in the system's keychain.
- The API is undocumented and was read from the website's JavaScript. Against the real server, sign-in, token
  refresh, home, ledger, shop, settings and the realtime stream (including reconnecting) were checked **read-only,
  as a Puppy**. Everything that changes data, and the shape of a redemption or reward record, was only tested against
  the mock. A site update can break the app.
- The site's proxy cuts an idle realtime stream after about two minutes; the app reconnects and re-reads.
- On Android, only tried on an emulator. In particular, how quickly instant notifications arrive while a real
  phone sleeps is unmeasured.
- Terms and privacy policy open in the browser, so they are always the current ones.
- The session token is stored in app-private storage and excluded from backups.
- So is a copy of the last data read (the group and its invitation code, history, rewards, open requests), for
  opening the app without a connection. It is removed on sign-out, has no expiry, and nothing can be changed from
  it offline. On iOS it is in the Keychain, so it stays after the app is deleted, until it is installed again.
  Opening from it has only been tested against the mock.
