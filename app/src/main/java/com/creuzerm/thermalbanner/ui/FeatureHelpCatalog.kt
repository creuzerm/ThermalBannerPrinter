package com.creuzerm.thermalbanner.ui

enum class HelpArea(val displayName: String) {
    NAVIGATION("Navigation"),
    BANNER("Banner & Note Studio"),
    DOCS("Docs, Labels & Fan-Fold"),
    MAKER("Quick Label Maker"),
    ICONS("Icons & Stickers"),
    PRINTER("Printer & Diagnostics"),
    DRIVER("Driver & Tuning")
}

enum class HelpTopicId(val area: HelpArea) {
    // Tabs
    TAB_BANNER(HelpArea.NAVIGATION),
    TAB_DOCS(HelpArea.NAVIGATION),
    TAB_MAKER(HelpArea.NAVIGATION),
    TAB_PRINTER(HelpArea.NAVIGATION),
    TAB_DRIVER(HelpArea.NAVIGATION),

    // Banner & Note Studio
    TEXT_PRINT_MODE(HelpArea.BANNER),
    TEXT_SHARED_DEFAULT(HelpArea.BANNER),
    TEXT_PREVIEW_TOGGLES(HelpArea.BANNER),
    TEXT_NOTE_FONT_SIZE(HelpArea.BANNER),
    TEXT_NOTE_ALIGNMENT(HelpArea.BANNER),
    TEXT_NOTE_LINE_SPACING(HelpArea.BANNER),
    TEXT_MEGA_BANNER(HelpArea.BANNER),
    TEXT_LETTER_STYLE(HelpArea.BANNER),
    TEXT_FONT(HelpArea.BANNER),
    TEXT_BORDER(HelpArea.BANNER),
    TEXT_AUTO_LENGTH(HelpArea.BANNER),

    // Docs / Images / PDFs / Labels / Fan-Fold
    MEDIA_PRINT_MODE(HelpArea.DOCS),
    MEDIA_FANFOLD_SIZE(HelpArea.DOCS),
    MEDIA_FANFOLD_SENSOR(HelpArea.DOCS),
    MEDIA_LABEL_SIZE(HelpArea.DOCS),
    MEDIA_LABEL_SENSOR(HelpArea.DOCS),
    MEDIA_QUICK_TOGGLES(HelpArea.DOCS),
    MEDIA_CROP_PRESET(HelpArea.DOCS),
    MEDIA_CRISP_BARCODE(HelpArea.DOCS),
    MEDIA_FIT_MODE(HelpArea.DOCS),
    MEDIA_CONTENT_SCALE(HelpArea.DOCS),
    MEDIA_PAGE_RANGE(HelpArea.DOCS),
    MEDIA_REVERSE_ORDER(HelpArea.DOCS),
    MEDIA_AUTO_ROTATE(HelpArea.DOCS),
    MEDIA_MEGA_BANNER(HelpArea.DOCS),
    MEDIA_SEAMLESS_PDF(HelpArea.DOCS),
    MEDIA_BANNER_LENGTH(HelpArea.DOCS),
    MEDIA_COPIES(HelpArea.DOCS),
    MEDIA_TONE_CONTRAST(HelpArea.DOCS),

    // Quick Label Maker
    MAKER_TEMPLATE(HelpArea.MAKER),
    MAKER_LABEL_SIZE(HelpArea.MAKER),
    MAKER_WIFI_SECURITY(HelpArea.MAKER),
    MAKER_BORDER_FRAME(HelpArea.MAKER),
    MAKER_COPIES(HelpArea.MAKER),

    // Icons & Stickers
    ICONS_BOOKENDS(HelpArea.ICONS),
    ICONS_LABEL_BADGE(HelpArea.ICONS),
    ICONS_OVERLAYS(HelpArea.ICONS),
    ICONS_ADDONS(HelpArea.ICONS),

    // Printer Fleet & Hardware Profile
    PRINTER_SAVED_FLEET(HelpArea.PRINTER),
    PRINTER_QUICK_ADD(HelpArea.PRINTER),
    PRINTER_HARDWARE_PROFILE(HelpArea.PRINTER),
    PRINTER_NICKNAME(HelpArea.PRINTER),
    PRINTER_PROTOCOL_FAMILY(HelpArea.PRINTER),
    PRINTER_TRANSPORT_MODE(HelpArea.PRINTER),
    PRINTER_DPI(HelpArea.PRINTER),
    PRINTER_HEAD_WIDTH(HelpArea.PRINTER),
    PRINTER_AUTO_CUT(HelpArea.PRINTER),
    PRINTER_AUTO_DRAIN(HelpArea.PRINTER),
    PRINTER_ESTIMATED_SPEED(HelpArea.PRINTER),
    PRINTER_DRAIN_HOLD(HelpArea.PRINTER),
    PRINTER_KEEP_CONNECTED(HelpArea.PRINTER),
    PRINTER_IDLE_DISCONNECT(HelpArea.PRINTER),
    PRINTER_BIT_ORDER(HelpArea.PRINTER),
    PRINTER_DISCOVERY(HelpArea.PRINTER),
    PRINTER_HARDWARE_STATUS(HelpArea.PRINTER),
    PRINTER_CALIBRATION(HelpArea.PRINTER),
    PRINTER_HISTORY(HelpArea.PRINTER),
    PRINTER_LOGS(HelpArea.PRINTER),

