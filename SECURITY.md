# DeadDrop Security Model

DeadDrop is a **zero-network, local-only encrypted notes vault** for Android 13+ (API 33+) with two cryptographic tiers: **Standard** notes (gated by app biometric/PIN) and **Vault** notes (gated by Bluetooth Low Energy proximity proof to a paired companion device or an optional recovery passphrase).

## 1. Zero-Network & Surface Hardening
- **No `INTERNET` permission:** DeadDrop declares zero network permissions and includes zero cloud SDKs, analytics, crash reporters, or Google Play Services (100% F-Droid compatible).
- **Screen & Recents protection:** `MainActivity` sets `WindowManager.LayoutParams.FLAG_SECURE` to block screenshots, screen recording, and task-switcher thumbnails.
- **Backup exclusion:** `android:allowBackup="false"` with explicit exclude-all `backup_rules.xml` and `data_extraction_rules.xml` prevents Android Auto Backup and device-to-device cable transfers from copying encrypted stores or preferences.
- **RAM-only drafts:** Unsaved note edits live exclusively in process RAM (`InMemoryNoteDraft`) and are never written to Android `SavedStateHandle` / `Bundle` parcels.

## 2. Cryptographic Primitives & Key Hierarchy
| Layer | Primitive | Notes |
| --- | --- | --- |
| Note fields (`title`, `content`, `tags`) | **AES-256-GCM** (`NoPadding`, 128-bit tag) | Fresh random 96-bit IV per field per save; distinct AAD (`deaddrop-note-title`, `deaddrop-note-content`, `deaddrop-note-tags`) prevents cross-field ciphertext swapping. |
| Standard note key | 256-bit random AES key | Wrapped at rest via `AndroidKeyStore` (`KeystoreAesCipher`); loaded into RAM only after biometric/PIN authentication and zeroed on lock. |
| Vault master key | 256-bit random AES key | Never stored plaintext; wrapped independently for each paired companion device (`HKDF-Expand` over shared `rootSecret`) and/or optional vault recovery passphrase (`PBKDF2-HMAC-SHA256`, 600,000 iterations). |
| App PIN | **PBKDF2-HMAC-SHA256** (600,000 iterations, 16-byte random salt) | Hash and salt are encrypted at rest via `AndroidKeyStore`; progressive lockout cooldown (30s → 5m after 5 wrong tries) + optional auto-wipe after 10 wrong attempts. |
| BLE Proximity Proof | **HKDF-Expand** 30s rolling keys + **HMAC-SHA256** challenge-response | 256-bit shared `rootSecret` exchanged once out-of-band via QR code; verifier sends a 16-byte pairing ID + 32-byte random nonce over GATT (MTU ≥ 100) and checks HMAC under windows `W`, `W-1`, `W+1`. |
| Offline Backup (`.deaddrop`) | **PBKDF2-HMAC-SHA256** (600,000 iterations) + **AES-256-GCM** | Magic header `DDVB` + version + iterations + 16-byte salt authenticated as GCM AAD to prevent KDF downgrade or tampering. |

## 3. Vault Key Lifecycle Invariants
- **No silent key overwrite:** Adding a companion device or setting/rotating a recovery passphrase when a vault already exists requires the existing vault key to be unlocked in memory first (`VaultLockedException` otherwise).
- **Race-free locking:** A monotonic `sessionGeneration` counter ensures an in-flight PBKDF2 derivation or BLE handshake cannot write decrypted keys back into RAM if `lockVault()` or `lockAll()` ran concurrently.
- **No accidental lockout on revoke:** Revoking the last paired device when no recovery passphrase is configured is blocked unless the user explicitly sets a passphrase first or chooses a full wipe.
- **Encrypted tags:** Note tags are encrypted with the note's own tier key (`standardKey` or `vaultKey`). Locked vault notes never leak titles, bodies, or tags in list/search/filter views.

## 4. Reporting Vulnerabilities
Please report security issues privately via GitHub Security Advisories on `Debug-Jeff/DeadDrop`.
