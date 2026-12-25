# Icon Plugin & Companion Architecture Specification (v1)

**Status:** Implemented (v1)  
**Core App Package:** `com.creuzerm.thermalbanner` ([ThermalBannerPrinter](../../README.md))  
**Primary Companion Package:** `com.creuzerm.thermalbanner.icons` (separate repo: `https://github.com/creuzerm/ThermalBannerIcons`)

---

## 1. Overview & Design Invariants

Thermal Banner Printer is an Android system print driver first. Bundling tens of thousands of icons, SVG network fetchers, or on-device multimodal AI libraries directly inside the core print driver APK would bloat the binary, introduce `android.permission.INTERNET` to an offline-by-contract driver, and complicate releases.

This specification decouples **icon rendering & placement** (inside the core driver) from **icon discovery, fetching, caching, and optional AI inspection** (inside external plugin APKs):

1. **Zero-`INTERNET` Core Invariant:** `com.creuzerm.thermalbanner` MUST NEVER declare `android.permission.INTERNET`. All existing CI checks (`aapt2 dump permissions` gate in `.github/workflows/ci.yml`) remain enforced without modification.
2. **Open Plugin Ecosystem:** The core app discovers any installed icon plugin APK via Android `<queries>`, `ContentProvider`, and `Intent` contracts—never hardcoding a single private protocol. Both the official on-demand **Companion APK** (`ThermalBannerIcons`) and future **zero-`INTERNET` standalone offline Icon Pack APKs** implement the exact same contract.
3. **One-Click Obtainium Distribution:** Core surfaces an in-app **Icon Add-Ons** panel that detects installed plugins and offers one-tap **Get via Obtainium** deep links (`obtainium://app/<url-encoded-json>`), gracefully falling back to opening the GitHub Releases page in the browser if Obtainium is not installed.
4. **Immediate Zero-Plugin Baseline:** Even with zero plugins installed, users can import local `.svg` or `.png` icons directly via Android's Storage Access Framework (`ACTION_OPEN_DOCUMENT`).
5. **Strict Band-Memory & Zero-PII Guardrails:** Icons render inside the existing `256`-row vertical band streaming architecture (`< 4 MB` peak bitmap footprint even on 32 ft `3×` / `4×` Mega-Banners). All code, templates, and AI endpoint defaults must remain 100% free of personal data, hardcoded LAN IPs, or proprietary vendor trademarks.

---

## 2. System Architecture

```mermaid
flowchart LR
    subgraph Core["ThermalBannerPrinter Core APK (Zero INTERNET)"]
        Studio["Text Banner, Label Maker & Image/PDF Studios"]
        Render["Hybrid SVG/PNG Band Renderer (256-row streaming)"]
        LocalPicker["Built-in Local Picker (ACTION_OPEN_DOCUMENT)"]
        AddonsUI["Icon Add-Ons Panel & Obtainium Deep-Link Launcher"]
        CoreSan["Defense-in-Depth SVG Sanitizer"]
    end

    subgraph AndroidIPC["Android IPC & Deep-Link Boundary"]
        Queries["PackageManager &lt;queries&gt; + ACTION_ICON_PACK"]
        PickIntent["ACTION_PICK_ICON (Activity Result)"]
        Provider["ContentProvider (pack / icons / icon/id)"]
        ObtLink["obtainium://app/&lt;json&gt; (or GitHub fallback)"]
    end

    subgraph Companion["ThermalBannerIcons Companion APK (Separate Repo)"]
        FTS["Offline SQLite FTS4 Index (8 Libraries, 35,681 Icons)"]
        Fetcher["On-Demand HTTPS SVG Fetcher & LRU/Pinned Cache"]
        CompSan["Strict XML Allowlist Sanitizer & Thermal Heuristics"]
        AiReg["Optional Pluggable AI Inspector (Disabled by Default)"]
        LiteRT["On-Device LiteRT-LM Registry (Gemma 4 E2B / E4B / Custom .litertlm)"]
        LanEp["Optional User-Configured LAN Vision Endpoint (Ollama / OpenAI)"]
    end

    subgraph FuturePacks["Future Standalone Offline Pack APKs (Zero INTERNET)"]
        OfflinePack["Data-Only Icon Pack APKs (Bundled SVGs/Fonts)"]
    end

    Studio --> Render
    Studio --> LocalPicker --> CoreSan --> Render
    AddonsUI --> ObtLink
    AddonsUI --> Queries

    Studio --> PickIntent --> Companion
    Studio --> Provider --> Companion
    Queries --> Companion
    Queries --> FuturePacks
    Provider --> FuturePacks
    PickIntent --> FuturePacks

    FTS --> Fetcher --> CompSan --> Provider
    CompSan --> AiReg
    AiReg --> LiteRT
    AiReg --> LanEp
```

