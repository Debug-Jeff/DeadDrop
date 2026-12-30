# DeadDrop

A proximity-encrypted notes app for Android. Notes stay encrypted at rest with
AES-256-GCM, and vault-tier notes only decrypt in memory when a device you trust
is nearby — verified through a cryptographic BLE challenge-response handshake
rather than Bluetooth signal strength alone.

No accounts, no cloud, no proprietary Play Services (F-Droid friendly). Trust is
set up once between devices you own, in person via QR code.

## How it works

Bluetooth signal strength alone isn't a real security boundary — it can be faked
or relayed. So BLE discovery only triggers an unlock attempt. The actual check
is cryptographic:

1. **In-person QR pairing:** Two devices exchange a one-time 256-bit `rootSecret`
   (`deaddrop://pair?v=1&...`) and display a 4-group SHA-256 fingerprint to confirm
   visually.
2. **Rolling session keys:** Both devices independently derive 30-second session
   keys via HKDF-Expand (`RollingKeyDerivation`) without ever transmitting keys.
3. **BLE GATT challenge-response:** The vault phone connects over BLE GATT,
   sends a fresh 32-byte random nonce, and verifies the companion device's
   HMAC-SHA256 response in constant time (`HandshakeProtocol`).
4. **Two-tier in-memory decryption & encrypted tags:**
   - **Standard notes** unlock after app-open biometric / PBKDF2 PIN auth.
   - **Vault notes** stay redacted until a nearby paired device passes the BLE
     handshake (or you enter your optional independent vault recovery passphrase).
   - **Encrypted `#tags`** are encrypted under each note's own tier key with
     per-field AAD — locked vault notes never leak titles, bodies, or tags.
   - **Configurable auto-lock & panic wipe:** Choose Immediate, 1m, 5m, 15m, or
     Manual lock timers, plus optional automatic wipe after 10 wrong PIN entries.
   - **Offline encrypted backups (`.deaddrop`):** Export and restore authenticated
     AES-256-GCM + PBKDF2-HMAC-SHA256 archives via Android SAF without cloud access.
   - Keys are zeroed in memory on lock, `FLAG_SECURE` blocks screenshots/recents
     previews, and Android cloud/device backups are disabled. See [SECURITY.md](SECURITY.md).

## Project layout

```
io.github.debugjeff.deaddrop/
├── crypto/    HKDF rolling keys, HMAC challenge-response, PBKDF2 PIN hashing, AES-256-GCM cipher, TagCodec, VaultBackupCodec
├── security/  AndroidKeyStore cipher, throttled PIN store + panic wipe, biometrics, in-memory VaultKeyManager
├── data/      Room database v3 (notes + encrypted tags + paired devices), encrypted repositories
├── pairing/   QR pairing URI protocol, pure-ZXing QR generator, CameraX + ZXing scanner
├── ble/       BLE GATT Beacon Server (Prover) and Proximity Scanner/Client (Verifier)
└── ui/        Obsidian + emerald-teal Compose UI (Splash, Visual Onboarding, Auth, Notes/Tags, Editor, Devices/Radar, Settings)
```

## Building

Requires Android 13 (SDK 33) or newer and JDK 21.

```sh
./gradlew testDebugUnitTest
./gradlew lintDebug assembleDebug
```

For signed release builds (Play Store / GitHub Releases / F-Droid reproducible builds),
provide `keystore.properties` (git-ignored) or `DEADDROP_KEYSTORE_*` environment variables
and run `./gradlew assembleRelease`. F-Droid store metadata lives under
`fastlane/metadata/android/en-US/`.

## License

MIT, see [LICENSE](LICENSE).