    // Driver Settings
    DRIVER_SYSTEM_PRINT(HelpArea.DRIVER),
    DRIVER_SYSTEM_PRINT_LENGTH(HelpArea.DRIVER),
    DRIVER_HELP_HINTS(HelpArea.DRIVER),
    DRIVER_CUSTOM_PRESETS(HelpArea.DRIVER),
    DRIVER_ROLL_WIDTH(HelpArea.DRIVER),
    DRIVER_LABEL_ALIGNMENT(HelpArea.DRIVER),
    DRIVER_LABEL_OFFSET(HelpArea.DRIVER),
    DRIVER_LABEL_POST_FEED(HelpArea.DRIVER),
    DRIVER_FANFOLD_TRIM(HelpArea.DRIVER),
    DRIVER_DARKNESS(HelpArea.DRIVER),
    DRIVER_DITHER_MODE(HelpArea.DRIVER),
    DRIVER_BLOCK_MODE(HelpArea.DRIVER),
    DRIVER_COOLDOWN(HelpArea.DRIVER),
    DRIVER_PACING_DELAY(HelpArea.DRIVER),
    DRIVER_TEAR_FEED(HelpArea.DRIVER)
}

data class FeatureHelpEntry(
    val id: HelpTopicId,
    val title: String,
    val summary: String,
    val whenToUse: String,
    val example: String
)

/** Position of the Driver tab, which is only shown in Advanced Mode. */
const val DRIVER_TAB_INDEX = 4
const val LABELS_TAB_INDEX = 2

data class AppGuideSection(
    val tabIndex: Int?,
    val tabLabel: String,
    val headline: String,
    val description: String,
    val plainTopic: HelpTopicId
)

object FeatureHelpCatalog {

    val navigationGuide: List<AppGuideSection> = listOf(
        AppGuideSection(
            tabIndex = null,
            tabLabel = "System Print & Share",
            headline = "Print from Chrome, Gmail, Photos, or PDFs",
            description = "Enable 'Thermal Banner Printer Driver' in Android Printing Settings to print from other apps, or use Android Share to send uncropped panoramas, PDFs, or text directly into this app.",
            plainTopic = HelpTopicId.DRIVER_SYSTEM_PRINT
        ),
        AppGuideSection(
            tabIndex = 0,
            tabLabel = "Banner",
            headline = "Text Banners & Upright Notes",
            description = "Create rotated horizontal party/sign banners up to 32 ft (or 1x-4x Mega-Banners) and upright wrapped Notes/checklists with optional icons and stickers.",
            plainTopic = HelpTopicId.TAB_BANNER
        ),
        AppGuideSection(
            tabIndex = 1,
            tabLabel = "Pictures",
            headline = "Images, PDFs, Fan-Fold & Shipping Labels",
            description = "Pick or receive photos and PDFs, switch between Continuous Banner Roll, Fan-Fold Sheet, and 4x6 Labels, crop/scale, clean backgrounds, and preview exact 1-bit dots.",
            plainTopic = HelpTopicId.TAB_DOCS
        ),
        AppGuideSection(
            tabIndex = 2,
            tabLabel = "Labels",
            headline = "Quick QR, Wi-Fi, Barcode & Bin Labels",
            description = "Generate crisp native-DPI QR codes, Wi-Fi guest login stickers, Code-128 barcodes, storage bin tags, and return/recipient address labels offline.",
            plainTopic = HelpTopicId.TAB_MAKER
        ),
        AppGuideSection(
            tabIndex = 3,
            tabLabel = "Printer",
            headline = "Saved Printers, Discovery & Diagnostics",
            description = "Add multiple printers, pair Bluetooth or USB-C OTG devices, tune wire protocol/DPI/drain settings, run calibration strips, check hardware status, and reprint history.",
            plainTopic = HelpTopicId.TAB_PRINTER
        ),
        AppGuideSection(
            tabIndex = 4,
            tabLabel = "Driver",
            headline = "Print Quality, Paper Width & Calibration",
            description = "Enable Android System Print, create custom mm label sizes, adjust darkness, dithering, block mode, label alignment/offset, thermal cooldowns, and pacing.",
            plainTopic = HelpTopicId.TAB_DRIVER
        )
    )

