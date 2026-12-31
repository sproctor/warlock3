# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

Warlock is a multi-platform front-end client for the Simutronics Game Engine (SGE) text-based MMORPG. Built with Kotlin Multiplatform and Jetpack Compose, targeting Desktop (JVM), Android, and iOS.

## Build & Development Commands

```bash
# Run the desktop app
./gradlew :desktopApp:run

# Build everything
./gradlew build

# What CI runs: every check, including the Android host tests and Android lint (the only check
# that knows which Java APIs Android lacks). CI does not build iOS.
./gradlew check -PiosSkip=true --continue

# Run all tests
./gradlew allTests

# Run JVM tests only
./gradlew jvmTest

# Run a single test class (JVM)
./gradlew jvmTest --tests "com.example.MyTest"

# Build the packaged desktop app locally, as a release ships it: a GraalVM native image (output
# under desktopApp/build/compose/binaries/main/graalvm-app/)
./gradlew :desktopApp:createGraalvmNativeDistributable
```

Compilation uses a Java 21 toolchain. `:desktopApp:run` runs under any JDK 25, set
in `desktopApp/build.gradle.kts`, so it uses a different JVM than the build, as does
`:desktopApp:hotRun`. Releases have no JVM: they ship a GraalVM native image, built by
GraalVM Community Edition, which the Nucleus plugin downloads.

## Module Architecture

The project is organized into 7 Gradle modules:

- **`core/`** — Multiplatform business logic. One Gradle module; these are its packages under `warlockfe.warlock3.core`, not sub-modules:
  - `client/` — Game client, networking, character data
  - `sge/` — SGE-specific protocol handling
  - `macro/` — Macro language parser
  - `prefs/` — Preferences & configuration (Room database)
  - `script/` — Script handling
  - `mudmobile/` — MUD Mobile integration (REST client, settings sync)
  - `network/` — Plain and TLS socket helpers, per platform (used by `wrayth/` and `telnet/`)
  - `compass/`, `text/`, `window/`, `util/` — Supporting domain packages
- **`wrayth/`** — SGE network protocol parsing: `WraythLineParser` splits a line into tags and text, `WraythProtocolHandler` turns those into events
- **`telnet/`** — Client for plain telnet MUDs: option negotiation (`TelnetDecoder`), a UTF-8/Latin-1 text decoder, an ANSI SGR parser, GMCP (`Char.Vitals` → the status-bar vitals panel, `Room.Info` exits → the compass, `Char.Items` → the hands, `Client.GUI` → a Lua script the MUD sends, run by the scripting engine; see `docs/mud-scripts.md`), and `TelnetClient`, a second `WarlockClient` beside `WraythClient`. Does not depend on `wrayth/`: its plain/TLS sockets come from `core.network`, as Wrayth's do
- **`scripting/`** — Scripting engine (WSL, which also runs Wrayth's own scripts, plus Lua via lua-kmp, all platforms)
- **`compose/`** — Multiplatform Compose UI components (dashboard, game screen, settings, themes)
- **`desktopApp/`** — JVM desktop entry point (`Main.kt`), uses Jewel for native look & feel
- **`androidApp/`** — Android wrapper around the compose module

## Key Architectural Patterns

**WSL**: Wrayth's scripts must run unchanged, so what a line means is settled by the real client, not by our parser. `WraythCompatibilityTest` holds what it did.

**Room Database**: Preferences are persisted via Room with DAOs, repositories, mappers, and export functionality. Schema is managed via Room migrations.

**Multiplatform**: Shared code lives in `commonMain` source sets. Platform-specific implementations use `jvmMain`, `androidMain`, `iosMain` etc. The `compose/` module contains the bulk of shared UI.

**Dependency Versions**: All dependency versions are centralized in `gradle/libs.versions.toml`. Use version catalog references (e.g., `libs.ktor.client.core`) in build files.

**`api` vs `implementation`**: a module exposes a library through `api` only when that library's types appear in its public signatures (`core` does this for coroutines, kotlinx-io, immutable collections, ktor-utils, Room (`PrefsDatabase`) and ktor's client core (`MudMobileApi`)). A module that imports a library declares it itself, unless the library reaches it through a dependency's `api` as part of that dependency's API; it never relies on another module's `implementation` dependencies.

