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
4. **Two-tier in-memory decryption:**
   - **Standard notes** unlock after app-open biometric / PBKDF2 PIN auth.
   - **Vault notes** stay redacted until a nearby paired device passes the BLE
     handshake (or you enter your optional independent vault recovery passphrase).
   - Keys are zeroed in memory when locking or backgrounding, `FLAG_SECURE`
     blocks screenshots/recents previews, and Android cloud/device backups are
     disabled.

## Project layout

```
io.github.debugjeff.deaddrop/
├── crypto/    HKDF rolling keys, HMAC challenge-response, PBKDF2 PIN hashing, AES-256-GCM note cipher
├── security/  AndroidKeyStore cipher, throttled PIN store, biometrics, in-memory VaultKeyManager
├── data/      Room database (notes + paired devices), encrypted repositories
├── pairing/   QR pairing URI protocol, pure-ZXing QR generator, CameraX + ZXing scanner
├── ble/       BLE GATT Beacon Server (Prover) and Proximity Scanner/Client (Verifier)
└── ui/        Obsidian + emerald-teal Compose UI (Splash, Onboarding, Auth, Notes, Editor, Devices, Settings)
```

## Building

Requires Android 13 (SDK 33) or newer and JDK 21.

```sh
./gradlew testDebugUnitTest
./gradlew lintDebug assembleDebug
```

For signed release builds (Play Store / GitHub Releases / F-Droid reproducible builds),
provide `keystore.properties` (git-ignored) or `DEADDROP_KEYSTORE_*` environment variables
and run `./gradlew assembleRelease`.

## License

MIT, see [LICENSE](LICENSE).
