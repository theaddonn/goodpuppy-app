# GoodPuppy for Android and iOS

An **unofficial**, personal client for [goodpuppy.app](https://goodpuppy.app/app/home), written in Kotlin
Multiplatform with Compose Multiplatform. One code base, two apps. It signs in with your normal GoodPuppy
account, talks to the same API as the website, looks like the website, and adds what a web page can't:
notifications.

GoodPuppy, its name, design and avatars belong to the site's author. Their
[terms](https://goodpuppy.app/terms) let you use the service but not copy it, so keep this repository private
and ask them before sharing the app with anyone.

## What's in it

Every screen of the website: language picker, sign-up, sign-in, invitations (QR, code, link), home, ledger,
shop, group members, settings, the six color themes, dark mode, Spanish and English.

### Notifications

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
| Instant notifications | Optional (Settings): a foreground service holds the realtime stream, with a permanent silent notification. Uses more battery; some phone makers kill it | Not possible |
| Approve / Reject | Buttons on the notification | Long-press the notification |
| Choosing what to hear about | Per kind, in Android's settings | All or nothing, in iOS's settings |

Timely notifications on iOS would need Apple's push service and a server that sends through it, which neither
the site nor this app has.

While the app is open, it updates live either way.

Things you do in the app don't notify you. Things you do on the website with the same account can.

### Links to the site

**Android** claims the site's pages (`/join?c=…`, `/app/…`, sign-in and so on; not terms and privacy). Since
Android 12 a link goes straight to an app only if the website vouches for it, so **opening links with no setup
needs one file on the site**: the author has to serve [docs/assetlinks.json](docs/assetlinks.json) at
`https://goodpuppy.app/.well-known/assetlinks.json`, as `application/json` and without redirects. The fingerprint
in it belongs to the release signing key. Until then each phone allows it once: *Settings → Open GoodPuppy links
here*, then *Add link → goodpuppy.app*. On Android 11 and older, Android just asks which app to use.

**iOS** opens `goodpuppy://join?c=CODE` and `goodpuppy://open/{home,ledger,shop,settings}`, but **not** the site's
`https` links: there is no per-user switch for those. It would take all three of
[docs/apple-app-site-association](docs/apple-app-site-association) served by the site (with your Team ID), a paid
Apple developer account, and the Associated Domains entitlement (commented out in `iosApp/project.yml`).

## Installing

**Android:** copy the release APK to the phone and open it. It updates 1.0.0 in place and keeps you signed in.

**iOS** (15 or newer): there is no App Store or TestFlight build.

- *Without a Mac:* download the `GoodPuppy-unsigned-ipa` artifact from the latest **iOS** run under *Actions*,
  unzip it, and install the `.ipa` with a sideloading tool ([Sideloadly](https://sideloadly.io),
  [AltStore](https://altstore.io) or [SideStore](https://sidestore.io)), which signs it with your Apple ID.
  With a free Apple ID the app stops opening after 7 days until it is signed again.
- *With a Mac:* see below, then open the project in Xcode, choose your team under *Signing & Capabilities* and
  run it on the phone.

## Build

Needs JDK 21 and the Android SDK (`sdk.dir` in `local.properties`, or `ANDROID_HOME`), also for iOS builds.

```sh
./gradlew :androidApp:assembleRelease        # androidApp/build/outputs/apk/release/
```

A signed release needs `~/.config/goodpuppy-android/keystore.properties` (`storeFile`, `storePassword`,
`keyAlias`, `keyPassword`). **Back up that file and the keystore:** without them an installed app can't be
updated, only uninstalled and reinstalled. Without the file the release APK is left unsigned.

iOS, on a Mac with Xcode 26.4 and [XcodeGen](https://github.com/yonaskolb/XcodeGen):

```sh
cd iosApp && xcodegen generate && open GoodPuppy.xcodeproj    # Xcode runs Gradle itself
```

Linux and Windows can type-check the iOS Kotlin (`./gradlew :shared:compileKotlinIosArm64`) but can't link or
run it; that is what CI is for.

### CI

| Workflow | Runs | Does |
|---|---|---|
| `android.yml` | Every push and pull request | Tests against the mock, debug APK |
| `ios.yml` | Pushes to `main` or `kmp` that touch the app, or by hand | Simulator tests, UI test with screenshots, unsigned `.ipa` |

macOS minutes cost ten times as much as Linux ones on a private repository, so expect the iOS workflow to use a
noticeable share of a free plan's monthly allowance each time. Both workflows block goodpuppy.app on the runner.

## Testing without touching the real service

The server is a small personal machine, so development runs against a mock
([tools/mock-server](tools/mock-server/README.md)):

```sh
python3 -I tools/mock-server/server.py --port 8090
GP_MOCK_URL=http://127.0.0.1:8090 ./gradlew :shared:testAndroidHostTest     # on a Mac also :shared:iosSimulatorArm64Test
./gradlew :androidApp:installDebug -Pgoodpuppy.baseUrl=http://10.0.2.2:8090 # Android emulator
```

Without `GP_MOCK_URL` the tests that need a server skip themselves. Add `-Pgoodpuppy.minifyDebug` to check the
shrunk Android build. A debug iOS build takes the server from the `GP_BASE_URL` environment variable. Only debug
builds may be pointed elsewhere.

## Commits

Commit messages follow [Conventional Commits](https://www.conventionalcommits.org/):
`type(optional scope): summary`, for example `fix(notify): retry a failed status lookup`.

| Type | For |
|---|---|
| `feat` | Something new for the user |
| `fix` | A bug fix |
| `docs` | Documentation only |
| `refactor` | Restructuring without a change in behaviour |
| `test` | Tests only |
| `build` | Gradle, dependencies, signing |
| `ci` | GitHub Actions workflows |
| `chore` | Anything else |

Mark a breaking change with `!` after the type, as in `feat!: …`.

## How it's put together

| Path | Contents |
|---|---|
| `shared/src/commonMain/` | Nearly everything, see below |
| `shared/src/androidMain/`, `iosMain/` | HTTP engine, font, system bars; on iOS also notifications, storage and background refresh |
| `androidApp/` | Activity, notifications, worker, foreground service |
| `iosApp/` | The Swift entry point and the XcodeGen project |

In `commonMain`:

| Package | Contents |
|---|---|
| `data/` | API client (Ktor), models, session storage, realtime stream |
| `notify/` | One sync path for the whole app, the diff that decides what is news, what each notification says |
| `ui/` | Theme (the site's CSS variables), components (its CSS classes) and screens (its routes) |
| `i18n/` | The site's strings, plus the few the app adds |
| `platform/` | The interface each system implements |

## Known limits

- The API is undocumented and was read from the website's JavaScript. Against the real server, sign-in, token
  refresh, home, ledger, shop, settings and the realtime stream (including reconnecting) were checked **read-only,
  as a Puppy**. Everything that changes data, and the shape of a redemption or reward record, was only tested against
  the mock. A site update can break the app.
- The site's proxy cuts an idle realtime stream after about two minutes; the app reconnects and re-reads.
- Only tried on an emulator. In particular, how quickly instant notifications arrive while a real phone sleeps
  is unmeasured.
- Terms and privacy policy open in the browser, so they are always the current ones.
- The session token is stored in app-private storage and excluded from backups.

The bundled Nunito font is under the [SIL Open Font License](docs/licenses/Nunito-OFL.txt).
