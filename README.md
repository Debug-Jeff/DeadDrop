# DeadDrop

A proximity-encrypted notes app for Android. Notes are encrypted at rest and only
decrypt when a paired trusted device — another phone, later a desktop companion —
is nearby, verified with a cryptographic challenge-response handshake rather than
raw Bluetooth signal strength.

No accounts, no cloud, no passwords. Trust is established once, out of band
(QR code), between devices you own.

## Why not just "is a device nearby"?

BLE signal strength (RSSI) alone is not a security boundary — it's noisy and can
be spoofed with a directional antenna or a relay attack ("something is
broadcasting nearby" isn't the same as "the paired device is provably present").
So in DeadDrop, proximity only *triggers* an unlock attempt. The actual boundary
is cryptographic:

1. **Pairing (once, in person):** devices exchange a random 256-bit root secret
   via QR code. It is never transmitted again.
2. **Rolling key derivation:** both devices independently derive a fresh
   session key from the root secret for the current time window (HKDF-Expand,
   HMAC-SHA256), the same shape TOTP codes use. Nothing is negotiated over the
   air — each side just computes the same value locally.
3. **Challenge-response handshake:** when BLE detects the paired device, one
   side sends a random nonce; the other responds with `HMAC(currentKey, nonce)`.
   A match proves the peer holds the same root secret *right now*, not just
   that something is broadcasting.
4. **In-memory only:** a successful handshake unlocks a session key held in
   RAM. Notes stay encrypted on disk always.

See [`crypto/RollingKeyDerivation.kt`](app/src/main/java/io/github/debugjeff/deaddrop/crypto/RollingKeyDerivation.kt)
and [`crypto/HandshakeProtocol.kt`](app/src/main/java/io/github/debugjeff/deaddrop/crypto/HandshakeProtocol.kt)
for the implementation, and their unit tests for a worked example of the
handshake round-trip.

## Status

Early scaffolding. Crypto primitives (key derivation + handshake) are
implemented and unit tested. UI, BLE transport, pairing flow, and encrypted
storage are not yet built.

## Planned architecture

```
io.github.debugjeff.deaddrop/
├── crypto/       rolling key derivation, handshake protocol (done)
├── ble/          BLE advertising/scanning, proximity monitoring
├── pairing/      QR generation/scanning for one-time root secret exchange
├── data/         Room entities/DAO, encrypted note repository
└── ui/           splash, auth, notes list/editor, settings, profile
```

- **Auth:** biometric unlock (BiometricPrompt) gates the local Keystore-backed
  root secret; proximity-gated notes additionally require a successful BLE
  handshake, with a manual passphrase as a secondary fallback when no paired
  device is in range.
- **Storage:** notes encrypted at rest via Android Keystore-backed keys, Room
  for local persistence. No network layer — everything is local or
  device-to-device over BLE.
- **Desktop companion (later):** shares the crypto layer so laptop pairing
  works the same way as phone-to-phone.

## Building

Android Studio, or from the command line:

```bash
./gradlew testDebugUnitTest   # crypto unit tests
./gradlew assembleDebug
```

Requires min SDK 31 (Android 12), since that's when the modern
`BLUETOOTH_SCAN`/`BLUETOOTH_CONNECT` runtime permission model was introduced.

## License

MIT — see [LICENSE](LICENSE).
