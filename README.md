# Flux Foldable Keyboard

A deeply customizable Android Input Method Editor (IME) engineered for **foldable smartphones** and **tablets**, backed by a self-hostable **Cloudflare Workers (D1 + KV)** sync server.

See [SPEC.md](SPEC.md) for the complete architecture and feature specification.

---

## Key Features

- **Folded Mode (Standard Full-Width IME)**:
  - Smooth, familiar typing with full local predictive suggestions, keyboard-proximity Damerau-Levenshtein autocorrect (with instant Backspace undo), bigram next-word prediction, number/symbol/emoji layers, clipboard history, spacebar cursor trackpad, and swipe-backspace word delete.
- **Unfolded Mode (Radial Thumb-Arc Split Pads + Touch Pass-Through)**:
  - Left and right curved thumb-arc pads hug the left & right edges of the display around each thumb's natural pivot for minimal travel.
  - True **transparent center touch pass-through** (`InputMethodService.Insets.TOUCHABLE_INSETS_REGION`): scroll, tap, and interact with the app between the pads without squishing app viewports.
  - Switchable between **Radial Arc**, **Radial Pills**, and **Split Grid** layouts, plus live draggable outer-edge vertical thumb height handles.
- **Hyper-Customizability & Personal Setups**:
  - Save unlimited personal setups (`FluxSetup`) customizing key sizes, gaps, corner radius, arc radii, sweep angles, vertical anchor height, opacity, 11 theme color tokens, and **per-key overrides** (label, X/Y offset, width/height scale, custom fill color).
  - JSON Import/Export and built-in presets (*Radial Arc Pro*, *Coder OLED Pills*, *Tablet Split Grid*).
- **Per-Thumb Gestures, Macros, Flux Scripts & Android Intents**:
  - Independent Left Thumb, Right Thumb, and Simultaneous Two-Thumb Chord gestures with luminous gesture trails & live HUD preview.
  - Built-in sandboxed **Flux Script Engine** (`insert`, `replaceSelection`, `getSelection`, `getClipboard`, `regexReplace`, `now`, `uuid`, `httpGet`, `httpPost`, `launchApp`, `openUrl`, `sendIntent`) with a live Sandbox Runner inside Flux Studio.
- **Cloudflare Workers Sync (D1 + KV)**:
  - Zero-third-party-auth **Sync Key / Passphrase** authentication with PBKDF2-HMAC-SHA256 key derivation and optional **AES-256-GCM** client-side end-to-end encryption.
  - Optimistic concurrency control (`409 Conflict` detection with one-tap **Smart Merge**, **Keep Local**, or **Take Remote**), multi-device tracking, and cloud revision history with one-tap restore.

---

## Project Structure

- `SPEC.md` — Detailed product & technical specification.
- `android/` — Android IME + Jetpack Compose Companion Studio (`com.flux.foldakey`).
- `worker/` — Cloudflare Workers TypeScript sync backend (D1 + KV + Vitest suite).

---

## Quick Start

### 1. Deploy the Cloudflare Workers Sync Server

```bash
cd worker
npm install

# Copy the example Wrangler config and create Cloudflare D1 database and KV namespace
cp wrangler.toml.example wrangler.toml
npx wrangler d1 create flux-sync-db
npx wrangler kv namespace create FLUX_KV

# Update database_id and kv id in worker/wrangler.toml (gitignored), then migrate & deploy:
npm run d1:migrate:remote
npm run deploy
```

Run local Worker tests & typechecks:
```bash
cd worker
npm run typecheck
npm test
```

### 2. Build & Install the Android App

```bash
cd android
cp local.properties.example local.properties
# Edit android/local.properties with your sdk.dir and optional flux.sync.workerUrl
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Then open **Flux Foldable Keyboard** on your device:
1. Tap **Enable in Settings** → toggle on **Flux Foldable Keyboard**.
2. Tap **Choose Keyboard** → select **Flux Foldable Keyboard**.
3. Open the **Sync** tab → enter your deployed Worker URL (`https://flux-keyboard-sync.<subdomain>.workers.dev`) and tap **Generate Key** → **Sync Now**.