---

## 3. Open Android Icon Plugin Contract (v1)

### 3.1 Manifest `<queries>` & Discovery (`com.creuzerm.thermalbanner`)
To support Android 11+ (API 30+) package visibility without `QUERY_ALL_PACKAGES`, Core declares the following in `AndroidManifest.xml`:

```xml
<queries>
    <intent>
        <action android:name="com.creuzerm.thermalbanner.ACTION_ICON_PACK" />
    </intent>
    <intent>
        <action android:name="com.creuzerm.thermalbanner.ACTION_PICK_ICON" />
    </intent>
    <intent>
        <action android:name="android.intent.action.VIEW" />
        <data android:scheme="obtainium" />
    </intent>
</queries>
```

Any third-party or first-party icon plugin APK advertises its presence by declaring:
1. A `ContentProvider` (with `android:exported="true"` and `android:grantUriPermissions="true"`) carrying an `<intent-filter>` for `com.creuzerm.thermalbanner.ACTION_ICON_PACK` (or `<meta-data android:name="com.creuzerm.thermalbanner.ICON_PACK_AUTHORITY" android:value="..." />` on a discovery component).
2. Optional interactive picker `Activity` handling `com.creuzerm.thermalbanner.ACTION_PICK_ICON` (recommended for rich browsing, search, and AI-assisted theme lookup inside the Companion).

### 3.2 `ContentProvider` URI Contract

Every plugin provider exposes three read-only endpoints under its declared `authority`:

| Endpoint URI Pattern | Method | Purpose | Return Contract |
| :--- | :--- | :--- | :--- |
| `content://<authority>/pack` | `query` | Pack capability & manifest metadata | Single-row `Cursor` with columns: `pack_id`, `display_name`, `version`, `supports_svg` (`0`/`1`), `supports_png` (`0`/`1`), `requires_internet` (`0`/`1`), `icon_count` (`INTEGER`), `description` |
| `content://<authority>/icons?q=<query>&category=<cat>&library=<lib>&limit=<n>&offset=<off>` | `query` | Searchable / filterable icon listing | Multi-row `Cursor` with columns: `icon_id`, `display_name`, `source_library`, `category`, `tags`, `mime_type`, `author`, `license`, `source_url`, `recommended_invert` (`0`/`1`), `recommended_style` (`SOLID` \| `OUTLINE`), `preview_uri`, `content_uri` |
| `content://<authority>/icon/<id>?format=svg\|png&size=<px>` | `openFile` / `openAssetFile` / `getType` | Stream sanitized icon payload | Returns `ParcelFileDescriptor` / `AssetFileDescriptor` for `image/svg+xml` (preferred) or monochrome alpha `image/png` scaled to `size` px (`64..2048`, default `512`). |

**Security & URI Permissions:**
- Plugin `ContentProvider`s MUST be read-only (`insert`, `update`, `delete` throw `UnsupportedOperationException`).
- Any URI returned via `ACTION_PICK_ICON` or `content_uri` MUST grant `Intent.FLAG_GRANT_READ_URI_PERMISSION` or be readable via the exported read-only provider.
- Core copies the resolved icon payload into app-local job cache (`filesDir/icon_cache/<hash>.svg` or `.png`) upon selection so saved templates, print history, and background `PrintForegroundService` jobs remain self-contained and never break if a plugin updates.

### 3.3 Interactive Picker Intent (`ACTION_PICK_ICON`)

Core launches the plugin picker via `ActivityResultContracts.StartActivityForResult()`. On the plugin side, `MainActivity` checks `intent?.action == ACTION_PICK_ICON && callingActivity != null` so standalone launches offer **Share Icon** (`ACTION_SEND`) rather than closing with an unhandled `setResult`:

