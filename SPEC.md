# Flux Foldable Keyboard — Complete Product & Technical Specification

**Version:** 1.0.0  
**Package Name:** `com.flux.foldakey`  
**Platforms:** Android 11+ (API 30+, target API 36/37) + Cloudflare Workers (D1 + KV)

---

## 1. Product Vision & Core Pillars

**Flux Foldable Keyboard** is an Android Input Method Editor (IME) engineered specifically for foldable smartphones (Samsung Galaxy Z Fold, Google Pixel Fold, OnePlus Open, etc.) and Android tablets, without compromising the single-screen folded typing experience.

### Core Pillars
1. **Dual-Posture Intelligence**
   - **Folded / Narrow Mode**: A fast, clean, ergonomic full-width keyboard with full local predictive typing, autocorrect, swipe-backspace, spacebar trackpad, emoji/symbols, and clipboard history.
   - **Unfolded / Tablet Mode**: An innovative **Radial Thumb-Arc Split Keyboard** — two independent curved thumb pads anchored to the left and right edges of the screen around each thumb's natural pivot point. Keys follow concentric arcs for minimal thumb travel, while the entire center region between the pads remains transparent and passes touch events straight through to the underlying app.
2. **Hyper-Customizability & Personal Setups**
   - Every visual and geometric parameter — key width/height, inter-key gaps, corner radius, borders, radial pivot height, arc radii, angular sweep, per-key X/Y offset/scale/color/action, typography, opacity, and color palettes — is customizable and saveable as named **Personal Setups (Profiles)**.
   - Users can maintain multiple setups (e.g., *Daily Driver*, *Coding Split*, *One-Handed Night OLED*, *Tablet Wide Arc*) and switch between them instantaneously.
3. **Per-Thumb Gestures, Macros, Scripting & Android Intents**
   - Independent Left Thumb and Right Thumb gesture recognizers detect directional flicks, edge swipes, curved arc sweeps, double-tap flicks, and simultaneous two-thumb chords.
   - Each gesture (or custom key tap/long-press) can trigger:
     - Single keys & hardware modifier combinations (`Ctrl+C`, `Ctrl+V`, `Ctrl+Z`, arrows, layer switches).
     - Multi-step **Macros** (ordered text, keycode, cursor, clipboard, and delay actions).
     - Sandboxed **Flux Scripts** (programmable scripting engine supporting text/selection/clipboard manipulation, regex, variables, control flow, date/time/UUID generation, and HTTP webhooks).
     - **Android Intents** (launch apps, open deep links/URLs, fire broadcasts, or trigger system shortcuts).
4. **Cloudflare Workers Sync (D1 + KV)**
   - Self-hostable, zero-third-party-auth sync backend deployed on Cloudflare Workers using D1 (structured metadata, revision history, device registry, optimistic locking) and KV (low-latency edge snapshots).
   - Authenticated via a user-generated **Sync Key / Passphrase** with client-derived PBKDF2/SHA-256 credentials and optional client-side AES-256-GCM payload encryption.

---

## 2. System Architecture

