# Devuz

**English** · [Türkçe](README.tr.md) · **Discord:** [Join the Devuz Community](https://discord.gg/YgZBDUe8v6)

> Clean desktop fork of [fatihozpolat/seyir](https://github.com/fatihozpolat/seyir) with a Minimalist Hunter Crimson theme, Windows borderless fullscreen (`F11`), expanded CloudStream `.cs3` desktop shims & `.dex` compatibility fixes, watch-history clearing, and an optional tip jar.

**Devuz is a plugin-based media app for Windows, macOS, Linux, Android Phone, and Android TV.** You add CloudStream or Devuz plugin repositories, browse and search every enabled provider at once, watch synced Watch Parties with friends, and play movies, TV series and live channels in mpv/ExoPlayer or cast them to Google TV and Chromecast.

Devuz ships with **no built-in sites or media** — it runs CloudStream-compatible repositories and `.cs3` / `.jar` plugins that you add yourself.

## Quick start (Add CloudStream or Devuz plugins in 3 steps)

1. **Download:** Grab Windows (`Devuz-*.exe` / `Devuz-windows-x64.zip`), macOS (`Devuz-*-macos-arm64.dmg` / `Devuz-*-macos-x64.dmg`), Linux (`devuz-linux-x64.flatpak` / `.deb` / `.rpm` / `devuz-linux-x64.tar.gz`), or **Android Phone & Android TV (`Devuz.apk`)** from [GitHub Releases](https://github.com/devadobe11-pixel/Devuz/releases) or [GitLab Releases](https://gitlab.com/devadobe11/devuz/-/releases). **mpv is bundled** on Windows.
2. **Paste a repository:** On first launch (or under **Plugins → Repositories**), paste any:
   - **CloudStream / Devuz GitHub repository URL** (`https://github.com/<user>/<repo>`)
   - **Direct `repo.json` or `plugins.json` URL**
   - **Single plugin `.cs3` or `.jar` URL / local file**
3. **Pick & watch:** Compatibility is scanned automatically in the picker; select the plugins you want and click **Install selected**.

## Features

- **Android Phone & Android TV (`Devuz.apk`).** Single adaptive APK (`minSdk 26`) with mobile touch controls (seek bar preview, double-tap & swipe seek/brightness/volume, Picture-in-Picture, embedded/external audio & subtitles), Android TV 5-way D-pad & media-key support, remote repo shortcodes, Encrypted DNS (`DoH`), and TLS SNI splitting.
- **Watch Party.** Watch together across Desktop, Android Phone, and Android TV with 6-character room codes, Play/Pause/Seek sync, live chat, quick floating emoji reactions, and one-tap missing-plugin install.
- **Search across providers.** One query runs against every enabled provider at once and results appear provider by
  provider as they arrive. A searchable provider filter narrows the search to one site.
- **Home rows.** A featured banner and poster rows from the selected provider, plus a "Continue watching" row across all
  providers.
- **Library.** Continue watching with the exact position, watch history, and **My List**.
- **Downloads.** Plain files are fetched directly; HLS streams are saved with ffmpeg.
- **Built-in player.** Video plays inside the Devuz window on mpv, with Devuz's own controls: seek previews, subtitle,
  audio, quality, speed and source menus, an episode list, previous/next episode and an "up next" card near the end.
  Subtitles are added with their titles and your preferred language is selected; their size can be changed. Video-only
  streams (for example YouTube) are played with their separate audio track. A separate mpv window can be used instead
  (Settings).
- **Casting.** Send a stream to Google TV or Chromecast on your network. The app finds receivers with mDNS; you can also
  enter an address by hand in Settings. Pausing and seeking with the TV remote are reflected in the app.
- **Plugin repositories.** Add a repository by its GitHub URL, `repo.json` or `plugins.json`. Install, update and remove
  plugins from the Plugins screen, or install a single plugin from a `.jar` / `.cs3` file or URL.
- **Automatic plugin updates.** At startup, installed plugins are updated from your repositories when a newer `version`
  is published, and plugins added to a repository later are installed; plugins you removed stay removed (both can be
  turned off in Settings). An installed plugin that was dropped from its repository is marked on the Plugins screen.
- **Private repositories.** A GitHub token in Settings is used to read private plugin repositories. It is sent only to
  GitHub hosts.
- **Optional TMDB metadata.** With a TMDB key in Settings, a missing poster, backdrop, overview, year or rating is filled
  in from TMDB (only when the match is unambiguous; what the plugin provides always wins). Off by default.
- **Keyboard and screen readers.** Everything works with the keyboard (Tab, Enter/Space, Esc or Alt+Left to go back,
  Ctrl+F or `/` to search) with a visible focus ring, and controls carry labels for screen readers.
- **Cloudflare challenges.** Challenges are solved with your system browser (Edge, Chrome, Chromium or Brave). The
  browser starts off-screen and becomes visible only if the challenge is not passed automatically.
- **Privacy and censorship resistance.** Encrypted DNS (DNS over HTTPS: Cloudflare, Google or AdGuard), TLS ClientHello
  fragmentation (the first TLS record is split in the middle of the SNI, a common anti-DPI technique), and an optional
  SOCKS/HTTP proxy.
- **Domain tracking.** When a site moves to a new domain and leaves a redirect, Devuz follows it and updates the plugin's
  address.

## Installation

Installers and portable builds are published on [GitHub Releases](https://github.com/devadobe11-pixel/Devuz/releases) and [GitLab Releases](https://gitlab.com/devadobe11/devuz/-/releases), or you can build from source (see "Building from source" below).

| System | Package | Notes |
|---|---|---|
| Windows 10/11 | `.exe` or `.zip` (portable) | Per-user install or extract `Devuz-windows-x64.zip`. **mpv is bundled.** |
| macOS (M1–M4 Apple Silicon / Intel) | `Devuz-*-macos-arm64.dmg` (M-series) / `Devuz-*-macos-x64.dmg` (Intel) | Drag `Devuz.app` to Applications. Needs `mpv` (drag `mpv.app` from `mpv.io` to Applications, or `brew install mpv`). Unsigned: run `xattr -cr /Applications/Devuz.app` if blocked. |
| Debian / Ubuntu | `.deb` | `sudo apt install ./devuz_*_amd64.deb` (declares `mpv` as a dependency) |
| Fedora | `.rpm` | `sudo dnf install ./devuz-*.x86_64.rpm` (requires `mpv`, via RPM Fusion on Fedora) |
| Flatpak (Linux) | `devuz-linux-x64.flatpak` | `flatpak install --user ./devuz-linux-x64.flatpak` and `flatpak run com.devuz.Devuz` |
| Other Linux | `devuz-linux-x64.tar.gz` | Extract and launch the `bin/Devuz` executable. Install `mpv` with your package manager. |
| Android Phone & Android TV | `Devuz.apk` | Sideload on Android 8.0+ (`minSdk 26`). Adaptive Touch UI on phones and Leanback D-pad UI on Android TV. |

Windows and macOS packages are not code-signed: on Windows, choose **More info → Run anyway** if SmartScreen prompts; on macOS, drag `Devuz.app` to `/Applications` and run `xattr -cr /Applications/Devuz.app` if Gatekeeper reports it is damaged or blocked. On this fork, upstream automatic self-updates are disabled by default so custom fixes are not overwritten.

On macOS, either download **`mpv.app`** from [mpv.io/installation](https://mpv.io/installation/) and drag it into **Applications**, or run `brew install mpv`; on Linux, install `mpv` with your package manager (`sudo apt install mpv`). Downloading HLS streams needs `ffmpeg` on `PATH`. Cloudflare solving needs Edge, Chrome, Chromium or Brave.

Data is stored in `%APPDATA%\Seyir` on Windows, `~/Library/Application Support/Seyir` on macOS, and `~/.local/share/seyir` on Linux (settings, history, cache, `seyir.log`). Downloads go to `~/Downloads/Seyir`.

## First run

Devuz ships with no plugins and no built-in repository address. On first launch the home screen shows a text field:
paste the address of any CloudStream or Devuz plugin repository and press **Add and install** ("Ekle ve kur" in the Turkish interface) to browse and select plugins. The
**Open the plugins screen** link ("Eklentiler ekranını aç") takes you to the Plugins screen instead. You can add a
repository later from **Plugins (Eklentiler) -> Repositories (Depolar) -> paste a URL**. Example:

```
https://github.com/<user>/<repo>
```

What you can paste:

- **A GitHub repository address** (`https://github.com/<user>/<repo>`). Devuz looks for the repository list in this
  order: `builds/repo.json` on the `builds` branch, then `repo.json` on `master` or `main`, then `builds/plugins.json`.
- **A direct `repo.json` or `plugins.json` URL.**
- **A single plugin URL** ending in `.jar` or `.cs3`.
- **A file on disk**, with **Install from file** on the Plugins screen.

If the repository is private, enter a GitHub token in Settings first. The token is sent only to GitHub hosts.

## How it works

```
plugin repository (GitHub "builds" branch: repo.json, plugins.json, <Name>.jar)
        |  install / update (Plugins screen)
        v
%APPDATA%\Seyir\plugins\*.jar           each jar has a manifest.json (entry class, version)
        |  PluginLoader: one URLClassLoader per plugin
        v
core
  |- android/*, com/lagradost/*   look-alike Android and CloudStream classes
  |                               (plugins compile and run on the JVM without Android)
  |- net/                         TLS record splitting, DoH, proxy, Cloudflare handling
  |- relay/                       local relay: playlist rewriting, headers, CONNECT tunnel, LAN gate for casting
  |- player/                      mpv process and IPC (position, subtitles, embedded player state)
  |- cast/                        Google Cast discovery and protocol
  |- browser/                     Cloudflare solver over the Chrome DevTools Protocol
  `- DomainTracker                follows site moves
        |
        v
app (Compose Desktop)   /   cli (command-line test tool)
```

Playback pipeline: a plugin finds a link, the link is registered with the local relay, and mpv opens
`http://127.0.0.1:<port>/...`. The relay makes every upstream request with the app's own HTTP client (DoH, ClientHello
fragmentation, Cloudflare handling) and the headers the plugin asked for, rewrites HLS playlists, and serves segments disguised as `.png` as `.ts`. If a segment
server answers 403, the relay retries once with the master playlist as the `Referer`, like a browser player would.
Casting uses a separate LAN listener of the same relay that accepts only GET/HEAD/OPTIONS for the current session.

## Building from source

Requirements: JDK 21 (Gradle finds or downloads it through its toolchain) and git.

```bash
./gradlew :app:run                  # run the app
./gradlew :app:createDistributable  # app image under app/build/compose/binaries/main/app
./gradlew :app:packageMsi :app:packageExe        # Windows packages
./gradlew :app:packageDmg                         # macOS package (on macOS)
./gradlew :app:packageDeb :app:packageRpm        # Linux packages (on Linux)
./gradlew -PincludeTv=true :tv:assembleRelease    # Android Phone & TV APK
./gradlew :core:test                # unit tests (add -PmanualTests for tests that need network or windows)
```

For the Windows packages, download the bundled mpv first with `powershell -File scripts/fetch-mpv.ps1`. Releases are
built and published locally to GitLab Releases with `pwsh scripts/release.ps1 -Version <x.y.z> -NotesFile <notes.md>`; the app
verifies Windows updates against `SHA256SUMS-windows.txt` (plus `SHA256SUMS.sig` when present). The version lives in `gradle.properties` (`seyirVersion`).

To run the tests before every push, enable the repository hook once: `git config core.hooksPath .githooks`
(it runs `scripts/verify.sh`; `scripts/verify.ps1` does the same on Windows).

### Command-line tool

The `cli` module loads plugins without the UI and is the quickest way to test a plugin.

```bash
./gradlew :cli:installDist
cli/build/install/cli/bin/cli list                                  # providers of the installed plugins
cli/build/install/cli/bin/cli home   "Kanal D"                     # first home-page rows
cli/build/install/cli/bin/cli search DMax usta                      # search one provider
cli/build/install/cli/bin/cli load   DMax <series-url>              # details and episode list
cli/build/install/cli/bin/cli links  DMax <episode-data>            # video links
cli/build/install/cli/bin/cli probe  "Kanal D" "uzak şehir"         # search -> details -> links (-> mpv)
cli/build/install/cli/bin/cli fetch  <url> [referer]                # raw page, to see what a site really returns
cli/build/install/cli/bin/cli cast-scan                             # list Google Cast receivers on the network
cli/build/install/cli/bin/cli cs3    <in.cs3> <out.jar>             # convert a CloudStream .cs3 (experimental)
cli/build/install/cli/bin/cli compat <plugin.jar|plugin.cs3>        # static check: would it run in Devuz? (runs no plugin code)
```

By default the CLI loads the plugins installed by the app. Use `-Dseyir.plugins=<dir>` to load a directory of jars, for
example `-Dseyir.plugins=<plugin repo>/build/repo` for a plugin repository you built yourself. With `-Dseyir.play=<seconds>` and `-Dseyir.mpv=<path>`, `probe` plays
the best three links silently in mpv and prints `OYNATMA OK` or `OYNATMA HATA` (playback OK / failed).

On Windows use `cli.bat`. Options are passed through `JAVA_OPTS`:

| Option | Meaning |
|---|---|
| `-Dseyir.plugins=<dir>` | Directory with plugin jars (default: the app's plugin directory) |
| `-Dseyir.log=debug` | Show plugin logs (`verbose/debug/info/warn/error`) |
| `-Dseyir.cloudflare=true` | Solve Cloudflare challenges with the system browser |
| `-Dseyir.fragment=false` | Turn off ClientHello splitting |
| `-Dseyir.doh=false` | Use system DNS instead of DoH |
| `-Dseyir.proxy=socks5://127.0.0.1:40000` | Proxy (for example Cloudflare WARP in proxy mode) |
| `-Dseyir.data=<dir>` | Data directory |
| `-Dseyir.play=<s>` / `-Dseyir.mpv=<path>` | Play-test duration for `probe` / path to mpv |

## Writing plugins

Plugins use the CloudStream plugin API, so a CloudStream plugin can usually be ported by copying its folder and
removing Android-only code.

- Step-by-step porting guide: [docs/porting-cloudstream-plugins.md](docs/porting-cloudstream-plugins.md)
- Ready-to-build starter project with a working example (Kanal D): [plugin-template/](plugin-template/)

After a change to the compatibility layer that plugins can see, run `./gradlew syncPluginTemplate`. It copies the API jar
(`seyir-api.jar`), the version catalog and the Gradle wrapper into `plugin-template/` and, with
`-PpluginRepoDir=<folder>`, into a plugin repository of your own.

## Project layout

```
shared/           multiplatform Watch Party protocol, DNS/TLS network helpers, repository & update models
core/             plugin loader, Android/CloudStream look-alikes, network, relay, mpv, Cast, Cloudflare solver
app/              Compose Desktop application (screens, library, downloads, plugin manager, Watch Party)
tv/               Android Phone + Android TV application (ExoPlayer, PiP, D-pad rail, Watch Party, repo shortcodes)
cli/              command-line test tool
plugin-template/  starter project for new plugins (example: KanalD)
docs/             porting guide
packaging/linux/  Docker build for the Linux packages
scripts/          fetch-mpv.ps1 (downloads the mpv bundled in the Windows package)
```

## Known limitations

- Plugins depend on the websites they read. When a website changes, a plugin can stop working until its author
  publishes an update; Devuz installs plugin updates from the repositories you added automatically.
- Servers that are unreachable from your network need a proxy (set one in Settings).
- Devuz contains no content and no site code. What plugins access, and whether that content is licensed, is the
  responsibility of the plugin author and the user; Devuz only provides the player and the plugin system.

## Support

Devuz is free, open-source software (GPL-3.0). Donations are completely optional and never forced — if this build helped you, a small tip buys me a coffee and supports updates:

- **Maintainer:** [`devadobe11`](https://gitlab.com/devadobe11) (`gitlab.com/devadobe11/devuz`)
- **Discord Community:** [discord.gg/YgZBDUe8v6](https://discord.gg/YgZBDUe8v6) (support, Watch Party rooms, beta testing)
- **USDT (BEP-20):** `0x02fe87a21993220c9b6de6a19c6fd29c314739b3`
- **USDT (TRC-20):** `TECtDAZ94c5yBGW2oAaUMCspRejdvkbHLZ`
- **LTC:** `LUdxvLQvND2j6uNQZxy1dTYriVbh9GNusr`

## Credits

- [Seyir](https://github.com/fatihozpolat/seyir) (`fatihozpolat`): the original upstream application that Devuz forks.
- [CloudStream](https://github.com/recloudstream/cloudstream) (recloudstream): the plugin API and `library-jvm`.
- [mpv](https://mpv.io): playback.
- [Inter](https://rsms.me/inter/) (SIL OFL 1.1): the interface font.

## License

Devuz is licensed under the GNU General Public License v3.0 (see [LICENSE](LICENSE)). Third-party components and their
licenses are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