- **Request Intent Extras (Core → Plugin):**
  - `com.creuzerm.thermalbanner.extra.TARGET_SURFACE`: `"TEXT_BANNER"` | `"LABEL_MAKER"` | `"IMAGE_BANNER"`
  - `com.creuzerm.thermalbanner.extra.TARGET_DPI`: `Int` (e.g., `203` or `300`)
  - `com.creuzerm.thermalbanner.extra.PREFERRED_FORMAT`: `"image/svg+xml"` (default)
  - `com.creuzerm.thermalbanner.extra.CONTEXT_TEXT`: `String?` (optional banner/label/media context text used by plugins to seed regular keyword search for simple phrases or auto-trigger AI theme search for complex text when an AI backend is ready; excludes Wi-Fi passwords, street addresses, and generic camera filenames; banner and note text is cut to at most 8 words and 80 characters from its first line, leaves out any word holding a digit, `@` or a link, and stops at words such as "password", "PIN" or "Wi-Fi")
- **Context Extraction & Routing Rules:**
  - **Core extraction (`IconPluginContract.extract*ContextText`):** `TEXT_BANNER` passes trimmed banner text (`≤ 500` chars); `LABEL_MAKER` passes `title - subtitle` for QR/Code-128/Storage Bin, `"Wi-Fi"` + title (never passwords) for `WIFI_QR`, and `"mail shipping address"` (never personal addresses) for `ADDRESS`; `IMAGE_BANNER` extracts semantic filenames (`Summer_BBQ_Flyer.pdf` → `"Summer BBQ Flyer"`) while returning `null` for `IMG_*`, `PXL_*`, `DSC_*`, `Screenshot_*`, UUIDs, or `"Selected File"`.
  - **Plugin search routing (`IconSearchQueryHelper.planContextSeed`):** Short single-line phrases (`≤ 4` words, `≤ 40` chars, no bullets or sentence punctuation) auto-seed offline **Regular Search** immediately; complex multi-line, bulleted, or sentence text auto-triggers **AI Theme Search** only when an AI backend is configured and ready (no-op when AI is Off/unready).
- **Result Intent (`Activity.RESULT_OK`, Plugin → Core):**
  - `intent.data`: `content://<authority>/icon/<id>?format=svg` (or `image/png`) with `FLAG_GRANT_READ_URI_PERMISSION`.
  - `com.creuzerm.thermalbanner.extra.ICON_ID`: `String`
  - `com.creuzerm.thermalbanner.extra.DISPLAY_NAME`: `String`
  - `com.creuzerm.thermalbanner.extra.SOURCE_LIBRARY`: `String`
  - `com.creuzerm.thermalbanner.extra.AUTHOR`: `String?`
  - `com.creuzerm.thermalbanner.extra.LICENSE`: `String?`
  - `com.creuzerm.thermalbanner.extra.SOURCE_URL`: `String?`
  - `com.creuzerm.thermalbanner.extra.RECOMMENDED_INVERT`: `Boolean`
  - `com.creuzerm.thermalbanner.extra.RECOMMENDED_STYLE`: `"SOLID"` | `"OUTLINE"` | `"INVERT"`

### 3.4 Core Icon Add-Ons Panel & Obtainium Deep-Link Spec

Inside Core's Studio / Settings, an **Icon Add-Ons** sheet displays:
1. **Installed Plugins:** Live list discovered via `PackageManager` (`pack_id`, `display_name`, `version`, `icon_count`, offline/online indicator, and an **Open Picker** button).
2. **Available Add-Ons Directory (Curated Static Metadata):**
   - Initially lists **Thermal Banner Icons (Companion)** (`https://github.com/creuzerm/ThermalBannerIcons`) with description (*"30,000+ searchable icons across 8 libraries, on-demand SVG fetch, optional local Gemma 4 E2B printability inspector"*).
   - **Get via Obtainium** action constructs:
     ```text
     obtainium://app/<url-encoded-json>
     ```
     containing Obtainium's minimal JSON schema (`id`, `url`, `author`, `name`, `additionalSettings` for universal APK matching).
   - Core checks `PackageManager.resolveActivity` for the `obtainium://` `ACTION_VIEW` intent:
     - If Obtainium is installed: launches `ACTION_VIEW` with `obtainium://app/...` for one-tap tracking and install.
     - If Obtainium is not installed: opens `https://github.com/creuzerm/ThermalBannerIcons/releases/latest` (or `https://apps.obtainium.imranr.dev/redirect?r=...`) in the user's browser so the button never silently fails.

