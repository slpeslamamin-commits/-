# RABTI – Phase P0 Technical Review & Verification Log

**Project:** RABTI – رابطي (`com.aistudio.rabti.kqmxzv`, namespace `com.example`)  
**Owner:** SLP / ESLAM AMIN  
**Scope:** Phase P0 ONLY (Security Hardening & Release Stabilization)  
**Backend:** Firebase Only (project `gen-lang-client-0910245422`, named Firestore DB `ai-studio-android-88491682-6609-4362-98ae-1aad75f2149e`)

---

## Restore Points & Backup Integrity

| Point | Path | Archive SHA-256 | Status |
|---|---|---|---|
| **Original Pre-P0 Backup** (DO NOT MODIFY) | `/tmp/rabti_p0_backup_20261223T135048Z` | `rabti_pre_p0_source_20261223T135048Z.tar.gz`: `855fda6ab828f735990b1cb452dc211c63c620099342b4e4eaba799473867d09` / `rabti_updated.original.zip`: `7c3c97a174198332fc80afa3698c31075e0a7755a97a80af90684a8ddedbf57f` | Intact / Unmodified |
| **Post-Group-1 / Pre-Group-2 Restore Point** | `/tmp/rabti_p0_restore_post_group1_20261223T135917Z` | `00fdf3783645994c5a9bc8c8b5ab6c43b0e8789c9bba3bf6291fcedc7aad2af0` | Intact / Unmodified |

---

## 1. DNS Rebinding & SSRF Limitations (Mandatory Note)

- Pre-flight resolution using `InetAddress.getAllByName(host)` inside `WebhookSecurityValidator` (`app/src/main/java/com/example/data/GrowthRepository.kt`) does **NOT** provide complete protection against DNS Rebinding.
- A **TOCTOU (Time-of-Check to Time-of-Use)** race window exists between pre-flight `InetAddress.getAllByName(host)` and the actual DNS resolution/socket connection performed independently inside `HttpsURLConnection`.
- The current client-side Webhook hardening **must NOT** be described as complete SSRF protection.
- Complete SSRF and DNS Rebinding protection requires a **trusted server-side proxy** (e.g., Cloud Function / backend egress proxy) with socket-level IP pinning and egress firewall rules. This is explicitly deferred to **P2**.
- **No Cloud Function, backend proxy, or new server infrastructure is implemented in P0.**

---

## 2. IPv6 & NAT64 Validation Review (`WebhookSecurityValidator`)

| Address Form / Prefix | RFC | Status in `GrowthRepository.kt` | Notes |
|---|---|---|---|
| IPv4-mapped IPv6 (`::ffff:0:0/96`) | RFC 4291 | **COVERED** | Unwraps trailing 4 bytes and validates via `isDisallowedIpv4`. |
| IPv4-compatible IPv6 (`::0.0.0.0/96`) | RFC 4291 (deprecated) | **COVERED** | Unwraps trailing 4 bytes and validates via `isDisallowedIpv4`; also blocks `::` and `::1`. |
| NAT64 Well-Known Prefix (`64:ff9b::/96`) | RFC 6052 | **COVERED** | Unwraps trailing 4 bytes and validates via `isDisallowedIpv4`. |
| **NAT64 Local-Use Prefix (`64:ff9b:1::/48`)** | **RFC 8215** | **GAP IDENTIFIED — AWAITING APPROVAL** | Currently **not** matched in `isDisallowedIpv6`. Not modified yet per addendum instructions; requires separate approval before editing `GrowthRepository.kt`. |
| Private / ULA / Link-local / Site-local / Multicast / Doc / Discard (`fc00::/7`, `fe80::/10`, `fec0::/10`, `ff00::/8`, `2001:db8::/32`, `100::/64`) | Multiple | **COVERED** | Blocked explicitly plus JVM `InetAddress` flags (`isAnyLocalAddress`, `isLoopbackAddress`, `isLinkLocalAddress`, `isSiteLocalAddress`, `isMulticastAddress`). |
| Network-specific / carrier custom NAT64 prefixes (`/32`, `/40`, `/48`, `/56`, `/64`, `/96` from ISP allocations) | RFC 6052 | **LIMITATION (NOT STATICALLY DETECTABLE)** | Not all NAT64 networks use `64:ff9b::/96` or `64:ff9b:1::/48`. Client-side static byte checks cannot identify arbitrary ISP-assigned NAT64 prefixes without OS/network-specific DNS64 prefix discovery and testing on real NAT64 carrier networks. |
| 6to4 (`2002::/16`) and Teredo (`2001:0000::/32`) | RFC 7526 / RFC 4380 | **NOT EXPLICITLY UNWRAPPED** | Documented as an additional gap if legacy transition tunnels are encountered. |