```
┌──────────────────────────────────────────────────────────────────────────────┐
│                          ANDROID DEVICE (com.flux.foldakey)                  │
│                                                                              │
│  ┌────────────────────────────────────┐   ┌───────────────────────────────┐  │
│  │     FluxInputMethodService (IME)   │   │  Flux Studio (Compose UI App) │  │
│  │  • PostureMonitor (WindowManager)  │   │  • Setup Wizard & Live Tester │  │
│  │  • FoldedKeyboardView              │   │  • Personal Setup Manager     │  │
│  │  • RadialThumbArcContainerView     │   │  • Visual Layout Customizer   │  │
│  │    ├─ Left RadialThumbPadView      │   │  • Theme & Color Studio       │  │
│  │    ├─ Right RadialThumbPadView     │   │  • Gesture / Macro / Script   │  │
│  │    └─ Floating Suggestion Pill     │   │    Lab + Live Sandbox         │  │
│  │  • TOUCHABLE_INSETS_REGION Engine  │   │  • Predictive & Dict Settings │  │
│  │  • DualThumbGestureDetector        │   │  • Sync & Conflict Resolver   │  │
│  └───────────────┬────────────────────┘   └───────────────┬───────────────┘  │
│                  │                                        │                  │
│                  ▼                                        ▼                  │
│  ┌────────────────────────────────────────────────────────────────────────┐  │
│  │                        Shared Domain & Engines                         │  │
│  │  • SetupRepository (JSON persistence + StateFlow + Import/Export)      │  │
│  │  • PredictiveTypingEngine (Trie + Damerau-Levenshtein + Bigrams)       │  │
│  │  • FluxScriptEngine (Lexer/Parser/AST Sandbox + Macros + Intents)      │  │
│  │  • ClipboardHistoryStore & PersonalDictionaryStore                     │  │
│  │  • SyncClient + WorkManager Background Sync + AES-GCM Crypto           │  │
│  └───────────────────────────────────┬────────────────────────────────────┘  │
└──────────────────────────────────────┼───────────────────────────────────────┘
                                       │ HTTPS + Sync Key HMAC/Bearer Token
                                       ▼
┌──────────────────────────────────────────────────────────────────────────────┐
│                     CLOUDFLARE WORKERS SYNC BACKEND (worker/)                │
│                                                                              │
│  • Router & Auth Middleware (Workspace ID + PBKDF2 Token Verification)       │
│  • Optimistic Concurrency Control (revision numbers + HTTP 409 conflict)     │
│  • Cloudflare D1: workspaces, revisions, devices, audit timestamps           │
│  • Cloudflare KV: latest active setup bundle cache + revision snapshots       │
└──────────────────────────────────────────────────────────────────────────────┘
```

---

## 3. Posture Detection & Dual-Mode Switching

### 3.1 Automatic Posture Classification
`PostureMonitor` determines the active posture (`FOLDED` vs `UNFOLDED`) using:
1. **Jetpack WindowManager (`WindowInfoTracker`)**: Monitors `FoldingFeature` state (`HALF_OPENED`, `FLAT`) and orientation (`VERTICAL` book fold vs `HORIZONTAL` tabletop fold).
2. **Display Metrics Fallback (Tablets & Emulators)**: Computes shortest screen width (`swDp`) and aspect ratio.
   - If `FoldingFeature` is present with `state == FLAT` or `HALF_OPENED` and `screenWidthDp >= thresholdDp` (default `560dp`, user-configurable), posture = `UNFOLDED`.
   - If no hinge is present (tablet or unfolded emulator) and `screenWidthDp >= thresholdDp`, posture = `UNFOLDED`.
   - Otherwise, posture = `FOLDED`.
3. **Manual Override**: Users can select `AUTO`, `FORCE_FOLDED`, or `FORCE_UNFOLDED` in settings or via a quick toggle key/gesture so single-screen phones can still test/use split radial pads and foldables can force full-width typing when desired.

---

## 4. Folded Mode Specification

When folded, Flux operates as a fast, comfortable, standard full-width keyboard:
- **Layout Layers**:
  - `ALPHA` (QWERTY default, customizable per-key, optional number row).
  - `SYMBOLS_1` (numbers, punctuation, currency, brackets).
  - `SYMBOLS_2` (math symbols, arrows, extended punctuation).
  - `EMOJI` (categorized quick emoji picker grid).
  - `CLIPBOARD` (in-keyboard recent clipboard items with pin/clear).
- **Predictive Typing & Autocorrect**:
  - Top suggestion strip displaying 3 ranked candidates (left, center bolded autocorrect target, right).
  - Bundled local frequency dictionary (~3,500+ high-frequency English words + common contractions + tech vocabulary) indexed in a memory-efficient prefix Trie.
  - Personal Dictionary (auto-learns committed user words & custom shortcuts).
  - Bigram next-word prediction table for common English word transitions.
  - **Autocorrect Engine**: Combines prefix completion + Damerau-Levenshtein edit distance (max distance 2) weighted by QWERTY key spatial proximity (adjacent key transposition/substitution penalized less than distant keys).
  - **Smart Backspace Undo**: Pressing backspace immediately after an automatic correction reverts the autocorrected word back to the raw typed text.
- **Ergonomic Gestures in Folded Mode**:
  - **Spacebar Cursor Trackpad**: Slide left/right on the spacebar to scrub the text cursor character-by-character.
  - **Swipe-Backspace**: Slide left from Backspace to select/delete whole words smoothly.
  - **Long-Press Secondary Characters**: Every alpha key displays its secondary symbol sub-label and commits it on long-press (customizable per key).
  - **Double-Tap Shift**: Locks Caps Lock; double-tap Space inserts `. ` (configurable).