---

## 4. Core App (`ThermalBannerPrinter`) Rendering & UX Design

### 4.1 Hybrid Placement Across All Three Studios

Icons integrate uniformly across the three in-app studios using a **two-tier placement model** (simple by default, flexible on demand):

1. **Smart Slots (Easy Mode Default):**
   - **Text Banner Studio (`TextBannerConfig`):**
     - `leftIcon: BannerIconSlot?` and `rightIcon: BannerIconSlot?` flanking the text block inside any active `BannerBorderStyle`.
     - `mirrorLeftToRight: Boolean = true` convenience toggle: automatically mirrors the left bookend horizontally onto the right end (ideal for symmetrical celebratory banners, arrows, crowns, or ribbons).
     - **Layout Coupling:** `TextBannerSource` reserves horizontal flanking width (`slotWidth + gapPx`) when measuring text length in both `autoLength = true` and fixed-length modes (`0.5–32 ft`), ensuring icons never collide with borders or clipped glyphs across `1×–4×` Mega-Banner tiles.
   - **Quick Label Maker (`LabelMakerConfig`):**
     - `badgeIcon: LabelIconSlot?` slot positioned cleanly according to `LabelTemplate` (`STORAGE_BIN` header/corner badge, `QR_TEXT` / `WIFI_QR` header emblem, `ADDRESS` return-label corner mark, `BARCODE_128` side badge) without overlapping scannable ZXing quiet zones.
2. **Shared Sticker Overlay Layer (`List<IconOverlay>`):**
   - Supported across **Text Banner Studio**, **Quick Label Maker**, and **Image / PDF Banners**.
   - Each `IconOverlay` holds normalized coordinates (`0.0..1.0` across the logical banner/page canvas) so layouts scale identically across `203 DPI`, `300 DPI`, custom `headWidthDots`, and `1×–4×` Mega-Banner tiling:
     - `iconRef: LocalCachedIconRef` (cached URI/path, `mimeType`, `displayName`, attribution fields)
     - `normalizedX: Float`, `normalizedY: Float` (`0f..1f` center position)
     - `scaleFraction: Float` (fraction of cross-width, e.g. `0.08f..0.85f`)
     - `rotationDeg: Float` (`-180f..180f`, quick `90°` snap buttons + fine slider)
     - `thermalStyle: IconThermalStyle` (`SOLID`, `OUTLINE`, `INVERT`)
     - `mirrorHorizontal: Boolean`, `mirrorVertical: Boolean`
   - Users can adjust position/scale/rotation via sliders or direct touch drag on the preview canvas.

### 4.2 Hybrid SVG/PNG Rendering & `256`-Row Band Memory Budget

To preserve Core's `< 4 MB` peak bitmap guarantee across `32 ft` (`115,200` dots at `300 DPI`) Mega-Banners:

- **No Full-Banner Icon Bitmaps:** Icons are never composited into a full-banner offscreen bitmap.
- **Rasterized Sprite Cache per Job (Bounded Size):**
  - Before streaming begins, each distinct `(iconRef, targetPixelW, targetPixelH, thermalStyle, mirror)` used by the job is rendered **once** into a small reusable `Bitmap` capped to its drawn bounding box (for a bookend on an `8.5"` `300 DPI` banner, at most ~`1,800 × 1,800` px; for `2×–4×` Mega-Banners, each tile crops only the intersecting vertical slice or renders via SVG `Picture` directly into the `256`-row band `Canvas`).
  - SVG inputs use a lightweight Android SVG-to-`Picture`/`Canvas` library (e.g., `AndroidSVG`) so vector strokes remain razor-sharp at arbitrary Mega-Banner dimensions before monochrome dithering/thresholding.
  - PNG inputs decode via `ImageDecoder` / `BitmapFactory` with `inSampleSize` bounds guarding against oversized user-imported PNGs.