### Proposed Patch (Pending Separate User Approval — NOT Applied Yet)
- **File:** `app/src/main/java/com/example/data/GrowthRepository.kt` (`WebhookSecurityValidator.isDisallowedIpv6`)
- **Reason:** Close the proven gap where RFC 8215 NAT64 Local-Use Prefix (`64:ff9b:1::/48`) addresses pass `isDisallowedIpv6` without blocking private/local NAT64 translation targets.
- **Proposed change (block the entire RFC 8215 local-use prefix because its internal layout for embedded IPv4 is site-specific):**
  ```kotlin
  val isNat64LocalUse = b0 == 0x00 && b1 == 0x64 && b2 == 0xFF && b3 == 0x9B &&
      (bytes[4].toInt() and 0xFF) == 0x00 && (bytes[5].toInt() and 0xFF) == 0x01
  if (isNat64LocalUse) return true // 64:ff9b:1::/48 (RFC 8215 local-use NAT64)
  ```
- **Why block rather than unwrap:** RFC 8215 `64:ff9b:1::/48` allows operators to choose `/56`, `/64`, `/96`, etc. sub-prefixes internally, so embedded IPv4 bytes cannot be reliably extracted at a fixed offset.

---

## 3. Existing Webhook Compatibility & Error Surfacing (Group 2)

Behavioral changes introduced by Group 2:
1. **`http://` URLs rejected** (HTTPS only).
2. **Direct IP literals rejected** (IPv4, IPv6, numeric, hex).
3. **Local/internal hostnames rejected** (`localhost`, `*.local`, `*.internal`, `*.localhost`, `*.home.arpa`).
4. **HTTP redirects (`300..399`) rejected** without following (`instanceFollowRedirects = false`).
5. **URLs longer than 500 characters rejected** rather than silently truncated.

### Legacy Config Detection & User Feedback (No Silent Failure)
- **On Save (`GrowthViewModel.saveAutomationConfig`, lines 576–588):** Calls `GrowthRepository.saveAutomationConfig` -> `WebhookSecurityValidator.validateUrlSyntax(cleanUrl)` (for non-empty URLs). On failure, emits `err.message` directly to `_messages` (Snackbar flow). No UI redesign or new screen added.
- **On Dispatch (`GrowthViewModel.sendWebhookForPost`, lines 525–546):** Calls `GrowthRepository.sendCrossPostWebhook` -> `WebhookSecurityValidator.dispatchWebhookPost`. On failure (legacy `http://`, IP literal, internal host, private DNS IP, or `300..399` redirect), emits `err.message` directly to `_messages` and does **NOT** call `markWebhookSent`.
- **Exact error messages returned:**
  - `Webhook URL must use https:// only.`
  - `Webhook URL must not contain embedded credentials.`
  - `Direct IPv6 webhook hosts are not allowed.`
  - `Local or internal webhook hostnames are not allowed.`
  - `Webhook host must be a valid public domain name.`
  - `Webhook URL exceeds maximum length of 500 characters.`
  - `Webhook host resolved to a disallowed IP address.`
  - `Webhook redirects are not allowed (HTTP <code>)`
  - `Webhook returned HTTP <code>`

---

## 4. Test Evidence Classification (Strict Separation)

| Category | Tests | Result | Notes |
|---|---|---|---|
| **Local Firestore Emulator Rules Tests** | `firestore.test.js` (9 suites against `127.0.0.1:8085`) | **PASS (9/9)** | Simulated local emulator only; NOT deployed to live Cloud. |
| **JVM Unit Tests (pure logic + mocked DNS/HTTPS)** | `WebhookSecurityTest.kt` (via `./gradlew :app:testDebugUnitTest`) | **PASS** (see addendum test run below) | Uses injected `dnsResolver` and `FakeHttpsURLConnection`/`FakePlainHttpURLConnection`. Does NOT perform real network/TLS/DNS queries. |
| **Full Android Debug Compile Check** | `compile_applet` (Group 2) | **PASS** | Compiles Kotlin/Compose/resources into APK; does NOT test runtime execution. |
| **Real Network / External Webhook Integration Tests** | Live Zapier / Make / n8n HTTPS endpoints | **NOT RUN** | External network calls not run in isolated build environment. |
| **Real Android Device / Carrier NAT64 / DNS64 Tests** | Physical device on IPv6-only / NAT64 carrier networks (including custom ISP prefixes & `64:ff9b:1::/48`) | **NOT RUN** | No Android emulator/ADB/physical carrier NAT64 environment is available. |
| **Backend Proxy / Socket-level IP Pinning Tests** | Server-side SSRF & DNS Rebinding protection | **NOT RUN (Deferred to P2)** | Requires server-side backend infrastructure outside P0 scope. |
| **Live Cloud Firestore Rules Deployment** | Production rules deployment | **NOT RUN** | Intentionally blocked until P0 completion (especially Group 4 `{uid}_pending` alignment) and explicit owner authorization. |

---

## 5. Scope & Phase Tracking
- **Group 1 (Firestore Security Rules):** Completed locally (`firestore.rules`, `firestore.test.js`). **Not deployed.**
- **Group 2 (Webhook Security):** Completed locally (`GrowthRepository.kt`, `WebhookSecurityTest.kt`).
- **Temporary contract gap remaining:** `SubscriptionRepository.kt` still uses `.add(data)` until **Group 4** updates it to `{uid}_pending`.
- **Group 3 (Android Release Security):** Not started yet — awaiting separate confirmation on the proposed RFC 8215 `64:ff9b:1::/48` patch in `GrowthRepository.kt`.
- **Group 4 / P1 / P2 / P3:** Not started and not authorized.