---

## 5. Unfolded Mode: Radial Thumb-Arc Pads & Touch Pass-Through

### 5.1 Geometric Model (Polar Thumb-Arc Layout)
When holding a foldable phone or tablet with two hands, each thumb naturally pivots from the lower-outer corner/edge of the palm and sweeps out concentric circular arcs.

For each pad (`LEFT` anchored at `x = 0`, `RIGHT` anchored at `x = screenWidth`):
- **Thumb Pivot Point**:
  - Left Pivot: `(pivotX_L, pivotY)` where `pivotX_L = -pivotInsetPx` (slightly off-edge so arcs gently curve across the thumb's reach zone) and `pivotY = screenHeight * verticalAnchorRatio` (default `0.72`, customizable from `0.35` to `0.92`, plus draggable live anchor handle on the pad edge!).
  - Right Pivot: `(screenWidth + pivotInsetPx, pivotY)` — exact horizontal mirror!
- **Concentric Rings**:
  - Each side contains 3 primary radial rings + an inner/bottom **Thumb Action Cluster** (Space/Enter/Backspace/Shift/Layer/Gesture Hub):
    - **Ring 0 (Outer Ring, farthest comfortable thumb sweep)**: e.g. Left `[Q, W, E, R, T]` / Right `[Y, U, I, O, P]` (or customizable ring radii).
    - **Ring 1 (Home Ring, zero-effort resting arc)**: Left `[A, S, D, F, G]` / Right `[H, J, K, L, ;]`
    - **Ring 2 (Inner Ring, tucked thumb arc)**: Left `[Z, X, C, V, B]` / Right `[N, M, ,, ., /]`
    - **Thumb Cluster Arc (Bottom-inner rim)**:
      - Left Thumb Cluster: `[Shift, Sym/123, Gesture/Macro Pad, Space]`
      - Right Thumb Cluster: `[Space, Backspace, Enter, Emoji/Clip]`
- **Exact Polar-to-Cartesian Key Placement**:
  For ring $r$ with radius $R_r = R_{\text{inner}} + r \cdot (\text{ringThickness} + \text{ringGap})$ and key index $i \in [0, N_r - 1]$:
  $$\theta_i = \theta_{\text{start},r} + \frac{i + 0.5}{N_r} \cdot \Delta\theta_r$$
  - Left pad angles sweep from top-right to bottom-right around the left-edge pivot ($\theta \in [-68^\circ, +32^\circ]$, customizable).
  - Right pad mirrors symmetrically ($\theta' = 180^\circ - \theta$).
  - Key shapes are rendered as **true annular sectors (curved arc tiles)** with rounded corners, configurable angular gap (`angularGapDeg`) and radial gap (`radialGapDp`), OR switchable to **Circular/Pill keys placed along the arc**, OR **Split Ergonomic Columnar Grid** — all selectable per setup!
  - Hit-testing uses exact polar coordinates $(d, \theta)$ from the nearest pad pivot (plus per-key custom X/Y/scale override bounding checks), yielding crisp, forgiving thumb accuracy even at high speed.

### 5.2 Transparent Center Touch Pass-Through (`TOUCHABLE_INSETS_REGION`)
A defining UX advantage of Flux's unfolded design:
- The IME window fills the display overlay height without pushing the underlying app into a cramped strip.
- In `FluxInputMethodService.onComputeInsets(outInsets)`:
  - When in `UNFOLDED` mode with `touchPassThrough = true`:
    - `outInsets.contentTopInsets = rootHeight` (so the app behind does not get resized/squished unless the user switches to bottom-docked mode).
    - `outInsets.visibleTopInsets = rootHeight`
    - `outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION`
    - `outInsets.touchableRegion` is set to the exact `android.graphics.Region` union of:
      1. Left Radial Pad bounding arc polygon / padded rect
      2. Right Radial Pad bounding arc polygon / padded rect
      3. Floating compact Prediction/Toolbar Pill (only when visible)
  - Every touch outside those exact regions passes seamlessly through to the underlying app (scrolling articles, tapping chat messages, clicking code lines, panning canvases) while the left and right thumb pads stay docked and ready!
- **Quick Collapse / Reposition**: Each pad includes a subtle outer-edge grip handle: drag vertically to slide both pads up/down the screen edges to match how you're holding the device, or tap the collapse chip to tuck the pads neatly away.

---

## 6. Per-Thumb Gestures, Macros, Scripting & Android Intents

### 6.1 Gesture Recognition Model
Each side (`LEFT_THUMB` and `RIGHT_THUMB`) runs an independent multi-touch gesture recognizer alongside key typing:
- **Gesture Activation Modes** (configurable per setup):
  1. **Dedicated Thumb Gesture Zone / Hub** on each pad (zero accidental triggers while typing) — swipe in any of 8 directions (`UP`, `DOWN`, `LEFT`, `RIGHT`, `UP_LEFT`, `UP_RIGHT`, `DOWN_LEFT`, `DOWN_RIGHT`), tap, or trace a clockwise/counter-clockwise arc!
  2. **Long-Swipe Across Any Key** (if finger travels > configurable threshold e.g. `64dp` quickly across a pad, it upgrades from key tap to a directional thumb gesture with visual trail feedback!).
  3. **Two-Thumb Chords**: Simultaneous gestures on both left & right thumbs (e.g. Left Swipe In + Right Swipe In = Paste & Format; Left Swipe Up + Right Swipe Up = Undo; Left Swipe Down + Right Swipe Down = Hide Keyboard).
- **Visual Gesture HUD**: While dragging a thumb gesture, an animated luminous trail renders in the theme's `gestureTrailColor` and a floating translucent HUD badge displays the bound action name (e.g., `L-UP → Ctrl+Z (Undo)` or `R-LEFT → Wrap Markdown Code`) before release. Pulling back to the origin cancels the gesture cleanly.

### 6.2 Action Target Types
Any gesture (or custom key override) binds to a `TriggerAction`:
1. **`KeyAction`**: Commit text, send Android `KeyEvent` keycode, send modifier combination (`Ctrl`, `Alt`, `Shift`, `Meta` + keycode), switch keyboard layer, toggle posture, open clipboard, move cursor, or trigger voice/IME picker.
2. **`MacroAction`**: Ordered list of `MacroStep` items:
   - `InsertText(text)`
   - `SendKey(keyCode, metaState)`
   - `MoveCursor(delta)`
   - `SelectWord` / `SelectAll`
   - `Copy` / `Cut` / `Paste`
   - `DeleteChars(count)`
   - `Delay(ms)` (capped at safe limit)
   - `SwitchLayer(layerId)`
3. **`ScriptAction`**: Executes a user-authored **Flux Script** in the built-in sandboxed `FluxScriptEngine`.
4. **`IntentAction`**: Dispatches a configured Android `Intent`:
   - `LAUNCH_APP` (by package name)
   - `VIEW_URI` (open URL or deep link e.g. `https://...`, `obsidian://...`, `tel:...`)
   - `CUSTOM_INTENT` (action string, optional URI data, category, package, and string/int/bool extras, supporting template placeholders like `{{selection}}` and `{{clipboard}}`!)
   - `BROADCAST` (send local/explicit broadcast intent, e.g. Tasker/automation triggers).

### 6.3 Flux Script Engine (`FluxScriptEngine`)
A lightweight, deterministic, zero-external-JVM-reflection scripting language designed specifically for keyboard automation:
- **Syntax**: Clean JavaScript/Kotlin-familiar syntax supporting:
  - Variables: `let x = "hello";`
  - Primitives: Strings (single/double quoted with escapes), Numbers (Double/Int), Booleans, Lists `[a, b]`, Maps `{k: v}`, `null`.
  - Operators: `+`, `-`, `*`, `/`, `%`, `==`, `!=`, `<`, `<=`, `>`, `>=`, `&&`, `||`, `!`.
  - Control flow: `if (...) { ... } else { ... }`, `while (...) { ... }`, `for (item in list) { ... }`.
  - User functions: `fn wrap(s, tag) { return "<" + tag + ">" + s + "</" + tag + ">"; }`.
- **Built-in Standard Library**:
  - **Editor / IME**: `insert(text)`, `replaceSelection(text)`, `getSelection()`, `deleteBefore(n)`, `deleteAfter(n)`, `moveCursor(delta)`, `selectAll()`, `key(name)`, `combo(mods, key)`, `switchLayer(name)`
  - **Clipboard**: `getClipboard()`, `setClipboard(text)`
  - **Text & Regex**: `len(x)`, `upper(s)`, `lower(s)`, `title(s)`, `trim(s)`, `replace(s, from, to)`, `regexReplace(s, pattern, replacement)`, `split(s, delim)`, `join(list, delim)`, `substr(s, start, end)`, `contains(s, sub)`, `startsWith(s, pre)`
  - **System / Data**: `now(format)`, `uuid()`, `randInt(min, max)`, `toast(msg)`, `sleep(ms)`
  - **Network (Async Safe)**: `httpGet(url, headersMap)`, `httpPost(url, body, headersMap)` (runs off-main-thread with configurable timeout & opt-in permission toggle)
  - **Android Intents**: `launchApp(packageName)`, `openUrl(url)`, `sendIntent(action, uri, extrasMap)`
- **Safety Sandbox**:
  - Hard execution step limit (e.g., 5,000 AST operations) and wall-clock timeout (5 seconds) prevent infinite loops from ever freezing the IME.
  - Scripts run on a coroutine dispatcher (`Dispatchers.IO` for network, marshaling `InputConnection` calls safely to `Dispatchers.Main`).
  - Built-in template scripts included out-of-the-box:
    - *Insert ISO Timestamp*
    - *Wrap Selection in Backticks / Markdown Code Block*
    - *Toggle Selection Case (lower → Title → UPPER)*
    - *Paste & Strip URL Tracking Params*
    - *Generate UUID v4*
    - *Send Selection to Webhook*
    - *Open Selection as Web Search Intent*

---

## 7. Complete Customization & Personal Setup Data Model

Every user configuration is stored inside a versioned, JSON-serializable `FluxSetup` object:

- **`FluxSetup`**:
  - `id: String` (UUID)
  - `name: String`
  - `description: String`
  - `updatedAt: Long` (epoch ms)
  - `schemaVersion: Int` (`1`)
  - `posturePolicy: PosturePolicy` (`AUTO`, `FORCE_FOLDED`, `FORCE_UNFOLDED`, `unfoldThresholdDp: Int = 560`)
  - `foldedConfig: FoldedLayoutConfig`:
    - `keyHeightDp: Float` (36–72)
    - `horizontalGapDp: Float` (0–12)
    - `verticalGapDp: Float` (0–14)
    - `sidePaddingDp: Float` (0–24)
    - `bottomPaddingDp: Float` (0–40)
    - `cornerRadiusDp: Float` (0–24)
    - `showNumberRow: Boolean`
    - `showSubLabels: Boolean`
    - `fontSizeSp: Float`
    - `keyOverrides: Map<String, KeyOverride>`
  - `unfoldedConfig: UnfoldedLayoutConfig`:
    - `style: UnfoldedStyle` (`RADIAL_ARC`, `RADIAL_PILLS`, `SPLIT_GRID`)
    - `touchPassThrough: Boolean` (default `true`)
    - `dockMode: DockMode` (`FLOATING_EDGES`, `BOTTOM_DOCKED`)
    - `verticalAnchorRatio: Float` (0.35–0.92, default `0.74`)
    - `innerRadiusDp: Float` (56–140, default `84`)
    - `ringThicknessDp: Float` (38–68, default `50`)
    - `ringGapDp: Float` (2–16, default `6`)
    - `angularGapDeg: Float` (1.0–8.0, default `2.5`)
    - `sweepAngleDeg: Float` (75–135, default `104`)
    - `startAngleDeg: Float` (-82 to -20, default `-62`)
    - `pivotInsetDp: Float` (-10 to 40, default `12`)
    - `keyCornerRadiusDp: Float` (4–24, default `12`)
    - `padScale: Float` (0.75–1.30, default `1.0`)
    - `splitCenterGapDp: Float` (for `SPLIT_GRID` / bottom-docked fallback)
    - `showGestureHub: Boolean` (default `true`)
    - `padOpacity: Float` (0.35–1.0, default `0.94`)
    - `fontSizeSp: Float`
    - `keyOverrides: Map<String, KeyOverride>`
  - `theme: FluxTheme`:
    - `presetId: String`
    - `surfaceColorHex`, `padBackdropHex`, `keyFillHex`, `keyPressedHex`, `modifierKeyFillHex`, `accentColorHex`, `textColorHex`, `subLabelColorHex`, `borderColorHex`, `gestureTrailHex`, `suggestionBarHex`
    - `borderWidthDp: Float`
    - `keyElevationDp: Float`
    - `keyOpacity: Float`
  - `typingConfig: TypingConfig`:
    - `predictiveEnabled: Boolean`
    - `autocorrectEnabled: Boolean`
    - `autocorrectAggressiveness: Float` (0.0–1.0)
    - `autoCapitalize: Boolean`
    - `doubleSpacePeriod: Boolean`
    - `hapticEnabled: Boolean`
    - `hapticDurationMs: Int`
    - `soundEnabled: Boolean`
    - `clipboardHistoryEnabled: Boolean`
    - `spacebarTrackpadEnabled: Boolean`
    - `swipeBackspaceEnabled: Boolean`
  - `gestures: GestureConfig`:
    - `enableSwipeAcrossPad: Boolean`
    - `swipeThresholdDp: Float` (default `58`)
    - `showGestureTrail: Boolean`
    - `allowNetworkInScripts: Boolean`
    - `allowIntentsInScripts: Boolean`
    - `bindings: List<GestureBinding>` (hand: `LEFT` | `RIGHT` | `BOTH`, gestureType, label, action)
  - `macros: List<MacroDefinition>`
  - `scripts: List<ScriptDefinition>`
  - `intents: List<IntentDefinition>`

- **`KeyOverride`** (per-key customization for both folded & unfolded layouts!):
  - `keyId: String`
  - `customLabel: String?`
  - `customSubLabel: String?`
  - `offsetXDp: Float`
  - `offsetYDp: Float`
  - `widthScale: Float`
  - `heightScale: Float`
  - `customFillHex: String?`
  - `customTextHex: String?`
  - `customTapAction: TriggerAction?`
  - `customLongPressAction: TriggerAction?`

---

## 8. Cloudflare Workers Sync Backend Specification (`worker/`)

### 8.1 Zero-Friction Sync Key Authentication & Security
- Users generate (or type) a personal **Sync Key** (e.g., `flux-7k9m-p2vx-84qt-n3wb` or any high-entropy passphrase).
- On the client:
  1. `workspaceId = hex(SHA-256("flux:workspace:" + syncKey)).slice(0, 32)` (identifies the storage namespace without ever transmitting the raw sync key).
  2. `authToken = base64url(PBKDF2-HMAC-SHA256(syncKey, salt="flux:auth:" + workspaceId, iterations=100000, len=32))`.
  3. Optional End-to-End Encryption (`e2eEnabled`): `encKey = PBKDF2-HMAC-SHA256(syncKey, salt="flux:e2e:" + workspaceId)` encrypts the JSON bundle with `AES-256-GCM` before upload so Cloudflare KV/D1 only sees opaque ciphertext.
- On the Cloudflare Worker:
  - First authenticated `PUT` for a new `workspaceId` stores `SHA-256(authToken)` in D1 (`workspaces.auth_hash`).
  - Subsequent requests verify `timingSafeEqual(SHA-256(providedToken), storedAuthHash)` — returning `401 Unauthorized` on mismatch.

### 8.2 Storage Design (D1 + KV Hybrid)
- **Cloudflare D1 (`FLUX_DB`)**:
  - `workspaces (workspace_id TEXT PRIMARY KEY, auth_hash TEXT NOT NULL, current_revision INTEGER NOT NULL, active_setup_id TEXT, encrypted INTEGER NOT NULL DEFAULT 0, updated_at INTEGER NOT NULL, created_at INTEGER NOT NULL)`
  - `revisions (workspace_id TEXT NOT NULL, revision INTEGER NOT NULL, checksum TEXT NOT NULL, device_id TEXT NOT NULL, device_name TEXT NOT NULL, summary TEXT, size_bytes INTEGER NOT NULL, created_at INTEGER NOT NULL, PRIMARY KEY (workspace_id, revision))`
  - `devices (workspace_id TEXT NOT NULL, device_id TEXT NOT NULL, device_name TEXT NOT NULL, last_seen_at INTEGER NOT NULL, last_revision INTEGER NOT NULL, PRIMARY KEY (workspace_id, device_id))`
- **Cloudflare KV (`FLUX_KV`)**:
  - `ws:{workspaceId}:latest` — fast edge-cached active `SyncBundle` payload + metadata headers.
  - `ws:{workspaceId}:rev:{revision}` — immutable revision snapshot (retaining latest 25 revisions per workspace, older ones pruned automatically).

### 8.3 REST API Endpoints
| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/health` | Health check (`status`, `version`, `d1`, `kv`). |
| `GET` | `/v1/sync/status` | Returns current server `revision`, `checksum`, `updatedAt`, `deviceCount`, `encrypted` (fast check before downloading full payload). |
| `GET` | `/v1/sync/bundle` | Downloads latest `SyncBundle` (supports `If-None-Match` / `ETag` returning `304 Not Modified`). |
| `PUT` | `/v1/sync/bundle` | Uploads updated `SyncBundle` with `baseRevision` for optimistic concurrency. Returns `200` + new `revision`, or `409 Conflict` with latest server bundle metadata if `baseRevision != currentRevision` (unless `force=true`). |
| `GET` | `/v1/sync/revisions` | Lists recent revision history (revision #, timestamp, device name, summary, checksum). |
| `GET` | `/v1/sync/revisions/:rev` | Downloads a specific historical revision snapshot for rollback/restore. |
| `POST` | `/v1/sync/revisions/:rev/restore` | Promotes a historical snapshot to a new latest revision. |
| `GET` | `/v1/sync/devices` | Lists synced devices for this Sync Key. |
| `DELETE` | `/v1/sync/workspace` | Permanently deletes all synced data (D1 + KV) for the authenticated Sync Key. |

### 8.4 Conflict Resolution on Android
When `PUT /v1/sync/bundle` returns `409 Conflict`:
1. Client fetches remote bundle and presents three clean resolution actions in the Sync UI:
   - **Smart Merge (Recommended)**: Merges setups by `setup.id` keeping the newest `updatedAt` per setup, uniting personal dictionary words, macros, and scripts cleanly, then pushes as `revision + 1`.
   - **Keep Local (Force Push)**: Overwrites remote with local bundle (`force=true`).
   - **Take Remote**: Replaces local bundle with server version.

---

## 9. Repository Layout

```
foldakey/
├── SPEC.md                          # This complete technical specification
├── README.md                        # Setup, build, ADB install & Cloudflare deploy guide
├── worker/                          # Cloudflare Workers Sync Server (TypeScript)
│   ├── package.json
│   ├── tsconfig.json
│   ├── wrangler.toml
│   ├── migrations/
│   │   └── 0001_init.sql            # Cloudflare D1 schema
│   ├── src/
│   │   ├── index.ts                 # Worker entrypoint & CORS/routing
│   │   ├── types.ts                 # Shared API & Env types
│   │   ├── auth.ts                  # Timing-safe token verification & validation
│   │   └── syncService.ts           # D1 + KV sync, revisions, conflict logic
│   └── test/
│       └── sync.test.ts             # Automated full API + D1/KV test suite
└── android/                         # Android IME + Companion Studio App (Kotlin + Compose)
    ├── settings.gradle.kts
    ├── build.gradle.kts
    ├── gradle.properties
    ├── gradlew / gradlew.bat
    └── app/
        ├── build.gradle.kts
        └── src/
            ├── main/
            │   ├── AndroidManifest.xml
            │   ├── res/
            │   │   ├── xml/method.xml
            │   │   ├── values/strings.xml, themes.xml
            │   │   └── raw/english_dictionary.txt
            │   └── java/com/flux/foldakey/
            │       ├── FluxApplication.kt
            │       ├── model/       # Setup, Layout, Theme, Gesture, Macro, Script, Sync models
            │       ├── data/        # SetupRepository, Presets, ClipboardStore, DictionaryStore
            │       ├── prediction/  # Trie, Autocorrect, Bigrams, PredictiveEngine
            │       ├── script/      # FluxScriptEngine (Lexer/Parser/VM), MacroRunner, IntentRunner
            │       ├── ime/         # FluxInputMethodService, PostureMonitor, FoldedKeyboardView,
            │       │                # RadialThumbArcView, DualThumbGestureEngine, KeyboardLayouts
            │       ├── sync/        # SyncCrypto, CloudflareSyncClient, SyncManager, SyncWorker
            │       └── ui/          # Compose Studio (Dashboard, Setups, LayoutStudio, ThemeStudio,
            │                        # GestureScriptLab, TypingSettings, SyncScreen)
            └── test/                # JUnit unit tests (prediction, radial math, scripts, gestures, sync)
```
