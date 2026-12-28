# Security Policy

## Reporting a Vulnerability
If you discover a security issue in **ORCA** (for example involving update signature/checksum verification, WebView session isolation, USB permission handling, or native memory safety in `rust-audio-core`), please open a private security advisory on GitHub rather than disclosing exploit details publicly.

## Signing Key Handling
- Release signing keys (`*.jks`, `keystore.properties`) are **never** committed to the repository.
- Official releases published under `https://github.com/hexcrest/ORCA-Music/releases` include `SHA256SUMS.txt`, and ORCA verifies both SHA-256 checksums and matching APK signing certificates prior to installation.
