# DeadDrop

A proximity-encrypted notes app for Android. Notes stay encrypted at rest and
only unlock when a device you trust is nearby, verified through a
cryptographic handshake rather than just Bluetooth signal strength.

No accounts, no cloud, no passwords. Trust is set up once between devices you
own, in person.

## How it works

Bluetooth signal strength alone isn't a real security boundary, it can be
faked or relayed. So proximity only triggers an unlock attempt. The actual
check is cryptographic: paired devices share a secret once during setup,
then independently derive short-lived keys and run a challenge-response
handshake to prove they're both still holding that secret. A note only
decrypts in memory after a successful handshake. It's never stored
unencrypted on disk.

## Status

Early days. The core handshake logic is in place and tested. UI, device
pairing, Bluetooth transport, and encrypted note storage are still being
built.

## Project layout

```
io.github.debugjeff.deaddrop/
├── crypto/   key derivation and handshake logic
├── ble/      Bluetooth scanning and proximity monitoring
├── pairing/  QR based device pairing
├── data/     local encrypted storage
└── ui/       app screens
```

## Building

Android Studio, or from the command line:

```
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

Requires Android 12 (SDK 31) or newer.

## License

MIT, see LICENSE.