    private val entryList: List<FeatureHelpEntry> = listOf(
        // Tabs
        FeatureHelpEntry(
            id = HelpTopicId.TAB_BANNER,
            title = "Banner & Note Studio",
            summary = "Design rotated wide banners up to 32 ft or upright wrapped notes and lists on continuous paper.",
            whenToUse = "Use Banner mode for big signs and wall streamers; switch to Note / Scroll for checklists, recipes, or shared articles.",
            example = "Type 'HAPPY BIRTHDAY', pick Hollow Outline, and set 2x height to tape two wide strips into a taller sign."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.TAB_DOCS,
            title = "Docs, Images, Labels & Fan-Fold",
            summary = "Print photos, panoramas, and PDFs as continuous banners, fan-fold sheets, or die-cut shipping labels.",
            whenToUse = "Open this tab after picking a file or sending a job from another app's Print dialog or Share sheet.",
            example = "Choose 4x6 & Labels + Top 1/2 Crop to print a combo packing-slip PDF onto a 4x6 thermal shipping label."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.TAB_MAKER,
            title = "Quick Label Maker",
            summary = "Create sharp native-DPI QR codes, Wi-Fi cards, Code-128 barcodes, bin tags, and address labels.",
            whenToUse = "Use Labels whenever you want crisp machine-scannable codes or tidy storage labels without designing an image.",
            example = "Pick Wi-Fi QR, enter your guest network name and password, and stick it near your router."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.TAB_PRINTER,
            title = "Printer Setup & Diagnostics",
            summary = "Manage your saved printers, link Bluetooth or USB-C OTG hardware, run test strips, and inspect logs.",
            whenToUse = "Start here to add a printer, switch hardware protocol settings, check battery/paper status, or reprint recent jobs.",
            example = "Tap a Quick-Add template, tap your paired Bluetooth printer below, then tap 1.2\" Banner Test to verify."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.TAB_DRIVER,
            title = "Driver & Print Tuning",
            summary = "Configure Android System Print, custom label dimensions, darkness, dithering, offsets, and timing.",
            whenToUse = "Visit Driver to enable printing from Chrome/Gmail/Photos, save custom label sizes, or tune print quality.",
            example = "Create a 50x30 mm Custom Label Preset so it appears both in the Labels and Pictures tabs and in Android's Print dialog."
        ),

        // Banner & Note Studio
        FeatureHelpEntry(
            id = HelpTopicId.TEXT_PRINT_MODE,
            title = "Print Mode",
            summary = "Switches between 90-degree rotated Banner letters and upright wrapped Note / Scroll text.",
            whenToUse = "Pick Banner (Rotated) for large signs across the roll; pick Note / Scroll for readable multi-line lists.",
            example = "Use Banner for 'GARAGE SALE ->' and Note / Scroll for a grocery checklist or packing list."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.TEXT_SHARED_DEFAULT,
            title = "Shared Text Default",
            summary = "Sets whether text shared from other apps opens in Banner mode or upright Note mode.",
            whenToUse = "Set to Note if you mostly share articles, recipes, or to-do items from browsers and note apps.",
            example = "Select Note so sharing a shopping list from your notes app immediately wraps upright without rotating."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.TEXT_PREVIEW_TOGGLES,
            title = "Preview & Output Toggles",
            summary = "1-Bit Preview shows exact thermal dots; Mirror flips for windows; Invert swaps black and white.",
            whenToUse = "Check 1-Bit Preview before printing outlines; enable Mirror for glass doors; use Invert for dark banners.",
            example = "Enable Mirror (Window) when taping a sign to the inside of a storefront window to read from outside."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.TEXT_NOTE_FONT_SIZE,
            title = "Note Text Size (8-48 pt)",
            summary = "Adjusts upright Note / Scroll font size from compact 8 pt reference text up to 48 pt headlines.",
            whenToUse = "Increase point size for kitchen/workshop notes read at a distance; decrease for dense pocket receipts.",
            example = "Use 12 pt on a 57 mm roll for compact receipts, or 26 pt on an 8.5\" roll for easy reading."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.TEXT_NOTE_ALIGNMENT,
            title = "Note Alignment",
            summary = "Aligns upright Note / Scroll lines along the left margin or centered across the paper width.",
            whenToUse = "Keep Left for bulleted checklists and paragraphs; use Center for invitations, poems, or quotes.",
            example = "Left alignment keeps '- [ ] Milk' bullets neatly aligned with hanging indent."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.TEXT_NOTE_LINE_SPACING,
            title = "Note Line Spacing",
            summary = "Controls vertical breathing room between wrapped text lines (Compact, Normal, or Relaxed).",
            whenToUse = "Choose Compact to save paper on long lists, or Relaxed when checking off boxes by hand with a pen.",
            example = "Pick Relaxed (1.55x) for printed packing checklists you plan to cross off with a marker."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.TEXT_MEGA_BANNER,
            title = "Mega-Banner Height (1x-4x)",
            summary = "Splits tall text banners into 1 to 4 edge-to-edge paper strips you tape together for giant signs.",
            whenToUse = "Use 2x-4x when a single roll width is not tall enough; print all strips or reprint one strip. Each strip is as long as the banner, so 4x uses four times the paper.",
            example = "On an 8.5\" roll, 4x stitches four continuous strips into a ~34\" tall wall banner with trim marks."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.TEXT_LETTER_STYLE,
            title = "Letter Fill Style",
            summary = "Chooses Solid Black ink, Hollow Outline, or Bold Double Outline letters.",
            whenToUse = "Outline modes drastically reduce thermal heat, battery drain, and paper curl on long multi-foot banners.",
            example = "Switch to Hollow Outline for a 10 ft party banner so your printhead stays cool and fast."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.TEXT_FONT,
            title = "Font Style",
            summary = "Selects the typeface used for banners and upright notes (Sans, Serif, Mono, Condensed, Clean).",
            whenToUse = "Pick Condensed to fit more words on shorter banners, or Bold Serif/Sans for classic headlines.",
            example = "Use Bold Mono for part numbers or workshop codes where '0' and 'O' must stay distinct."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.TEXT_BORDER,
            title = "Banner / Note Border",
            summary = "Adds no border, a single solid frame, a double frame, or a dashed border around your print.",
            whenToUse = "Add a frame to give signs or posted notices crisp edges and clear cut lines.",
            example = "Pick Dashed Frame for coupons, tear-off slips, or temporary workshop signage."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.TEXT_AUTO_LENGTH,
            title = "Auto vs. Fixed Banner Length",
            summary = "Auto sizes banner length naturally to fit your text; Fixed stretches or fits to 1-32 ft.",
            whenToUse = "Turn Auto off when you need a banner to span an exact physical wall, table, or doorway width.",
            example = "Disable Auto and set Fixed Length to 6.0 ft to match a 6 ft folding table."
        ),

        // Docs / Images / PDFs / Labels / Fan-Fold
        FeatureHelpEntry(
            id = HelpTopicId.MEDIA_PRINT_MODE,
            title = "Paper / Media Mode",
            summary = "Selects Continuous Banner Roll, individual Fan-Fold Sheets, or die-cut 4x6 & Custom Labels.",
            whenToUse = "Match this to the physical paper loaded in your printer before adjusting crop, size, or sensor settings.",
            example = "Pick Banner Roll for panoramas and long PDFs; pick 4x6 & Labels for carrier shipping labels."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MEDIA_FANFOLD_SIZE,
            title = "Fan-Fold Sheet Size",
            summary = "Chooses US Letter (8.5\"x11\"), A4, or a custom saved sheet profile for fan-fold stacks.",
            whenToUse = "Pick the exact width and height of the perforated fan-fold paper loaded behind your printer.",
            example = "Select A4 Fan-Fold Sheet when printing European invoices on 210x297 mm perforated paper."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MEDIA_FANFOLD_SENSOR,
            title = "Fan-Fold Sensor Mode",
            summary = "Tells the printer to stop at each page using Black Marks on the back or fixed Plain Pad paging.",
            whenToUse = "Use Black Mark if your fan-fold sheets have dark timing bars; switch to Plain Pad if pages drift.",
            example = "If a plain-back fan-fold stack feeds continuously without stopping, select Plain Fan-Fold Pad."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MEDIA_LABEL_SIZE,
            title = "Label / Strip Size",
            summary = "Selects built-in label sizes (4x6, 4x4, 3x2, 2x1) or custom sizes defined in the Driver tab.",
            whenToUse = "Match your loaded sticker roll dimensions so auto-rotation and scaling fill the label cleanly.",
            example = "Select 4\" x 6\" Shipping Label for parcel barcodes or 2\" x 1\" Label for small jar stickers."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MEDIA_LABEL_SENSOR,
            title = "Label Sensor Mode",
            summary = "Selects Gap detection for die-cut stickers, Black Mark for timing bars, or Continuous roll.",
            whenToUse = "Use Gap for normal peel-off stickers with backing gaps; use Continuous if printing on un-gapped tape.",
            example = "If a 4x6 printer skips an extra blank label every print, verify Gap / Die-Cut Labels is selected."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MEDIA_QUICK_TOGGLES,
            title = "Preview & Quick Cleanup Toggles",
            summary = "One-tap Auto Contrast, Remove BG, 1-Bit Preview, Mirror, and Invert controls for loaded media.",
            whenToUse = "Tap Auto Contrast + Remove BG on phone photos or screenshots to eliminate speckled gray backgrounds.",
            example = "Tap 1-Bit Preview to verify small text and barcodes look solid black before sending to the printer."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MEDIA_CROP_PRESET,
            title = "Crop / Print Area",
            summary = "Crops whitespace right up to the ink (Auto Smart), prints Full Page, selects halves, or sets a Manual Box.",
            whenToUse = "Use Top 1/2 or Bottom 1/2 for carrier PDFs that pair a shipping label with a receipt on one page.",
            example = "Select Manual Box and adjust Left/Top/Right/Bottom sliders to isolate one receipt or diagram."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MEDIA_CRISP_BARCODE,
            title = "Crisp Barcode Mode",
            summary = "Forces a hard 1-bit black/white threshold on labels instead of gray halftone dithering.",
            whenToUse = "Keep ON for shipping barcodes, QR codes, and tiny tracking text so scanners read them reliably.",
            example = "Only turn OFF if you are printing a scenic grayscale photograph onto a sticker label."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MEDIA_FIT_MODE,
            title = "Fit Mode",
            summary = "Fit Inside keeps the entire page visible with margins; Fill & Crop expands to fill edge-to-edge.",
            whenToUse = "Keep Fit Inside for documents and barcodes so edges never clip; use Fill & Crop for borderless photos.",
            example = "Use Fit Inside on shipping labels so tracking numbers near the edge are never cut off."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MEDIA_CONTENT_SCALE,
            title = "Content Scale (25%-150%)",
            summary = "Zooms artwork up or down inside the print area without changing paper or label size.",
            whenToUse = "Scale down (85%-95%) to add margin around tight labels, or scale up (115%+) to enlarge small prints.",
            example = "Set Content Scale to 90% if a carrier label prints slightly too close to the perforated tear edge."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MEDIA_PAGE_RANGE,
            title = "PDF Page Range",
            summary = "Filters which PDF pages print using numbers and ranges like '1-2, 4' (blank prints all pages).",
            whenToUse = "Skip cover sheets, terms pages, or already-printed pages in a multi-page PDF.",
            example = "Enter '1, 3-5' on a 6-page PDF to omit page 2 and page 6."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MEDIA_REVERSE_ORDER,
            title = "Reverse Page Order",
            summary = "Prints the last selected page first so Page 1 lands face-up on top of the output stack.",
            whenToUse = "Enable on multi-page fan-fold documents or label batches so you do not have to re-sort sheets.",
            example = "Print a 5-page PDF with Reverse Page Order ON so Page 1 sits on top when you pick up the stack."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MEDIA_AUTO_ROTATE,
            title = "Auto-Rotate Wide Landscape",
            summary = "Rotates wide landscape images 90 degrees so the longest side runs continuously down the roll.",
            whenToUse = "Keep ON for panoramic photos and wide banners; turn OFF if a tall image should print upright.",
            example = "A 4000x1000 panorama auto-rotates 90 degrees to print several feet long instead of tiny across the roll."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MEDIA_MEGA_BANNER,
            title = "Poster / Mega-Banner Stitching (1x-4x)",
            summary = "Tiles wide artwork across 1 to 4 side-by-side roll strips with edge trim and alignment marks.",
            whenToUse = "Use 2x-4x to print huge wall posters from a single image or PDF; reprint individual strips if needed.",
            example = "Pick 4x on an 8.5\" roll to assemble a ~34\" wide wall poster from four continuous vertical strips."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MEDIA_SEAMLESS_PDF,
            title = "Seamless Multi-Page Stitch",
            summary = "Trims top and bottom blank margins between PDF pages when stitching into one continuous banner.",
            whenToUse = "Keep ON for spreadsheets, sheet music, or slide decks; turn OFF if each page needs full whitespace.",
            example = "Stitch a 4-page PDF chart seamlessly so rows flow continuously across page breaks."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MEDIA_BANNER_LENGTH,
            title = "Proportional vs. Fixed Banner Length",
            summary = "Auto preserves your image's true aspect ratio; Fixed lets you set any banner length from 0.25 to 32 ft.",
            whenToUse = "Keep Auto for undistorted photos; pick 6\", 1 ft, 2 ft, 4 ft, 8 ft, or slider for exact lengths.",
            example = "Tap 4 ft when printing a 4-foot wide table runner graphic."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MEDIA_COPIES,
            title = "Copies (1-50)",
            summary = "Sets how many copies of the banner, label set, or fan-fold job to print back-to-back.",
            whenToUse = "Increase Copies for duplicate event banners, batch product stickers, or multi-copy handouts.",
            example = "Set Copies to 5 to print five identical warning stickers in one Bluetooth session."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MEDIA_TONE_CONTRAST,
            title = "Tone, Background Cleanup & Dithering",
            summary = "Fine-tunes Brightness, Contrast, White Clip (0%-50% gray to pure white), and Dither Threshold (40-220).",
            whenToUse = "Tap Auto Contrast for faded scans; raise Remove Background to clean shadows; adjust Threshold for bold line art.",
            example = "Slide Remove Background to 15%-25% to turn off-white paper scans into clean, ink-free white."
        ),

        // Quick Label Maker
        FeatureHelpEntry(
            id = HelpTopicId.MAKER_TEMPLATE,
            title = "Label Template",
            summary = "Chooses between QR + Text, Wi-Fi QR, Code-128 Barcode, Storage Bin, and Address layouts.",
            whenToUse = "Pick the layout that matches your task; the app scales typography and codes to your printer's exact DPI.",
            example = "Use Storage Bin for clear bin numbers with an optional inventory URL QR code."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MAKER_LABEL_SIZE,
            title = "Target Label Size",
            summary = "Sets the physical sticker dimensions (4x6, 4x4, 3x2, 2x1, or custom presets) for layout scaling.",
            whenToUse = "Always match the sticker roll installed in your printer so QR codes and borders do not clip.",
            example = "Pick 3\" x 2\" Label for pantry jars or 4\" x 6\" for large moving-box labels."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MAKER_WIFI_SECURITY,
            title = "Wi-Fi Security Type",
            summary = "Encodes WPA/WPA2, WEP, or Open network authentication inside the standard WIFI: QR payload.",
            whenToUse = "Match your router's security mode (almost all modern home/office networks use WPA).",
            example = "Select Open only for password-free guest networks."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MAKER_BORDER_FRAME,
            title = "Border Frame",
            summary = "Draws a crisp outer rectangle around the label to aid visual alignment and manual trimming.",
            whenToUse = "Keep ON for clean bin or address cards; turn OFF on small stickers if you want maximum content area.",
            example = "Enable Border Frame when printing 2\" x 1\" labels on a continuous roll so you see where to cut."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.MAKER_COPIES,
            title = "Label Copies (1-50)",
            summary = "Prints 1 to 50 identical copies of the generated label in a single job.",
            whenToUse = "Print multiple identical asset tags, return-address stickers, or Wi-Fi cards at once.",
            example = "Set Copies to 10 to print ten return-address labels for holiday cards."
        ),

        // Icons & Stickers
        FeatureHelpEntry(
            id = HelpTopicId.ICONS_BOOKENDS,
            title = "Bookend & Header/Footer Icons",
            summary = "Places crisp SVG/PNG icons at the ends of Text Banners or top/bottom of upright Notes.",
            whenToUse = "Add themed icons to make banners stand out; toggle Mirror to repeat the first icon at the opposite end.",
            example = "Add a star or arrow bookend and enable Mirror Left Icon to Right End for symmetrical framing."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.ICONS_LABEL_BADGE,
            title = "Label Badge Icon",
            summary = "Places an optional icon badge on your Quick Label (Solid, Hollow Outline, Invert, or Mirror, 12%-38% size).",
            whenToUse = "Use visual badges on storage bins, tool drawers, or warning labels for instant at-a-glance recognition.",
            example = "Add a lightbulb icon in Invert Badge style onto a 'SPARE BULBS' storage bin label."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.ICONS_OVERLAYS,
            title = "Freeform Sticker Overlays",
            summary = "Layers one or more movable, scalable, rotatable SVG/PNG stickers anywhere over banners or labels.",
            whenToUse = "Add stamps, badges, or decorative accents and drag X/Y position (5%-95%), Size (8%-75%), and +90 deg rotation.",
            example = "Place a 'FRAGILE' or birthday cake sticker at X: 85%, Y: 50% on a banner or label."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.ICONS_ADDONS,
            title = "Icon Add-Ons & Plugins (Zero-INTERNET)",
            summary = "Discovers external icon pack APKs offline or opens Obtainium to install optional icon libraries.",
            whenToUse = "Use Local SVG/PNG for your own files, or install the companion icon pack via Obtainium for 35,000+ searchable icons.",
            example = "Tap Browse Icons once an add-on is installed; context keywords from your banner auto-seed the search."
        ),

        // Printer Fleet & Hardware Profile
        FeatureHelpEntry(
            id = HelpTopicId.PRINTER_SAVED_FLEET,
            title = "Saved Printers Fleet",
            summary = "Stores multiple printer profiles concurrently; all linked printers appear in Android's System Print dialog.",
            whenToUse = "Tap a saved card to make it active for in-app printing, or tap the trash icon to unpublish and delete it.",
            example = "Keep an 8.5\" banner printer, a 4x6 label printer, and a 57 mm pocket printer saved side-by-side."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.PRINTER_QUICK_ADD,
            title = "Quick-Add Printer Templates",
            summary = "Creates a new printer profile pre-tuned with safe DPI, head width, protocol, bit order, and drain defaults.",
            whenToUse = "Tap the generic class matching your printer before or after pairing; vendor-neutral templates avoid guesswork.",
            example = "Choose the 8.5\" Wide 300 DPI template for letter-width portable thermal printers."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.PRINTER_HARDWARE_PROFILE,
            title = "Active Printer Hardware Profile",
            summary = "Edits wire protocol, link transport, DPI, printhead dots, cutter, bit order, and drain behavior for the active printer.",
            whenToUse = "Defaults work out of the box for known models; adjust these fields for rebranded clones or fine calibration.",
            example = "Rename your active profile and tune DPI or Bit Order if test strips appear scaled or scrambled."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.PRINTER_NICKNAME,
            title = "Printer Nickname",
            summary = "Friendly display name shown in the top bar and Android's System Print dialog.",
            whenToUse = "Give each printer a clear location or role name if you own more than one unit.",
            example = "Name printers 'Desk 4x6 Labeler' and 'Wide Banner 8.5\"' so family apps pick the right one."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.PRINTER_PROTOCOL_FAMILY,
            title = "Protocol Family",
            summary = "Selects the wire command language spoken by your printer (1F 11 + GS v 0, ESC/POS, or 51 78).",
            whenToUse = "If prints feed blank paper or print gibberish, switch Protocol Family and run a 1.2\" Banner Test.",
            example = "Switch a 57 mm pocket printer from ESC/POS Raster to Pocket BLE Framed (51 78) if it ignores ESC/POS."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.PRINTER_TRANSPORT_MODE,
            title = "Transport Mode",
            summary = "Chooses Auto (SPP -> BLE), Bluetooth Classic SPP, Bluetooth Low Energy (BLE), or USB-C OTG Cable.",
            whenToUse = "Use Auto normally; force BLE if Classic pairing fails; pick USB-C OTG for fastest zero-dropout long banners.",
            example = "Switch to USB-C OTG when printing a 25 ft Mega-Banner for maximum transfer speed."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.PRINTER_DPI,
            title = "Resolution (DPI: 72-600)",
            summary = "Sets dots per inch so physical inches, feet, QR sizes, and label dimensions print at true scale.",
            whenToUse = "Pocket 57 mm and 80 mm printers typically use 203 DPI; 8.5\" wide printers typically use 300 DPI.",
            example = "If a 4\" wide label prints 33% too big or too small, switch between 203 DPI and 300 DPI."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.PRINTER_HEAD_WIDTH,
            title = "Printhead Width (64-4096 dots)",
            summary = "Sets total printable pixel width of the thermal head (384 for 57 mm, 576 for 80 mm, 1200 for 4\", 2352 for 8.5\").",
            whenToUse = "Match your printer's physical head dots; wrong widths cause skewed diagonal lines or clipped margins.",
            example = "Set 384 dots for a 203 DPI 57 mm printer, or 2352 dots for a 300 DPI 8.5\" printer."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.PRINTER_AUTO_CUT,
            title = "Auto-Cut Mode",
            summary = "Sends ESC/POS cutter commands (Disabled, Partial Cut, Full Cut, or Feed + Partial Cut) after jobs.",
            whenToUse = "Enable Partial or Full Cut only on desktop/receipt printers equipped with a built-in mechanical cutter.",
            example = "Leave Disabled on portable tear-bar printers; select Feed + Partial Cut on desktop receipt printers."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.PRINTER_AUTO_DRAIN,
            title = "Auto-Scale Drain by Print Length",
            summary = "Calculates Bluetooth wait time from physical print length so links never close before the last line prints.",
            whenToUse = "Keep ON for reliable multi-foot banners; the app skips the spare time if the printer confirms completion.",
            example = "A 10 ft banner automatically scales its drain ceiling well past 8 seconds, while exiting early once finished."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.PRINTER_ESTIMATED_SPEED,
            title = "Estimated Print Speed (5-150 mm/s)",
            summary = "Tells Auto-Scale Drain how fast your printer feeds paper. On long prints the app also measures the speed and waits longer if the printer is slower.",
            whenToUse = "Lower speed (8-12 mm/s) if a slow pocket printer cuts off near the bottom; raise (30-50 mm/s) on fast printers.",
            example = "Set 12 mm/s for compact 57 mm pocket printers and 18-30 mm/s for wide desktop units."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.PRINTER_DRAIN_HOLD,
            title = "Minimum Disconnect / Drain Hold (0-180 s)",
            summary = "Floor seconds kept open after sending all bytes so the printer's internal RAM buffer finishes printing.",
            whenToUse = "Increase if the end of a label or banner stops mid-line when Bluetooth closes; tap Finish Now to skip anytime.",
            example = "Set 8-15 s for fast printers or 30 s for small-buffer BLE printers without completion telemetry."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.PRINTER_KEEP_CONNECTED,
            title = "Keep Bluetooth Connected",
            summary = "Holds the Bluetooth link open across back-to-back jobs until idle timeout or manual Disconnect.",
            whenToUse = "Enable during label batches or testing so you skip Bluetooth reconnect delays between every print.",
            example = "Turn ON while printing 15 shipping labels one by one from a shipping app."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.PRINTER_IDLE_DISCONNECT,
            title = "Idle Auto-Disconnect (1-15 min)",
            summary = "Automatically closes a held Bluetooth session after inactivity so your phone and printer save battery.",
            whenToUse = "Use 2-5 min for active label sessions; increase up to 15 min for workbench use.",
            example = "Set 3 min to keep rapid reprints instant without leaving Bluetooth open all afternoon."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.PRINTER_BIT_ORDER,
            title = "Bitmap Bit Order (MSB vs. LSB)",
            summary = "Controls left-to-right bit packing inside each 8-pixel byte (MSB First or LSB First).",
            whenToUse = "Leave on Protocol Default unless 8-pixel vertical columns appear mirrored or scrambled across the page.",
            example = "If text looks jagged in 8-dot horizontal chunks, switch from MSB First to LSB First."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.PRINTER_DISCOVERY,
            title = "Bluetooth & USB-C OTG Discovery",
            summary = "Lists connected USB OTG printers, paired Bluetooth devices, and scanned BLE/SPP printers to link or add.",
            whenToUse = "Tap Turn on Bluetooth if it is off, Scan Bluetooth for un-paired BLE printers, Refresh after plugging in USB-C OTG, or tap any device to link.",
            example = "Plug in a USB-C OTG cable, tap Refresh, and tap the detected USB printer card to grant USB access."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.PRINTER_HARDWARE_STATUS,
            title = "Hardware Status & Raw Hex",
            summary = "Polls battery level, paper presence, cover latch, overheat flag, and raw hex response from the printer.",
            whenToUse = "Tap Check Status before a long banner or when a job stalls to spot low battery, out-of-paper, or overheat.",
            example = "Include the 'Raw RX:' hex line if documenting an unsupported printer firmware revision."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.PRINTER_CALIBRATION,
            title = "Calibration & Test Prints",
            summary = "Prints compact 1.2\" Banner, Label, or Fan-Fold test strips, or feeds blank paper to verify setup.",
            whenToUse = "Run 1.2\" Banner Test right after adding a printer to confirm width, alignment, and darkness quickly.",
            example = "Tap Feed Paper to advance 6 units without printing so you can tear off a finished sheet cleanly."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.PRINTER_HISTORY,
            title = "Recent Jobs (One-Tap Re-Print)",
            summary = "Lists recently printed banners, labels, and documents locally so you can reprint them in one tap.",
            whenToUse = "Tap any past job to send it straight to the active printer again without reloading the file. Wi-Fi labels ask for the password again because it is never saved.",
            example = "Re-print a shipping label or banner strip immediately if paper jammed on the first attempt."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.PRINTER_LOGS,
            title = "Diagnostic Log",
            summary = "Shows timestamped connection, byte-count, flow-control, and error events for troubleshooting.",
            whenToUse = "Check here if Bluetooth drops, BLE characteristic lookup fails, or a USB transfer reports an error.",
            example = "Read the last 5 lines after a failed print to see whether SPP or BLE GATT was attempted."
        ),

        // Driver Settings
        FeatureHelpEntry(
            id = HelpTopicId.DRIVER_SYSTEM_PRINT,
            title = "Android System Print Driver",
            summary = "Opens Android Printing Settings so you can enable 'Thermal Banner Printer Driver' for all apps.",
            whenToUse = "Enable once after installing the app so Chrome, Gmail, Photos, and PDF apps see all your saved printers.",
            example = "Tap Open Android Print Settings -> Thermal Banner Printer Driver -> toggle On."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.DRIVER_SYSTEM_PRINT_LENGTH,
            title = "Banner Length from the Print Dialog",
            summary = "Decides whether a one-page job keeps its own proportions or prints at exactly the banner length picked in Android's Print dialog.",
            whenToUse = "Keep the page's shape unless you often need exact lengths; multi-page jobs always keep their shape, and each job can be changed on the Pictures tab.",
            example = "A Letter page sent with a 3 ft banner size prints about 11\" long, or stretched to 3 ft if you choose the picked length."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.DRIVER_HELP_HINTS,
            title = "Show Inline Help Hints",
            summary = "Shows a tip on each tab and, in Advanced Mode, a short explanation under every control (tap ? anytime).",
            whenToUse = "Keep ON while learning the app or tuning a new printer; turn OFF for a tighter, minimal layout.",
            example = "Toggle OFF once your printers are calibrated and you want fewer lines on screen."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.DRIVER_CUSTOM_PRESETS,
            title = "Custom Media Sizes",
            summary = "Saves custom millimeter label dimensions (W x H mm + sensor type) for both in-app tabs and System Print.",
            whenToUse = "Create presets for specialty sticker rolls such as 50x30 mm address tags, 57x40 mm receipts, or square labels.",
            example = "Enter Name 'Jar Tag', W '50', H '30', select Gap / Die-Cut Labels, and tap Save Custom Label Preset."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.DRIVER_ROLL_WIDTH,
            title = "Active Roll Paper Width",
            summary = "Matches layout width to narrower paper loaded inside a wide-format printer (8.5\", A4, 110, 80, 53 mm).",
            whenToUse = "Change this whenever you load narrower receipt or label paper inside an 8.5\" adjustable-guide printer.",
            example = "Select 110mm Roll or 80mm Roll when feeding narrow continuous rolls with adjustable paper guides."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.DRIVER_LABEL_ALIGNMENT,
            title = "Label Horizontal Alignment",
            summary = "Positions labels at native width or aligns them Left, Center, or Right across a wider printhead.",
            whenToUse = "Use Center or Left/Right if narrower 4x6 or 3x2 labels shift off-center on an 8.5\" adjustable-guide printer.",
            example = "Set Center (Full Head) if your printer centers small label rolls in the middle of the paper tray."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.DRIVER_LABEL_OFFSET,
            title = "Label Horizontal Offset (-15 to +15 mm)",
            summary = "Micro-nudges label graphics left (-) or right (+) in 0.5 mm steps to match physical paper guides.",
            whenToUse = "Tune after running Label Test if borders print slightly too close to one edge of a sticker.",
            example = "Adjust +2.0 mm if the printed border sits 2 mm too far left on your die-cut sticker."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.DRIVER_LABEL_POST_FEED,
            title = "Post-Label Feed (0-6 units)",
            summary = "Adds extra blank paper feed after each label; 0 relies on the printer's gap/black-mark sensor.",
            whenToUse = "Leave at 0 for gap-sensor printers; raise to 1-3 units if labels stop short of the tear bar.",
            example = "Set 2 units when printing continuous un-gapped sticker rolls that need tear-off clearance."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.DRIVER_FANFOLD_TRIM,
            title = "Fan-Fold Sheet Length Trim (-10 to +10 mm)",
            summary = "Adjusts rendered page height in 0.5 mm increments to prevent cumulative drift across fan-fold sheets.",
            whenToUse = "Run Fan-Fold Test across 2-3 sheets; trim negative (-) if pages creep down, or positive (+) if short.",
            example = "Set -2.0 mm if Page 2 starts slightly below the perforation line on plain fan-fold paper."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.DRIVER_DARKNESS,
            title = "Print Darkness",
            summary = "Controls thermal head burn energy (Printer Default, Light, Medium, or Dark).",
            whenToUse = "Use Light/Medium for crisp text and cooler heads; choose Dark for faded thermal paper or bold solids.",
            example = "Pick Dark for heavy shipping barcodes, or Light/Medium for long shaded photo banners."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.DRIVER_DITHER_MODE,
            title = "Dither Mode",
            summary = "Converts gray shades to black/white dots via Floyd-Steinberg, high-contrast Atkinson, or Hard Threshold.",
            whenToUse = "Use Floyd-Steinberg for photos, Atkinson for clean illustrations/text-over-art, and Threshold for pure black/white.",
            example = "Switch to Hard B&W Threshold for diagrams or CAD schematics so crisp lines never turn into stippled dots."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.DRIVER_BLOCK_MODE,
            title = "Transfer Block Mode",
            summary = "Sends raster rows in Seamless tall blocks (up to 18 ft) or small 255-line Chunked blocks.",
            whenToUse = "Use Seamless on wide-format printers for smooth speed; switch to Chunked 255 if long prints drop lines.",
            example = "If a 57 mm pocket printer stalls or corrupts after 10 inches, select Chunked (255 lines/block)."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.DRIVER_COOLDOWN,
            title = "Thermal Cooldown Pause",
            summary = "Inserts an automatic 2-15 s pause every 1-10 ft during long banner jobs to prevent thermal head overheating. Sheets and labels print without pauses.",
            whenToUse = "Enable when printing dense dark photos or solid multi-foot banners on portable battery printers.",
            example = "Set a 5 s pause every 3 ft on dense photo banners so the printer never trips its overheat protection."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.DRIVER_PACING_DELAY,
            title = "Bluetooth Pacing Delay (0-25 ms)",
            summary = "Adds a brief pause between Bluetooth packets so slow printer buffers do not overflow.",
            whenToUse = "Keep 2-4 ms normally; raise to 6-12 ms if lines drop or garble; lower to 0-2 ms over fast USB/BLE.",
            example = "Bump pacing from 4 ms to 8 ms if a compact BLE printer drops raster rows mid-banner."
        ),
        FeatureHelpEntry(
            id = HelpTopicId.DRIVER_TEAR_FEED,
            title = "Banner Tear-Off Feed (0-10 units)",
            summary = "Feeds extra blank paper at the end of a banner so the last line clears the printer's serrated tear bar.",
            whenToUse = "Increase if the end of your banner stops inside the printer slot; decrease to reduce blank tail waste.",
            example = "Set 3-4 units on portable roll printers so the bottom border clears the metal tear edge."
        )
    )

    val entries: Map<HelpTopicId, FeatureHelpEntry> = entryList.associateBy { it.id }

    fun get(id: HelpTopicId): FeatureHelpEntry = entries.getValue(id)
}