- **Band-Intersecting Draw:** Inside `renderBand(startY, bandHeight, bitmap)` / `renderPageBand(...)`, only slots or overlays whose bounding rectangle `[top, bottom]` intersects `[startY, startY + bandHeight)` are drawn onto the active band `Canvas` after applying the band translation/rotation matrix.

### 4.3 Thermal Style Transforms & Defense-in-Depth SVG Sanitizer

- **Thermal Styles (`IconThermalStyle`):**
  - `SOLID`: Converts source alpha/luma into crisp black ink on transparent/white background (high-contrast monochrome threshold + optional dithering pass).
  - `OUTLINE`: Extracts silhouette perimeter using multi-pass outer stroke + white interior knockout (matching `TextBannerSource`'s `BannerTextStyle.OUTLINE` strategy) to prevent heavy solid-black thermal head heating on large stickers.
  - `INVERT`: Inverts luminance inside the icon bounds (white glyph inside a padded dark badge, or auto-fixing inverted icons).
- **Core SVG Sanitizer (Defense in Depth):**
  - Even though the Companion sanitizes SVGs before serving them, Core runs its own fast XML pull-parser allowlist sanitizer (`SvgSanitizer`) on **all** incoming `.svg` streams (both plugin URIs and local `ACTION_OPEN_DOCUMENT` files), rejecting or stripping `<script>`, `<foreignObject>`, `onload`/`onclick` attributes, external `http://`/`https://` `href` references, `data:` raster bombs, and excessive element depth/counts (`> 5,000` nodes).

---

## 5. Companion App (`ThermalBannerIcons`) Architecture

**Repository:** `https://github.com/creuzerm/ThermalBannerIcons` (separate GitHub repo, MIT-licensed code with per-library asset license attribution)  
**Package ID:** `com.creuzerm.thermalbanner.icons`  
**Permissions:** `INTERNET` (only for on-demand SVG fetches and optional user-initiated model downloads / user-configured LAN AI calls).

### 5.1 Eight-Library Offline Search Index (Build-Time Pipeline)

The Companion bundles **zero pre-downloaded SVGs** by default. Instead, `scripts/build_icon_index.py` ingests upstream metadata from 8 open-source icon sets into a compressed **SQLite FTS4** database (~1.7 MB bundled as `assets/icons_index.db.z` with `androidResources { noCompress += "z" }`—Android's `aapt2` automatically strips `.gz` extensions during packaging, and stock/Samsung Android framework `SQLiteDatabase` compiles `fts4` natively while omitting `fts5`):

| # | Library | Upstream Repo | Est. Count | License | Thermal Notes |
| :-: | :--- | :--- | :---: | :--- | :--- |
| 1 | **Game-icons.net** | `game-icons/icons` | ~4,100 | **CC BY 3.0** | Raw SVGs often ship with a full-bleed `#000` background `<path d="M0 0h512v512H0z"/>` and `#fff` foreground; sanitizer auto-normalizes to black-on-transparent. |
| 2 | **Pictogrammers / MDI** | `Templarian/MaterialDesign` | ~7,400 | **Apache 2.0** | High-contrast solid silhouettes; ideal for signage, storage bins, tools, arrows. |
| 3 | **Tabler Icons** | `tabler/tabler-icons` | ~5,900+ | **MIT** | Clean `2px` stroke outlines + filled variants; scale stroke width safely on small `203 DPI` labels. |
| 4 | **Noto Emoji Monochrome** | `googlefonts/noto-emoji` | ~3,600 | **OFL-1.1** | Bold B&W holiday, party, food, animal, and celebration glyphs. |
| 5 | **Phosphor Icons** | `phosphor-icons/core` | ~1,500 (×weights) | **MIT** | Prioritize `bold` and `fill` weights for crisp thermal transfer. |
| 6 | **Lucide** | `lucide-icons/lucide` | ~1,600 | **ISC** | Minimalist UI outlines; pairs well with modern labels and `OUTLINE` banners. |
| 7 | **Font Awesome Free** | `FortAwesome/Font-Awesome` | ~2,000 | **CC BY 4.0** | Bold solid & regular silhouettes; requires attribution metadata. |
| 8 | **OpenMoji Black** | `hfg-gmuend/openmoji` | ~4,000 | **CC BY-SA 4.0** | Expressive black-outline clipart; **note:** CC BY-SA 4.0 ShareAlike applies to cached/derived OpenMoji SVGs (explicitly surfaced in Credits & UI badge). |

#### SQLite Schema (`icons_index.db`)
```sql
CREATE TABLE libraries (
    library_id TEXT PRIMARY KEY,
    display_name TEXT NOT NULL,
    upstream_repo TEXT NOT NULL,
    license_spdx TEXT NOT NULL,
    requires_attribution INTEGER NOT NULL,
    attribution_template TEXT NOT NULL,
    base_fetch_url TEXT NOT NULL
);

CREATE TABLE icons (
    rowid INTEGER PRIMARY KEY,
    icon_id TEXT UNIQUE NOT NULL,        -- e.g. "mdi:hammer-wrench", "game-icons:crown"
    library_id TEXT NOT NULL,
    name TEXT NOT NULL,                  -- machine slug
    display_name TEXT NOT NULL,          -- human title
    category TEXT NOT NULL,
    tags TEXT NOT NULL,                  -- space/comma keywords
    author TEXT,                         -- per-icon author (for Game-icons, etc.)
    rel_path TEXT NOT NULL,              -- relative upstream path for HTTPS fetch
    default_thermal_hint TEXT            -- "SOLID" | "OUTLINE" | "STRIP_BG"
);

CREATE VIRTUAL TABLE icons_fts USING fts4(
    content="icons",
    display_name,
    category,
    tags,
    library_id,
    tokenize=unicode61
);

CREATE TABLE cached_icons (
    icon_id TEXT PRIMARY KEY,
    local_svg_path TEXT NOT NULL,
    fetched_at_ms INTEGER NOT NULL,
    last_used_at_ms INTEGER NOT NULL,
    pinned INTEGER NOT NULL DEFAULT 0,   -- user favorites survive LRU eviction
    ai_reviewed INTEGER NOT NULL DEFAULT 0,
    ai_tags TEXT,
    ai_description TEXT,
    ai_recommended_style TEXT,
    ai_recommended_invert INTEGER NOT NULL DEFAULT 0
);
```

### 5.2 On-Demand Single-Icon Fetcher, Local Cache & Attribution
- When a user taps an uncached icon in the Companion (or Core requests an icon URI), the Companion fetches **only that single `.svg` file** over HTTPS (pinned/validated upstream raw/CDN URL from `libraries.base_fetch_url + rel_path`), runs the deterministic sanitizer, stores it in `filesDir/svg_cache/`, and serves it via `ContentProvider.openFile` and `openAssetFile`.
- **Cache Management:** Configurable LRU cache cap (e.g., 100 MB default) with **Pinned / Favorites** immune to eviction, plus optional **Import Local `.zip` Pack** for users who want offline bulk archives of any set.
- **Attribution & Credits:** Every `ContentProvider` query and picker result returns `author`, `license`, and `source_url`; the Companion includes a dedicated **Licenses & Attribution** screen listing all 8 upstream projects and any per-icon author credits (e.g., Game-icons CC BY 3.0 creators).

### 5.3 Deterministic SVG Sanitizer & Thermal Pre-Flight Heuristics (Always On)
Runs synchronously before any icon enters the cache or crosses the IPC boundary (no AI required):
1. **XML Allowlist Sanitizer:** Allows safe SVG geometry/grouping elements (`svg`, `g`, `path`, `rect`, `circle`, `ellipse`, `polygon`, `polyline`, `line`, `defs`, `clipPath`, `mask`, `title`) and safe presentation attributes (`d`, `viewBox`, `fill`, `stroke`, `stroke-width`, `stroke-linecap`, `stroke-linejoin`, `transform`, `opacity`, `fill-rule`, `clip-rule`). Strips scripts, event handlers, foreignObjects, external links, and `<style>` CSS injection.
2. **Dark-Background Auto-Normalization:** Detects full-bleed dark `<rect>`/`<path>` backgrounds (notably `game-icons/icons`'s standard `512×512` black square with white foreground) and converts them into clean **black ink on transparent background** (`strip_bg` transform), preventing printers from burning massive solid-black rectangles.
3. **ViewBox & Stroke Check:** Ensures explicit numeric `viewBox` bounds and flags ultra-thin strokes (`< 0.5px` on a `24×24` grid) so Core or Companion can boost stroke weight or suggest `SOLID` fill.

### 5.4 Pluggable Local AI Inspector (Optional & Gracefully Disabled by Default)

The AI Inspector sits behind a clean Kotlin interface so **everything works without AI** when no model is loaded, and new models/backends can be added without modifying UI flows:

```kotlin
interface IconAiBackend {
    val backendId: String
    val displayName: String
    val supportsVision: Boolean
    suspend fun isReady(): Boolean
    suspend fun reviewIcon(request: IconReviewRequest): IconAiReviewResult
    suspend fun expandThemeSearch(themeQuery: String): List<String>
}
```

#### A. On-Device LiteRT-LM Model Registry (No Weights Bundled in APK)
Uses `com.google.ai.edge.litertlm:litertlm-android:0.16.1` (Kotlin `2.5.0`, Gradle `9.8.1` with `-Xmx4096m`, `compileSdk` 37.2, `maxNumTokens = 2048`, 4-step GPU-vision → CPU-vision → GPU-text → CPU-text fallback ladder, and `thinkingConfig = ThinkingConfig(enableThinking = false)` for deterministic JSON output). Models are stored in `context.getExternalFilesDir("models")` via an in-app **Model Manager** (`ModelDownloadManager` with redirect-aware HTTP `Range` resume, `downloaded >= total` / `minExpectedBytes` integrity validation before finalizing `.part` files, and a local `.litertlm` file picker):

| Preset ID | Model / Source | Size | Modality | Target Hardware / Notes |
| :--- | :--- | :---: | :--- | :--- |
| `gemma4-e2b` *(Default)* | `litert-community/gemma-4-E2B-it-litert-lm` (`gemma-4-E2B-it.litertlm`) | ~2.41 GB | Vision + Text | Ungated (`GATED=False`); primary multimodal printability + visual sanity inspector. |
| `gemma4-e4b` | `litert-community/gemma-4-E4B-it-litert-lm` | ~4.0 GB | Vision + Text | Higher-accuracy multimodal option for flagship phones (`12 GB+` RAM). |
| `lightweight-vlm` | Compact LiteRT-LM vision/text presets (e.g., `North-Micro-Vision-Instruct` or compact `1B–1.5B` `.litertlm` text-only SVG/search models) | ~0.5–1.5 GB | Vision or Text | Low-RAM phones; text-only models inspect sanitized SVG path/tag structure and expand theme searches. |
| `custom-litertlm` | User-picked local `.litertlm` file or custom URL | Varies | Configurable | Future-proof slot allowing new `.litertlm` releases without an app update. |

*(Optional Obtainium Packaging Note: `ThermalBannerIcons` can publish both a **Standard + LiteRT-LM** APK and a **Lite (No-AI-Native-Libs)** APK variant on GitHub Releases if APK download size for non-AI users becomes a concern.)*

#### B. Optional User-Configured LAN Vision Endpoint (Advanced AI Settings)
- **Blank and disabled by default** (zero hardcoded IP addresses, hostnames, or credentials in source or defaults).
- Allows users running a local workstation server on their own LAN to enter a custom base URL (supporting **Ollama `/api/chat`** or **OpenAI-compatible `/v1/chat/completions`** vision APIs) and model name (e.g., `gemma4`, `qwen3-vl`).
- Displays a clear notice before saving an `http://` LAN endpoint that traffic leaves the device only to the user-entered local address.

#### C. Four AI Inspector Workflows & JSON Contract
When an AI backend is active and a user loads an uncached/unknown icon or custom-imported SVG/PNG:
1. **Thermal Printability Check:** Companion renders the sanitized icon onto a `384×384` white-background PNG (omitting redundant raw SVG path coordinate dumps from the multimodal prompt so image + text stays safely inside `maxNumTokens = 2048`) and asks the model to detect inverted backgrounds, excessively thin hairlines, dense solid-ink blotches, or edge clipping.
2. **Visual Sanity & Security Review:** Verifies that the rendered visual glyph coherently matches the icon's `displayName`/`tags` and shows no garbled paths, blank render, or unexpected content before caching/handoff.
3. **Auto-Tagging & Semantic Description:** Returns concise descriptive keywords and alt-text, which are persisted to `cached_icons.ai_tags` and merged into `icons_fts` for richer offline search on subsequent uses.
4. **AI-Assisted Theme Search & Ranked Offline Matching:** On-demand in the Companion search bar (or auto-triggered from `EXTRA_CONTEXT_TEXT` for complex banner/label text when an AI backend is ready), translates natural-language prompts—including humor, idioms, checklists, and warnings—into 6–10 concrete, drawable single-word icon nouns while filtering out stop words, negations, and weekdays. Both regular and AI queries enforce non-`library_id` SQL column guards (preventing `library_id` prefix false positives), relevance ranking (`scoreIconMatch` / `rankIcons` with brand-logo deprioritization), per-keyword offline synonym fallback, round-robin diversity interleaving (`interleaveIconGroups`), and clickable AI keyword filter chips.

**Structured JSON Output Schema (Validated with Safe Fallback):**
```json
{
  "thermal_score": 88,
  "matches_concept": true,
  "safety_flag": "OK",
  "issues": ["dense_solid_fill"],
  "recommended_style": "OUTLINE",
  "recommended_invert": false,
  "recommended_min_width_inches": 1.0,
  "generated_tags": ["crown", "royal", "party", "king", "celebration"],
  "summary": "Bold 5-point crown silhouette; outline mode recommended on large banners."
}
```
If AI inference fails, times out, or returns malformed JSON, the Companion logs the warning non-fatally and falls back seamlessly to the deterministic sanitizer output.

---

## 6. Phased Implementation Roadmap & Verification Gates

### Phase 1 — Core Driver (`PhomemoBannerPrinter`)
1. **Plugin Contract & Discovery:** Define Kotlin data models (`IconPluginInfo`, `RemoteIconItem`, `CachedIconRef`, `IconThermalStyle`, `BannerIconSlot`, `LabelIconSlot`, `IconOverlay`), `IconPluginRepository` (`PackageManager` `<queries>` + `ContentProvider` client), and Obtainium deep-link launcher (`ObtainiumHelper`).
2. **Core Sanitizer & Hybrid Renderer:** Implement defense-in-depth `SvgSanitizer`, `IconRasterCache`, Smart Slot layout updates in `TextBannerSource` + `LabelMakerSource`, and shared `IconOverlay` compositing inside `BandSource` / `PagedSource` within the `256`-row band memory budget.
3. **UI Integration:** Add built-in local SVG/PNG picker (`ACTION_OPEN_DOCUMENT`), **Icon Add-Ons** panel (installed plugin list + one-click Obtainium button), Smart Slot controls, and Sticker Overlay controls across Text Banner Studio, Quick Label Maker, and Image/PDF Banners.
4. **Verification Gate:** `.\gradlew.bat clean testDebugUnitTest lintDebug assembleDebug assembleRelease --no-daemon` plus `aapt2` verification confirming `android.permission.INTERNET` remains **absent** from `app-debug.apk`.

### Phase 2 — Companion App (`ThermalBannerIcons`, Separate Repo)
1. **Offline Index Builder:** Build-time script (`scripts/build_icon_index.py`) generating `assets/icons_index.db.z` (`35,681` icons across all 8 icon libraries using Android-native `FTS4`) with SPDX license & attribution metadata.
2. **Companion Core & Provider:** Implemented `FTS4` search UI, on-demand single-SVG HTTPS fetcher, LRU/pinned cache, `.zip` pack importer, strict XML allowlist sanitizer, and exported read-only `ContentProvider` (`openFile` + `openAssetFile`) + `ACTION_PICK_ICON` (with standalone `ACTION_SEND` fallback).
3. **Pluggable AI Inspector:** Implemented `IconAiBackend`, LiteRT-LM Model Registry (`0.16.1`, Gemma 4 E2B/E4B/North Micro Vision/custom `.litertlm`, `ModelDownloadManager` completion checks), and optional blank-by-default LAN vision endpoint.
4. **CI & Obtainium Release Pipeline:** Configured GitHub Actions CI + tagged `.apk` + `.sha256` release workflow compatible with Obtainium updates.
