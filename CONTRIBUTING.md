# Contributing to ORCA

Thank you for helping improve **ORCA**!

## Development Setup
1. Install JDK 17, Android SDK, NDK `27.3.13750724`, CMake `3.22.1`, and Rust (`cargo` + `cargo-ndk`).
2. Add Android Rust targets:
   ```bash
   rustup target add aarch64-linux-android armv7-linux-androideabi
   cargo install cargo-ndk
   ```
3. Run tests and verification before submitting a PR:
   ```bash
   cargo test --manifest-path rust-audio-core/Cargo.toml
   ./gradlew assembleDebug
   ```

## Guidelines
- Keep Rust DSP logic lock-free on the real-time audio path (`no allocations`, `f64` biquad coefficient math, `f32` processing).
- Never bypass signature or SHA-256 verification inside `UpdateManager` / `UpdateVerification`.
- Ensure UI work maintains Safe Blur / Reduced Shaders compatibility cleanly.
- All contributions are licensed under GPL-3.0.
