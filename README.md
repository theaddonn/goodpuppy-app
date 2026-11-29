# GoodPuppy for Android

An **unofficial**, personal Android client for [goodpuppy.app](https://goodpuppy.app/app/home), written in
Kotlin and Jetpack Compose. It signs in with your normal GoodPuppy account, talks to the same API as the
website, looks like the website, and adds what a web page can't: notifications.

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

The website has no push service, so the phone has to find out by itself:

- **Default:** a background check about every 15 minutes (Android may delay it in battery saver).
- **Instant notifications** (Settings): keeps the site's realtime stream open in a foreground service, with a
  permanent silent notification. It uses more battery, and some phone makers kill such services unless you
  exempt the app from battery optimization.

While the app is open, it updates live either way. Each kind of notification can be muted in Android's settings
("Choose what to notify").

Things you do in the app don't notify you. Things you do on the website with the same account can.

### Invitation links

`https://goodpuppy.app/join?c=…` links can open in the app, but only after you turn on
*App info → Open by default → Add link → goodpuppy.app*. Automatic link handling would need a file on the site.

## Build

Needs JDK 21 and the Android SDK (`sdk.dir` in `local.properties`, or `ANDROID_HOME`).

```sh
./gradlew :app:assembleRelease     # app/build/outputs/apk/release/
./gradlew :app:testDebugUnitTest
```

A signed release needs `~/.config/goodpuppy-android/keystore.properties` (`storeFile`, `storePassword`,
`keyAlias`, `keyPassword`). **Back up that file and the keystore:** without them an installed app can't be
updated, only uninstalled and reinstalled. Without the file the release APK is left unsigned.

## Testing without touching the real service

The server is a small personal machine, so development runs against a mock
([tools/mock-server](tools/mock-server/README.md)):

```sh
python3 -I tools/mock-server/server.py --port 8090
./gradlew :app:installDebug -Pgoodpuppy.baseUrl=http://10.0.2.2:8090    # emulator
```

Add `-Pgoodpuppy.minifyDebug` to check the shrunk build. Only debug builds may use plain HTTP.

## How it's put together

| Path | Contents |
|---|---|
| `data/` | API client, models, session storage, realtime stream |
| `notify/` | One sync path for the whole app, the diff that decides what is news, notifications, worker, service |
| `ui/` | Theme (the site's CSS variables), components (its CSS classes) and screens (its routes) |
| `i18n/` | The site's strings, plus the few the app adds |

## Known limits

- The API is undocumented and was read from the website's JavaScript. It was tested against the mock, **not
  against the real server with an account**, so a server-side detail may differ. A site update can break the app.
- Only tried on an emulator. In particular, how quickly instant notifications arrive while a real phone sleeps
  is unmeasured.
- Terms and privacy policy open in the browser, so they are always the current ones.
- The session token is stored in app-private storage and excluded from backups.

The bundled Nunito font is under the [SIL Open Font License](docs/licenses/Nunito-OFL.txt).
