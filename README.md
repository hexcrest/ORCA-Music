<p align="center">
  <img src="assets/logo.png" alt="ORCA Logo" width="160" />
</p>

<h1 align="center">ORCA</h1>

<p align="center">
  <strong>Bit-Perfect Android Audiophile Player · Rust 10-Band Parametric EQ · Word-Synced Kinetic Lyrics</strong>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android%20(minSdk%2024%20%E2%86%92%20target%2035)-0A84FF?style=for-the-badge" alt="Platform Android" />
  <img src="https://img.shields.io/badge/Audio%20Core-Rust%20f64%2F32--bit%20Float-E45B26?style=for-the-badge" alt="Rust Audio Core" />
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose%20Frosted%20Glass-7C3AED?style=for-the-badge" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/License-GPL--3.0-22C55E?style=for-the-badge" alt="GPL-3.0" />
</p>

---

## Highlights

- **Liquid Frosted Glass & High-Refresh Motion:** Smooth 60/120 Hz transitions, Spotify Canvas backdrop support, frosted home-screen widgets, adaptive monochrome launcher icon, and **Safe Blur / Reduced Shaders** compatibility toggle.
- **Rust Native Audio & DSP Engine (`rust-audio-core/`):**
  - Lock-free 32-bit float **10-Band Parametric EQ** (`LSC`, `PK`, `HSC`) with double-precision (`f64`) RBJ biquad coefficient math for full stability at 96 kHz / 192 kHz.
  - Preamp headroom control (`-6.0 dB` to `0.0 dB`) applied before Band 1 plus a gentle `tanh` soft limiter above `0.98` full scale.
  - **29 Built-In IEM Target Profiles** out of the box (Kefine Klean SV Silver/Black/Gold nozzles, KZ, CCA, Moondrop, Tangzu, 7Hz, Truthear, Simgot, Letshuoer, Kiwi Ears, BLON, QKZ, Sennheiser, ThieAudio) + Search & Brand Filters + *"Duplicate & Customize"* protection.
  - **Equalizer APO / Squig.link `.txt` AutoEQ Import & Export**.
- **True USB Exclusive Bit-Perfect Pipeline:**
  - Seamless switch in **Settings → Audio Output Mode** between **`Bit-Perfect USB Direct`** and **`Rust Parametric EQ / DSP Mode`**.
  - Priority cascade: Android 14+ `MIXER_BEHAVIOR_BIT_PERFECT` → Kernel Direct UAC 1/2 via `UsbManager` FD → Verified `AAudio` Exclusive → Honest fallback (`App Bit-Exact PCM (Android OS Mixer)`).
  - **Hardware USB DAC Feature Unit Volume Control** (`-72 dB` to `0 dB` in fine `1/256 dB` hardware steps) + interactive Audio Pipeline diagnostic sheet.
- **Word-Synced Lyrics & Resilient Streaming:**
  - Expressive & Midnight kinetic lyrics modes powered by a multi-provider fallback chain (**LRCLIB**, **SimpMusic** by exact track ID, **BetterLyrics**, **LyricsPlus**, **KuGou**, **Genius**, and more).
  - Native Lossless FLAC resolver alongside hardened YouTube Music stream resolution with per-network IPv4 trial-and-remember fallback.
- **Verified In-App GitHub Updater:**
  - Queries GitHub Releases (`hexcrest/ORCA-Music`), selects the optimal APK (`arm64-v8a` or `universal`), verifies **SHA-256 checksums** + **APK signing certificate match**, and triggers one-tap install.

---

## Building from Source

### Prerequisites
- **JDK 17** (`JAVA_HOME`)
- **Android SDK** (`compileSdk 36`, `targetSdk 35`, `minSdk 24`) & **NDK 27.3.13750724** + **CMake 3.22.1**
- **Rust & `cargo-ndk`** with targets:
  ```bash
  rustup target add aarch64-linux-android armv7-linux-androideabi
  cargo install cargo-ndk
  ```

### Test & Build
```bash
# 1. Run native Rust DSP & AutoEQ unit tests
cargo test --manifest-path rust-audio-core/Cargo.toml

# 2. Build Debug APK (compiles rust-audio-core via cargo-ndk automatically)
./gradlew assembleDebug

# 3. Build Signed Release APKs (requires keystore.properties + persistent keystore)
./gradlew assembleRelease
```

Copy `keystore.properties.example` to `keystore.properties` (gitignored) and point `storeFile` to a release keystore kept **outside** git.

---

## Credits & License

**ORCA** is licensed under the **GNU General Public License v3.0** (`LICENSE`).
ORCA is built upon and credits the following upstream GPL-3.0 open-source projects (see [`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md) for full details):
- **Obsidian Music** (`Varun7009/Obsidian-Music`) — Primary Jetpack Compose UI, Canvas/motion choreography, widgets, local/FLAC/YouTube player architecture, and word-synced lyrics rendering.
- **BitChord** (`TeamBitChord/BitChord`) — Direct UAC USB DAC transport, AAudio exclusive verification, hardware USB Feature Unit volume logic, SimpMusic lyrics provider, and per-network IPv4 YouTube stream resilience.
