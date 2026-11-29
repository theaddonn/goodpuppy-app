# Every command of this project: for working on it, for the commit hook and for CI. `just` lists them.

# Recipes read their arguments as "$1", so that a tag name is never pasted into a script.
set positional-arguments

# The mock server's port, for example `just mock_port=9000 test`.
mock_port := "8090"
mock_url := "http://127.0.0.1:" + mock_port

# Where the three copies of the version live, and how to read each.
gradle_file := "src/androidApp/build.gradle.kts"
ios_file := "src/iosApp/project.yml"
graph_file := "src/shared/src/commonMain/kotlin/dev/theaddonn/goodpuppy/Graph.kt"
read_version_name := 's/^ *versionName = "\(.*\)"$/\1/p'
read_version_code := 's/^ *versionCode = \([0-9]*\)$/\1/p'
read_marketing_version := 's/^ *MARKETING_VERSION: "\(.*\)"$/\1/p'
read_project_version := 's/^ *CURRENT_PROJECT_VERSION: "\(.*\)"$/\1/p'
read_app_version := 's/^const val APP_VERSION = "\(.*\)"$/\1/p'

release_apk := "src/androidApp/build/outputs/apk/release/androidApp-release.apk"
# SHA-256 of the release certificate. An APK signed with any other key could not update an installed app.
release_certificate := "8a9e688e204059e177e19a8b092595c89b8510f594d2fcf5d697445141098357"

[private]
default:
    @just --list --unsorted

# Once per clone: check before each commit.
[group('check')]
hooks:
    git config core.hooksPath .githooks

# Check formatting and shell scripts.
[group('check')]
lint: && shellcheck
    ./gradlew --quiet lintKotlin

# Format the Kotlin.
[group('check')]
fmt: && shellcheck
    ./gradlew --quiet formatKotlin

