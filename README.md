# CinemaOS Desktop

CinemaOS is a free desktop app (Windows and macOS) for browsing and watching movies, TV shows and anime. It ships with built-in sources, so there is nothing to configure before you start watching. Streams are played directly by the embedded libmpv player; nothing is relayed through a local server.

## Features

- Movies, shows and anime in one place, with curated home rows, genre rows and an anime hero.
- Built-in sources with automatic fallback to another source if one fails.
- Embedded libmpv playback with subtitle, audio and source selection.
- CinemaOS account sync: sign in with your account on [cinemaos.in](https://cinemaos.in) to share your watch history, Continue Watching and library with the website.
- In-app updates delivered from this repository's GitHub Releases.

## Install

Open the [Releases](../../releases) page and download:

- macOS: `CinemaOS-macOS-arm64-<version>.dmg` (Apple silicon) or `CinemaOS-macOS-x86_64-<version>.dmg` (Intel).
- Windows: `CinemaOS-Windows-x64-<version>.msi`.

The macOS builds are not notarized. On first launch, right-click the app and choose Open. `SHA256SUMS` is attached to every release.

## Building

Installers are built by the manual GitHub Actions workflow [`cinemaos-desktop-release.yml`](.github/workflows/cinemaos-desktop-release.yml). It fetches the libmpv runtime binaries (Git LFS objects of the upstream project) during the build. No repository secrets are required; `TMDB_API_KEY` and others are optional.

The app is built with Kotlin Multiplatform and Compose Multiplatform.

## Credits

CinemaOS is based on the open-source [Nuvio](https://github.com/NuvioMedia/NuvioDesktop) project. Thanks to its authors and contributors.

## License

[GNU General Public License v3.0](./LICENSE). Original copyright and attribution notices are retained as required by the license.