## Verifying Protocol Questions Against the Real Client

**Do not guess at protocol semantics.** When the question is what a tag means,
how the official client renders it, or what it sends back, check it against the
real Wrayth client instead of reasoning from our parser.
`utils/wrayth-lab/wlab.py` runs `Wrayth.exe` under wine against a fake game
server on loopback, feeds it any protocol fragment, and screenshots the result.
It needs wine with Wrayth installed in the prefix, plus `xwininfo` and
ImageMagick; on Wayland it works through XWayland.

```bash
# fake server + client, connected and past login
utils/wrayth-lab/wlab.py up

# feed it protocol, one line per text line
utils/wrayth-lab/wlab.py send '<pushBold/>bold text<popBold/>'

# see what it rendered, and what it sent back to the server
utils/wrayth-lab/wlab.py shot bold.png
utils/wrayth-lab/wlab.py recv

utils/wrayth-lab/wlab.py stop
```

Two properties make this an unusually direct oracle. Wrayth **reports its own
parse failures back over the socket** as
`<c>_error error at offset N: ...`, so `recv` answers "does the client accept
this construct" without reading a single pixel. And because it parses one line
at a time, **each protocol line must be well formed on its own**: a tag opened
on one line and closed on the next is an error, which is worth remembering when
writing test fixtures for our own parser.

`utils/wrayth-lab/README.md` covers the rest, including how the client is
actually launched (it ignores a `.sal` path on its command line and wants
`/G<code>/H<host>/P<port>/K<key>` switches instead) and the wine and screenshot
quirks that took the longest to work out.

## Distribution

Releases are cut by pushing a git tag; `.github/workflows/release.yaml` does the
rest. Use `./release.sh` rather than tagging by hand: it derives the next
version from the tag history (`-v` prints it without tagging, `-p` cuts a
production release, `-m` starts a new minor).

**The tag is the only source of versioning.** No version string is committed
anywhere. `release.yaml` passes the tag through as `RELEASE_VERSION`, and
`desktopApp/build.gradle.kts` routes a tag containing `beta`/`alpha` to the
matching update channel and marks the GitHub release a prerelease.

Packaging is handled by [Nucleus](https://github.com/NucleusFramework/Nucleus)
(`nucleus.application { }` in `desktopApp/build.gradle.kts`), which packages the
native image as NSIS for Windows, DMG + Zip for macOS, and Deb/AppImage for Linux,
with Azure Trusted Signing on Windows and Developer ID signing + notarization on
macOS. The workflow builds a matrix of Linux amd64/arm64, Windows amd64, and macOS
arm64/intel, then publishes them as a GitHub release. Linux builds on Ubuntu 22.04
because the binary needs at least the glibc it was built against. An Android job builds an
AAB and uploads it to Play, stable releases to the production track and betas to the
internal one, gated on the `PUBLISH_ANDROID` repo variable. Its `versionCode` comes from the
version (`androidApp/build.gradle.kts`), so a 3.1.x release ranks below the 3.2 betas.

The in-app updater (`nucleus.updater-runtime`) is fed by YAML manifests that are
distributed as assets on each GitHub release, alongside the binaries: `latest.yml`,
`latest-mac.yml`, `latest-linux.yml` on stable releases, and `beta*.yml`
equivalents on beta prereleases. Each manifest covers every arch of its OS;
`latest-linux-arm64.yml` is a copy of the Linux one, kept for installs from the
Potassium era, whose updater reads that name on arm64 (the channel is
derived from the tag, see the `nucleus.application { }` block). Anything that consumes
releases (the updater, the website download page) reads these manifests or the
release assets directly from GitHub.

**Verify the packaged app, not just CI.** `check` compiles and tests on a JVM, and
the shipped app is not one: a native image fails at run time on any class, resource
or JNI entry missing from its reachability metadata, in code that passes every test.
A release has also shipped that passed CI and crashed on launch for every user
(`v3.1.0-beta.21`, a duplicate `kotlinx-coroutines`). Before tagging, run
`:desktopApp:runGraalvmNativeDistributable` and exercise the feature you changed. New
reflection, resources or JNI need metadata, collected with `:desktopApp:runWithNativeAgent`. The
release workflow runs `--version` on each packaged binary, which only proves it starts.