# Check the shell scripts, including the ones in this file.
[group('check')]
shellcheck:
    #!/usr/bin/env bash
    set -euo pipefail
    if ! command -v shellcheck >/dev/null; then
        echo "shellcheck is not installed: shell scripts not checked." >&2
        exit 0
    fi
    shellcheck tools/ci/*.sh .githooks/*
    # A dry run prints a recipe's script without running it.
    status=0
    for recipe in $(just --summary); do
        script=$(just --dry-run "$recipe" 2>&1)
        [[ $script == '#!'* ]] || continue
        shellcheck - <<<"$script" || { echo "...in the recipe '$recipe'" >&2; status=1; }
    done
    exit "$status"

# What the commit hook runs. Checks the files as they are on disk, including changes that are not staged.
[group('check')]
pre-commit:
    #!/usr/bin/env bash
    set -euo pipefail
    # Nothing to do for commits that touch no code.
    if git diff --cached --quiet -- '*.kt' '*.kts' '*.sh' '.editorconfig' '.githooks' 'justfile'; then
        exit 0
    fi
    if ! just lint; then
        echo "Lint failed. Fix what can be fixed with 'just fmt', then stage the changes." >&2
        exit 1
    fi

# Run before pushing: lint and test.
[group('check')]
check: lint test

# Tests and builds against the mock server, which is started if it isn't running.
[group('check')]
test:
    #!/usr/bin/env bash
    set -euo pipefail
    export GP_MOCK_URL={{ mock_url }}
    healthy() { curl -fsS "$GP_MOCK_URL/api/health" >/dev/null 2>&1; }
    if ! healthy; then
        python3 -I tools/mock-server/server.py --port {{ mock_port }} --quiet &
        mock=$!
        trap 'kill "$mock" 2>/dev/null || true' EXIT
        for _ in $(seq 50); do
            healthy && break
            sleep 0.2
        done
        healthy || { echo "The mock server did not start." >&2; exit 1; }
    fi
    # One run of Gradle each: the test sets reset the same mock. --rerun: a cached result must not
    # stand in for tests that need a server Gradle doesn't know about.
    ./gradlew :shared:testAndroidHostTest --rerun :androidApp:assembleDebug :shared:compileTestKotlinIosSimulatorArm64
    ./gradlew :shared:jvmTest --rerun
    ./gradlew :desktopApp:test --rerun

# The mock server. Options are in tools/mock-server/README.md.
[group('run')]
mock *options:
    python3 -I tools/mock-server/server.py --port {{ mock_port }} "$@"

# The desktop app, against the mock.
[group('run')]
run-desktop:
    GP_BASE_URL={{ mock_url }} ./gradlew :desktopApp:run

# Install the debug app on a running Android emulator, pointed at the mock.
[group('run')]
run-android:
    ./gradlew :androidApp:installDebug -Pgoodpuppy.baseUrl=http://10.0.2.2:{{ mock_port }}

# The release APK, unsigned without the keystore.
[group('build')]
apk:
    ./gradlew :androidApp:assembleRelease

# Check that an APK is signed with the release key, then optionally copy it.
[group('build')]
verify-apk copy_to="":
    #!/usr/bin/env bash
    set -euo pipefail
    sdk=${ANDROID_HOME:-$(sed -n 's/^sdk\.dir=//p' local.properties)}
    apksigner=$(find "$sdk/build-tools" -name apksigner | sort -V | tail -1)
    "$apksigner" verify --print-certs {{ release_apk }} | grep -i {{ release_certificate }}
    if [ -n "$1" ]; then
        cp {{ release_apk }} "$1"
    fi

# The desktop installers of the system this runs on.
[group('build')]
package:
    #!/usr/bin/env bash
    set -euo pipefail
    case "$(uname -s)" in
        Linux) tasks=(:desktopApp:packageDeb :desktopApp:packagePortable) ;;
        Darwin) tasks=(:desktopApp:packageDmg) ;;
        MINGW* | MSYS*) tasks=(:desktopApp:packageMsi) ;;
        *)
            echo "No installer for $(uname -s)." >&2
            exit 1
            ;;
    esac
    ./gradlew "${tasks[@]}" --stacktrace

# The desktop app without an installer: catches what only packaging would.
[group('build')]
app-image:
    ./gradlew :desktopApp:createDistributable --stacktrace

# Which system libraries the .deb needs, which decides the distributions that can install it.
[group('build')]
deb-info:
    dpkg-deb --info src/desktopApp/build/compose/binaries/main/deb/*.deb

# The unsigned .ipa, as GoodPuppy-unsigned.ipa. Needs a Mac with Xcode and XcodeGen.
[group('build')]
ipa:
    #!/usr/bin/env bash
    set -euo pipefail
    if [ "$(uname -s)" != Darwin ]; then
        echo "The .ipa needs a Mac with Xcode. Elsewhere, run the iOS workflow." >&2
        exit 1
    fi
    # Xcode's build phase runs Gradle, which needs the Android SDK even for iOS targets.
    if [ ! -f local.properties ] && [ -n "${ANDROID_HOME:-}" ]; then
        echo "sdk.dir=$ANDROID_HOME" >local.properties
    fi
    (cd src/iosApp && xcodegen generate)
    out=$PWD/build/ipa
    rm -rf "$out" GoodPuppy-unsigned.ipa
    format=(cat)
    if command -v xcbeautify >/dev/null; then
        format=(xcbeautify --preserve-unbeautified)
    fi
    xcodebuild build \
        -project src/iosApp/GoodPuppy.xcodeproj -scheme GoodPuppy -configuration Release \
        -destination 'generic/platform=iOS' -derivedDataPath "$out/derived" \
        CODE_SIGNING_ALLOWED=NO | "${format[@]}"
    mkdir -p "$out/Payload"
    cp -R "$out/derived/Build/Products/Release-iphoneos/GoodPuppy.app" "$out/Payload/"
    root=$PWD
    (cd "$out" && zip -qry "$root/GoodPuppy-unsigned.ipa" Payload)

# Show the version everywhere it is written, and check that they agree (with each other, or with the one given).
[group('release')]
versions expected="":
    #!/usr/bin/env bash
    set -euo pipefail
    name=$(sed -n '{{ read_version_name }}' {{ gradle_file }})
    code=$(sed -n '{{ read_version_code }}' {{ gradle_file }})
    marketing=$(sed -n '{{ read_marketing_version }}' {{ ios_file }})
    project=$(sed -n '{{ read_project_version }}' {{ ios_file }})
    app=$(sed -n '{{ read_app_version }}' {{ graph_file }})
    printf '%-26s %-8s %s\n' \
        versionName "$name" {{ gradle_file }} \
        MARKETING_VERSION "$marketing" {{ ios_file }} \
        APP_VERSION "$app" {{ graph_file }} \
        versionCode "$code" {{ gradle_file }} \
        CURRENT_PROJECT_VERSION "$project" {{ ios_file }}
    want=${1:-$app}
    if [ -z "$want" ] || [ "$name" != "$want" ] || [ "$marketing" != "$want" ] || [ "$app" != "$want" ]; then
        echo "The versions don't all say ${want:-anything}." >&2
        exit 1
    fi
    if [ -z "$code" ] || [ "$code" != "$project" ]; then
        echo "The build numbers, versionCode and CURRENT_PROJECT_VERSION, differ." >&2
        exit 1
    fi

# Check that this commit is ready to be published as a new version. Changes and publishes nothing.
[group('release')]
release-check:
    #!/usr/bin/env bash
    set -uo pipefail # Not -e: every check runs, so that all problems show at once.
    failed=0
    ok() { echo "  ok    $1"; }
    no() {
        echo "  FAIL  $1"
        failed=1
    }

    if just versions; then
        echo
        ok "the versions agree"
    else
        echo
        no "the versions disagree"
    fi
    version=$(sed -n '{{ read_app_version }}' {{ graph_file }})
    code=$(sed -n '{{ read_version_code }}' {{ gradle_file }})

    # The Windows and macOS installers take nothing else, and macOS nothing below 1.
    if [[ $version =~ ^[1-9][0-9]*\.[0-9]+\.[0-9]+$ ]]; then
        ok "$version is a version every installer takes"
    else
        no "'$version' is not MAJOR.MINOR.PATCH with MAJOR above 0"
    fi

    branch=$(git branch --show-current)
    if [ "$branch" = main ]; then ok "on main"; else no "on '${branch:-a detached HEAD}', not main"; fi
    if [ -z "$(git status --porcelain)" ]; then ok "nothing uncommitted"; else no "there are uncommitted changes"; fi

    if git fetch --quiet --tags origin main; then
        if [ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ]; then
            ok "same commit as origin/main"
        else
            no "HEAD and origin/main differ: push or pull first"
        fi
    else
        no "could not fetch from origin"
    fi

    if git rev-parse -q --verify "refs/tags/v$version" >/dev/null; then
        no "v$version is already tagged: set a new version"
    else
        ok "v$version is not tagged yet"
    fi
    last=$(git tag --list 'v*' --sort=-v:refname | head -n 1)
    if [ -n "$last" ]; then
        if [ "v$version" != "$last" ] && [ "$(printf '%s\n' "$last" "v$version" | sort -V | tail -n 1)" = "v$version" ]; then
            ok "$version is newer than $last"
        else
            no "$version is not newer than $last"
        fi
        # Android refuses to update to a build number that is not higher.
        last_code=$(git show "$last:{{ gradle_file }}" | sed -n '{{ read_version_code }}')
        if [ "${code:-0}" -gt "${last_code:-0}" ]; then
            ok "build number $code is above $last's $last_code"
        else
            no "build number $code is not above $last's $last_code: raise it"
        fi
    fi

    if command -v gh >/dev/null && gh auth status >/dev/null 2>&1; then
        commit=$(git rev-parse HEAD)
        for workflow in lint.yml android.yml; do
            result=$(gh run list --workflow "$workflow" --commit "$commit" --limit 1 --json status,conclusion \
                --jq 'if length == 0 then "not run" else .[0] | if .status == "completed" then .conclusion else .status end end')
            if [ "$result" = success ]; then
                ok "$workflow passed for this commit"
            else
                no "$workflow for this commit: ${result:-unknown}"
            fi
        done
        secrets=$(gh secret list --json name --jq '.[].name')
        missing=
        for secret in ANDROID_KEYSTORE_BASE64 ANDROID_KEYSTORE_PASSWORD ANDROID_KEY_ALIAS ANDROID_KEY_PASSWORD; do
            grep -qx "$secret" <<<"$secrets" || missing="$missing $secret"
        done
        if [ -z "$missing" ]; then ok "the signing secrets are set"; else no "missing Actions secrets:$missing"; fi
    else
        no "gh is not installed or signed in: CI and the signing secrets are unchecked"
    fi

    echo
    if [ "$failed" = 0 ]; then
        echo "Ready. To publish $version:"
        echo "  git tag -m \"GoodPuppy $version\" v$version && git push origin v$version"
    else
        echo "Not ready to publish." >&2
        exit 1
    fi

# CI: make goodpuppy.app unreachable from this runner. Refuses to run elsewhere.
[group('ci')]
ci-block-real-server:
    bash tools/ci/block-real-server.sh

# CI: start the mock server in the background, logging to a file.
[group('ci')]
ci-start-mock log="ci-out/logs/mock-server.log":
    bash tools/ci/start-mock.sh "$1" {{ mock_port }}

# CI: the shared tests against an already started mock.
[group('ci')]
ci-test-shared:
    GP_MOCK_URL={{ mock_url }} ./gradlew :shared:testAndroidHostTest

# CI: the shared tests and the debug APK, against an already started mock.
[group('ci')]
ci-test-android out="ci-out":
    #!/usr/bin/env bash
    set -euo pipefail
    out=$1
    mkdir -p "$out/logs"
    # --rerun: the integration tests depend on a server Gradle doesn't know about, so a cached
    # result must not stand in for them. --continue: a failing test still lets the app build.
    GP_MOCK_URL={{ mock_url }} ./gradlew :shared:testAndroidHostTest --rerun :androidApp:assembleDebug \
        --continue --stacktrace 2>&1 | tee "$out/logs/gradle.log"

# CI: gather the Android test reports and summarize them.
[group('ci')]
ci-android-report out="ci-out":
    #!/usr/bin/env bash
    set -euo pipefail
    out=$1
    mkdir -p "$out/reports"
    cp -R src/shared/build/test-results "$out/reports/test-results" 2>/dev/null || true
    cp -R src/shared/build/reports/tests "$out/reports/html" 2>/dev/null || true
    python3 -I tools/ci/summarize.py "$out" | tee -a "${GITHUB_STEP_SUMMARY:-/dev/null}"

# CI: the desktop tests, with their own mock, on Linux, macOS or Windows.
[group('ci')]
ci-test-desktop out="ci-out":
    bash tools/ci/test-desktop.sh "$1"

# CI (Linux): a D-Bus to test against. Without it the notification tests skip themselves.
[group('ci')]
ci-install-dbus:
    sudo apt-get update -q
    sudo apt-get install -yq --no-install-recommends dbus python3-dbus python3-gi

# CI (macOS): XcodeGen, if the runner has none.
[group('ci')]
ci-install-xcodegen:
    command -v xcodegen >/dev/null || brew install xcodegen

# CI: the release APK, signed with the key from the KEYSTORE_* and KEY_* variables.
[group('ci')]
ci-signed-apk:
    #!/usr/bin/env bash
    set -euo pipefail
    : "${RUNNER_TEMP:?only for CI}"
    umask 077
    trap 'rm -f "$RUNNER_TEMP/release.jks" "$RUNNER_TEMP/keystore.properties"' EXIT
    printf '%s' "$KEYSTORE_BASE64" | base64 --decode >"$RUNNER_TEMP/release.jks"
    printf '%s\n' "storeFile=$RUNNER_TEMP/release.jks" "storePassword=$KEYSTORE_PASSWORD" \
        "keyAlias=$KEY_ALIAS" "keyPassword=$KEY_PASSWORD" >"$RUNNER_TEMP/keystore.properties"
    ./gradlew :androidApp:assembleRelease "-Pgoodpuppy.keystoreProperties=$RUNNER_TEMP/keystore.properties"

# CI: publish the GitHub release of a pushed tag from the downloaded builds. Refuses to run elsewhere.
[group('ci')]
ci-publish:
    #!/usr/bin/env bash
    set -euo pipefail
    if [ "${GITHUB_ACTIONS:-}" != true ]; then
        echo "Releases are published by release.yml: push a tag (see 'just release-check')." >&2
        exit 1
    fi
    version=${GITHUB_REF_NAME#v}
    mv GoodPuppy-unsigned.ipa "GoodPuppy-$version-unsigned.ipa"
    # Wherever the upload put them below desktop/: exactly one of each, or mv fails.
    take() { mv "$(find desktop -name "$1")" "$2"; }
    take '*.deb' "GoodPuppy-$version-linux-x64.deb"
    take '*.tar.gz' "GoodPuppy-$version-linux-x64.tar.gz"
    take '*.msi' "GoodPuppy-$version-windows-x64.msi"
    take '*.dmg' "GoodPuppy-$version-macos-arm64.dmg"
    files=("GoodPuppy-$version"*)
    sha256sum "${files[@]}" >SHA256SUMS
    cat >notes.md <<NOTES
    An unofficial client for goodpuppy.app, not made or endorsed by the site.

    - **Android 8+:** install \`GoodPuppy-$version.apk\`.
    - **iOS 15+:** sideload \`GoodPuppy-$version-unsigned.ipa\`, for example with Sideloadly or AltStore.
      iOS decides when the app may check in the background, so notifications can be hours late.
    - **Linux (x64):** on Debian 13, Ubuntu 24.04 or newer,
      \`sudo apt install ./GoodPuppy-$version-linux-x64.deb\`. Elsewhere, unpack
      \`GoodPuppy-$version-linux-x64.tar.gz\` and run \`GoodPuppy/bin/GoodPuppy\`.
    - **Windows 10 and 11 (x64):** run \`GoodPuppy-$version-windows-x64.msi\`. It installs for your user only.
    - **macOS (Apple silicon):** open \`GoodPuppy-$version-macos-arm64.dmg\` and drag the app to Applications.

    The desktop installers are not signed, so the system will warn you:

    - Windows SmartScreen says *Windows protected your PC*: choose *More info*, then *Run anyway*.
    - macOS Gatekeeper says it cannot verify the app: close the message, then choose *Open Anyway* under
      *System Settings → Privacy & Security*. If it calls the app damaged instead, run
      \`xattr -dr com.apple.quarantine /Applications/GoodPuppy.app\` in Terminal.

    \`SHA256SUMS\` lists the checksum of every download.
    NOTES
    gh release create "$GITHUB_REF_NAME" --repo "$GITHUB_REPOSITORY" --verify-tag \
        --title "GoodPuppy $version" --notes-file notes.md \
        "${files[@]}" SHA256SUMS
