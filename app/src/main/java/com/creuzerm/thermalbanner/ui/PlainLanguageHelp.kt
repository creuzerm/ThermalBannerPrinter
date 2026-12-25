package com.creuzerm.thermalbanner.ui

/**
 * Plain-language help written for early teens (and anyone new to printing).
 *
 * Every control has a short everyday label and explanation, linked to the proper terms so readers
 * learn the real vocabulary. The technical wording stays in [FeatureHelpCatalog].
 */
enum class GlossaryTerm(val word: String, val meaning: String) {
    THERMAL_PRINTER("Thermal printer", "A printer that draws with heat instead of ink. The paper has a coating that turns black where it gets hot."),
    PRINTHEAD("Printhead", "The strip of tiny heaters inside the printer. Paper slides past it and each heater can make one dot."),
    DOT("Dot", "The smallest mark the printer can make. Everything you print is built from lots of them."),
    DPI("DPI (dots per inch)", "How many dots fit in one inch. More dots means smoother, sharper printing."),
    ROLL("Roll paper (continuous paper)", "One long strip of paper wound up like a paper towel. It has no pages, so prints can be very long."),
    FAN_FOLD("Fan-fold paper", "Sheets joined end to end and folded in a zigzag stack. You tear them apart along the little holes."),
    DIE_CUT("Die-cut labels", "Stickers already cut to shape, sitting on a shiny backing strip with a small space between each one."),
    SENSOR("Sensor", "A tiny electronic eye in the printer that spots where one label or sheet ends and the next begins."),
    BLACK_MARK("Black mark", "A dark bar printed on the back of some paper so the sensor knows where each sheet starts."),
    ONE_BIT("1-bit image", "A picture made only of black and white, with no grays. Thermal printers can only print this kind."),
    DITHERING("Dithering", "A trick for faking gray: black dots spread out look light, and dots packed together look dark."),
    THRESHOLD("Threshold", "The cut-off point between black and white. Anything darker becomes black and anything lighter becomes white."),
    CONTRAST("Contrast", "How different the dark parts and light parts of a picture are."),
    BRIGHTNESS("Brightness", "How light or dark the whole picture is."),
    INVERT("Invert", "Swap the colors, so black turns white and white turns black."),
    MIRROR("Mirror", "Flip left and right, like looking in a mirror."),
    CROP("Crop", "Cut away the edges of a picture so only the part you want is left."),
    SCALE("Scale", "Make something bigger or smaller without changing its shape."),
    TILING("Tiling", "Splitting one big picture into strips that you print one by one and tape together."),
    FONT("Font", "The style of the letters. Some are plain, some are fancy."),
    POINT_SIZE("Point size (pt)", "How font size is measured. 72 points is one inch tall, so 36 pt is about half an inch."),
    ALIGNMENT("Alignment", "Which side things line up on: left, right, or the center."),
    QR_CODE("QR code", "A square pattern that a phone camera can read, usually to open a web page or join Wi-Fi."),
    BARCODE("Barcode (Code 128)", "Stripes that a scanner reads as letters and numbers. Code 128 is a common type."),
    SSID("SSID", "The proper name for a Wi-Fi network's name, the one you see in the list on your phone."),
    WPA("WPA", "The lock that protects most home Wi-Fi. WEP is an old, weak lock, and Open means no password."),
    PDF("PDF", "A file that keeps a document looking the same on every device. Tickets and forms are often PDFs."),
    PRINT_DRIVER("Print driver", "The translator between your apps and the printer. It lets other apps print here."),
    PROTOCOL("Protocol", "The language a printer understands. If the app speaks the wrong one, you get blank paper or nonsense."),
    BLUETOOTH_CLASSIC("Bluetooth Classic (SPP)", "The older kind of Bluetooth connection, good for sending lots of data."),
    BLE("BLE (Bluetooth Low Energy)", "A newer kind of Bluetooth that uses less battery. Many small pocket printers use it."),
    USB_OTG("USB OTG", "Plugging another gadget, like a printer, straight into your phone or tablet with a cable."),
    BUFFER("Buffer", "The printer's short-term memory. It holds what we sent until the printer gets around to printing it."),
    DRAIN("Drain time", "Waiting for the printer to finish what is in its buffer before we disconnect."),
    PACING("Pacing", "Sending data with tiny pauses so a slow printer can keep up."),
    BIT_ORDER("Bit order", "Dots are sent in groups of eight. This is which end of the group goes first."),
    CALIBRATION("Calibration", "Doing a test print, then making small changes until it all lines up."),
    PLUGIN("Plug-in (add-on)", "A small extra app that adds something new to this one, like more icons."),
    LOG("Log", "A diary the app keeps of what happened. It helps to work out what went wrong.")
}

/** Everyday wording for one [HelpTopicId], with the proper terms it teaches. */
data class PlainHelp(
    val label: String,
    val text: String,
    val terms: List<GlossaryTerm>
)

object PlainLanguageHelp {

    private fun plain(label: String, text: String, vararg terms: GlossaryTerm) =
        PlainHelp(label, text, terms.toList())

    val entries: Map<HelpTopicId, PlainHelp> = mapOf(
        // Tabs
        HelpTopicId.TAB_BANNER to plain(
            "Make a banner or note",
            "Type some words, pick a look, and tap Print. Banner makes a big sideways sign. Note prints normal text you can read down the paper.",
            GlossaryTerm.THERMAL_PRINTER, GlossaryTerm.ROLL
        ),
        HelpTopicId.TAB_DOCS to plain(
            "Print a picture or PDF",
            "Pick a picture or PDF. Choose the paper that is in the printer. Check the preview, then tap Print.",
            GlossaryTerm.PDF, GlossaryTerm.THERMAL_PRINTER
        ),
        HelpTopicId.TAB_MAKER to plain(
            "Make a label",
            "Make a sticker with a QR code, a barcode, a box name, or an address. Pick a kind, fill in the blanks, and tap Print.",
            GlossaryTerm.QR_CODE, GlossaryTerm.BARCODE
        ),
        HelpTopicId.TAB_PRINTER to plain(
            "Your printers",
            "Pick which printer to use, add a new one, or do a quick test print to check that it works.",
            GlossaryTerm.THERMAL_PRINTER
        ),
        HelpTopicId.TAB_DRIVER to plain(
            "Fine tuning",
            "Extra controls for how the printer behaves. You can leave these alone unless a print comes out wrong.",
            GlossaryTerm.PRINT_DRIVER, GlossaryTerm.CALIBRATION
        ),

        // Banner & notes
        HelpTopicId.TEXT_PRINT_MODE to plain(
            "What are you making?",
            "Banner turns the words sideways so they run along the paper in giant letters. Note keeps them the right way up, like a list or a letter.",
            GlossaryTerm.ROLL
        ),
        HelpTopicId.TEXT_SHARED_DEFAULT to plain(
            "When another app shares text here",
            "You can send words to this app with the Share button in other apps. This picks whether they start as a banner or a note.",
        ),
        HelpTopicId.TEXT_PREVIEW_TOGGLES to plain(
            "Flip, swap, or preview dots",
            "Printer dots shows how it will really look on paper. Flip is for signs taped inside a window. Swap colors makes white letters on black.",
            GlossaryTerm.ONE_BIT, GlossaryTerm.MIRROR, GlossaryTerm.INVERT
        ),
        HelpTopicId.TEXT_NOTE_FONT_SIZE to plain(
            "Letter size",
            "Bigger numbers make bigger letters. Around 18 is good for reading up close, and 36 or more can be read from across a room.",
            GlossaryTerm.POINT_SIZE
        ),
        HelpTopicId.TEXT_NOTE_ALIGNMENT to plain(
            "Line up the words",
            "Left is best for lists and long text. Center looks good for invitations and short messages.",
            GlossaryTerm.ALIGNMENT
        ),
        HelpTopicId.TEXT_NOTE_LINE_SPACING to plain(
            "Space between lines",
            "Compact saves paper. Relaxed leaves room to write or tick things off with a pen.",
        ),
        HelpTopicId.TEXT_MEGA_BANNER to plain(
            "How tall?",
            "1× fits on one strip of paper. 2×, 3×, or 4× prints extra strips that you tape together to make a really tall banner. Each strip uses more paper.",
            GlossaryTerm.TILING
        ),
        HelpTopicId.TEXT_LETTER_STYLE to plain(
            "Letter style",
            "Solid letters are all black. Outline letters are empty inside, so you can color them in. Outlines also keep the printer cooler on long banners.",
            GlossaryTerm.PRINTHEAD
        ),
        HelpTopicId.TEXT_FONT to plain(
            "Font",
            "Changes the shape of the letters. Condensed is narrow, so more words fit on a shorter banner.",
            GlossaryTerm.FONT
        ),
        HelpTopicId.TEXT_BORDER to plain(
            "Border",
            "Draws a frame around the outside. It can also show you where to cut.",
        ),
        HelpTopicId.TEXT_AUTO_LENGTH to plain(
            "Pick the length for me",
            "Leave this on and the banner will be as long as the words need. Turn it off to choose an exact length, like the width of a table.",
            GlossaryTerm.ROLL
        ),

        // Pictures, PDFs, sheets & labels
        HelpTopicId.MEDIA_PRINT_MODE to plain(
            "What paper is in the printer?",
            "Look at the paper first. A long roll has no gaps. Folded sheets come in a zigzag stack. Stickers peel off a shiny backing.",
            GlossaryTerm.ROLL, GlossaryTerm.FAN_FOLD, GlossaryTerm.DIE_CUT
        ),
        HelpTopicId.MEDIA_FANFOLD_SIZE to plain(
            "Sheet size",
            "Pick the size of one sheet. Letter is the usual size in the US. A4 is used in most other countries.",
            GlossaryTerm.FAN_FOLD
        ),
        HelpTopicId.MEDIA_FANFOLD_SENSOR to plain(
            "How the printer finds each sheet",
            "Look at the back of the paper. If it has dark bars, choose Black Mark. If the back is plain, choose Plain.",
            GlossaryTerm.SENSOR, GlossaryTerm.BLACK_MARK
        ),
        HelpTopicId.MEDIA_LABEL_SIZE to plain(
            "Sticker size",
            "Pick the size that matches the stickers in the printer. If you are not sure, measure one: width first, then height.",
            GlossaryTerm.DIE_CUT
        ),
        HelpTopicId.MEDIA_LABEL_SENSOR to plain(
            "How the printer finds each sticker",
            "Most stickers have small spaces between them, so choose Gap. Choose Continuous if the paper has no spaces at all.",
            GlossaryTerm.SENSOR, GlossaryTerm.BLACK_MARK, GlossaryTerm.DIE_CUT
        ),
        HelpTopicId.MEDIA_QUICK_TOGGLES to plain(
            "Quick fixes",
            "Fix faded picture makes the darks darker and the lights lighter. Clean background turns light gray paper white, which is great for photos of drawings.",
            GlossaryTerm.CONTRAST, GlossaryTerm.ONE_BIT
        ),
        HelpTopicId.MEDIA_CROP_PRESET to plain(
            "Which part to print",
            "Print the whole thing, just one half, or draw your own box. Auto trims the empty white edges for you.",
            GlossaryTerm.CROP
        ),
        HelpTopicId.MEDIA_CRISP_BARCODE to plain(
            "Sharp barcodes",
            "Makes everything pure black or pure white so scanners can read codes easily. Turn it off when you print a photo on a sticker.",
            GlossaryTerm.THRESHOLD, GlossaryTerm.BARCODE
        ),
        HelpTopicId.MEDIA_FIT_MODE to plain(
            "Fit or fill",
            "Fit shows the whole picture and may leave white edges. Fill covers all of the paper but may cut off the sides.",
            GlossaryTerm.CROP
        ),
        HelpTopicId.MEDIA_CONTENT_SCALE to plain(
            "Zoom",
            "Makes the picture bigger or smaller on the paper. 100% is normal. Try 90% if the edges are getting cut off.",
            GlossaryTerm.SCALE
        ),
        HelpTopicId.MEDIA_PAGE_RANGE to plain(
            "Which pages?",
            "Leave this empty to print every page. To print only some, type their numbers, like 1-2, 4.",
            GlossaryTerm.PDF
        ),
        HelpTopicId.MEDIA_REVERSE_ORDER to plain(
            "Last page first",
            "Prints backwards so page 1 ends up on top of the pile and you do not have to sort it.",
        ),
        HelpTopicId.MEDIA_AUTO_ROTATE to plain(
            "Turn wide pictures",
            "Turns a wide picture on its side. It runs along the paper and comes out big, not tiny.",
        ),
        HelpTopicId.MEDIA_MEGA_BANNER to plain(
            "Poster size",
            "1× prints on one strip. 2×, 3×, or 4× splits the picture into strips that you tape side by side to make a poster.",
            GlossaryTerm.TILING
        ),
        HelpTopicId.MEDIA_SEAMLESS_PDF to plain(
            "Join the pages",
            "Removes the empty space between pages so they join up into one long print.",
            GlossaryTerm.PDF, GlossaryTerm.ROLL
        ),
        HelpTopicId.MEDIA_BANNER_LENGTH to plain(
            "Length",
            "Auto keeps the picture's real shape. If you choose a length yourself, the picture may look stretched or squashed.",
            GlossaryTerm.SCALE
        ),
        HelpTopicId.MEDIA_COPIES to plain(
            "How many?",
            "How many times to print it. Print one first to check it, then print the rest.",
        ),
        HelpTopicId.MEDIA_TONE_CONTRAST to plain(
            "Light and dark",
            "Sliders for making a picture lighter, darker, or bolder. Watch the preview while you move them, and tap Reset to start again.",
            GlossaryTerm.BRIGHTNESS, GlossaryTerm.CONTRAST, GlossaryTerm.THRESHOLD, GlossaryTerm.DITHERING
        ),

        // Label maker
        HelpTopicId.MAKER_TEMPLATE to plain(
            "What kind of label?",
            "QR codes open a link or show text on a phone. A Wi-Fi label lets guests join without typing. Box labels help you find things later.",
            GlossaryTerm.QR_CODE, GlossaryTerm.BARCODE
        ),
        HelpTopicId.MAKER_LABEL_SIZE to plain(
            "Sticker size",
            "Pick the size that matches the stickers in the printer, or part of your label could get cut off.",
            GlossaryTerm.DIE_CUT
        ),
        HelpTopicId.MAKER_WIFI_SECURITY to plain(
            "Wi-Fi lock type",
            "Almost every home uses WPA, so leave it on that. Choose Open only if the Wi-Fi has no password.",
            GlossaryTerm.WPA, GlossaryTerm.SSID
        ),
        HelpTopicId.MAKER_BORDER_FRAME to plain(
            "Border",
            "Draws a line around the edge of the label. It looks neat and shows you where to cut.",
        ),
        HelpTopicId.MAKER_COPIES to plain(
            "How many?",
            "How many of the same label to print. Print one first to check it.",
        ),

        // Icons & stickers
        HelpTopicId.ICONS_BOOKENDS to plain(
            "Pictures at the ends",
            "Puts a small picture, like a star or a heart, at the start and end of your banner or note.",
            GlossaryTerm.MIRROR
        ),
        HelpTopicId.ICONS_LABEL_BADGE to plain(
            "Small picture on the label",
            "Adds one little picture to your label, so you can tell what it is without reading it.",
        ),
        HelpTopicId.ICONS_OVERLAYS to plain(
            "Stickers on top",
            "Adds pictures anywhere you like. Use the sliders to move them around and change their size.",
        ),
        HelpTopicId.ICONS_ADDONS to plain(
            "More icons",
            "You can install another app that gives you thousands of small pictures. Ask an adult before you install anything.",
            GlossaryTerm.PLUGIN
        ),

        // Printers
        HelpTopicId.PRINTER_SAVED_FLEET to plain(
            "My printers",
            "Tap a printer to use it. The one with the check mark is the one that will print.",
        ),
        HelpTopicId.PRINTER_QUICK_ADD to plain(
            "Add by type",
            "If the app does not recognize your printer, pick the kind that looks most like yours. Then tap your printer in the list to connect it.",
            GlossaryTerm.PROTOCOL
        ),
        HelpTopicId.PRINTER_HARDWARE_PROFILE to plain(
            "Printer details",
            "Facts about how this printer is built. They are filled in for you, and the wrong numbers can make prints come out scrambled.",
            GlossaryTerm.DPI, GlossaryTerm.PRINTHEAD, GlossaryTerm.PROTOCOL
        ),
        HelpTopicId.PRINTER_NICKNAME to plain(
            "Printer name",
            "Give the printer a name you will recognize, like Kitchen printer. You will see it when you print from other apps too.",
        ),
        HelpTopicId.PRINTER_PROTOCOL_FAMILY to plain(
            "Printer language",
            "Printers do not all speak the same language. If you get blank paper or nonsense, try another one and do a test print.",
            GlossaryTerm.PROTOCOL
        ),
        HelpTopicId.PRINTER_TRANSPORT_MODE to plain(
            "How it connects",
            "Auto works out the Bluetooth type for you. Choose the cable option if the printer is plugged in.",
            GlossaryTerm.BLUETOOTH_CLASSIC, GlossaryTerm.BLE, GlossaryTerm.USB_OTG
        ),
        HelpTopicId.PRINTER_DPI to plain(
            "Sharpness",
            "How many dots the printer makes in each inch. It has to match your printer, or things will print too big or too small.",
            GlossaryTerm.DPI, GlossaryTerm.DOT
        ),
        HelpTopicId.PRINTER_HEAD_WIDTH to plain(
            "Dots across the paper",
            "How many dots the printer can make in one row. If this is wrong, the picture may lean over or get cut off.",
            GlossaryTerm.PRINTHEAD, GlossaryTerm.DOT
        ),
        HelpTopicId.PRINTER_AUTO_CUT to plain(
            "Cut the paper for me",
            "Only works if your printer has a blade inside. Pocket printers do not, so leave it off and tear the paper by hand.",
        ),
        HelpTopicId.PRINTER_AUTO_DRAIN to plain(
            "Wait longer for long prints",
            "Gives the printer enough time to finish before we disconnect. Leave this on.",
            GlossaryTerm.DRAIN, GlossaryTerm.BUFFER
        ),
        HelpTopicId.PRINTER_ESTIMATED_SPEED to plain(
            "Printer speed",
            "A guess at how fast the paper moves, used to work out how long to wait. Choose a lower number if the end of a print goes missing.",
            GlossaryTerm.DRAIN
        ),
        HelpTopicId.PRINTER_DRAIN_HOLD to plain(
            "Shortest wait at the end",
            "The least time we stay connected after sending everything. Make it longer if prints stop before the end.",
            GlossaryTerm.DRAIN, GlossaryTerm.BUFFER
        ),
        HelpTopicId.PRINTER_KEEP_CONNECTED to plain(
            "Stay connected",
            "Keeps talking to the printer between prints, so the next one starts faster. It uses a bit more battery.",
        ),
        HelpTopicId.PRINTER_IDLE_DISCONNECT to plain(
            "Disconnect after",
            "How long to stay connected when nobody is printing.",
        ),
        HelpTopicId.PRINTER_BIT_ORDER to plain(
            "Dot order",
            "Leave this alone unless prints look like they were chopped into thin strips and each strip was flipped.",
            GlossaryTerm.BIT_ORDER, GlossaryTerm.DOT
        ),
        HelpTopicId.PRINTER_DISCOVERY to plain(
            "Find a printer",
            "Turn the printer on, keep it close, and tap Look for printers. Then tap its name in the list. If Bluetooth is off, tap Turn on Bluetooth first.",
            GlossaryTerm.BLE, GlossaryTerm.USB_OTG
        ),
        HelpTopicId.PRINTER_HARDWARE_STATUS to plain(
            "Check the printer",
            "Asks the printer how it is doing: battery, paper, lid, and whether it is too hot. Some printers do not answer.",
            GlossaryTerm.PRINTHEAD
        ),
        HelpTopicId.PRINTER_CALIBRATION to plain(
            "Test print",
            "Prints a short strip so you can check that everything works before you use a lot of paper.",
            GlossaryTerm.CALIBRATION
        ),
        HelpTopicId.PRINTER_HISTORY to plain(
            "Print again",
            "Your last prints. Tapping one starts printing it straight away. For a Wi-Fi label, you type the password again, because the app never saves it.",
        ),
        HelpTopicId.PRINTER_LOGS to plain(
            "What happened",
            "A list of everything the app did, with the time. It is useful when an adult is helping you fix a problem.",
            GlossaryTerm.LOG
        ),

        // Driver settings
        HelpTopicId.DRIVER_SYSTEM_PRINT to plain(
            "Print from other apps",
            "Turn this on once, and you can use Print in Chrome, Gmail, Photos, and other apps to send things to your printers.",
            GlossaryTerm.PRINT_DRIVER
        ),
        HelpTopicId.DRIVER_SYSTEM_PRINT_LENGTH to plain(
            "Banner length from other apps",
            "Other apps let you pick a banner length when you print. Keep the page's shape and it never looks stretched. Or use the length you picked, and it will fit that space.",
            GlossaryTerm.PRINT_DRIVER, GlossaryTerm.SCALE
        ),
        HelpTopicId.DRIVER_HELP_HINTS to plain(
            "Show tips",
            "Shows a short tip at the top of each screen. You can still tap any question mark when tips are off.",
        ),
        HelpTopicId.DRIVER_CUSTOM_PRESETS to plain(
            "My own sticker sizes",
            "If your stickers are not in the list, measure one in millimeters and save it here with a name.",
            GlossaryTerm.DIE_CUT, GlossaryTerm.SENSOR
        ),
        HelpTopicId.DRIVER_ROLL_WIDTH to plain(
            "How wide is the paper?",
            "Pick the width of the roll in the printer. If this is too wide, the edges of your print will miss the paper.",
            GlossaryTerm.ROLL
        ),
        HelpTopicId.DRIVER_LABEL_ALIGNMENT to plain(
            "Where the stickers sit",
            "Small stickers may sit on the left, middle, or right of a wide printer. Pick the side where yours sit.",
            GlossaryTerm.ALIGNMENT, GlossaryTerm.PRINTHEAD
        ),
        HelpTopicId.DRIVER_LABEL_OFFSET to plain(
            "Nudge left or right",
            "Moves the print over by a tiny amount if it is not quite centered on the sticker.",
            GlossaryTerm.CALIBRATION
        ),
        HelpTopicId.DRIVER_LABEL_POST_FEED to plain(
            "Extra paper after each label",
            "Pushes out a little blank paper after each label, which makes it easier to tear off.",
        ),
        HelpTopicId.DRIVER_FANFOLD_TRIM to plain(
            "Fix sheets that creep",
            "If each page starts a little lower than the one before, use this to pull them back into line.",
            GlossaryTerm.FAN_FOLD, GlossaryTerm.CALIBRATION
        ),
        HelpTopicId.DRIVER_DARKNESS to plain(
            "How dark?",
            "More heat makes darker prints. Try Dark if your print looks faded. Choose Light if it looks smudgy or the printer gets hot.",
            GlossaryTerm.THERMAL_PRINTER, GlossaryTerm.PRINTHEAD
        ),
        HelpTopicId.DRIVER_DITHER_MODE to plain(
            "How grays are printed",
            "The printer only has black, so grays are made from dots. Floyd-Steinberg is good for photos. Threshold is best for text and line drawings.",
            GlossaryTerm.DITHERING, GlossaryTerm.THRESHOLD, GlossaryTerm.ONE_BIT
        ),
        HelpTopicId.DRIVER_BLOCK_MODE to plain(
            "Big pieces or small pieces",
            "How much of the picture we send at once. Small pieces are safer for pocket printers that lose lines on long prints.",
            GlossaryTerm.BUFFER
        ),
        HelpTopicId.DRIVER_COOLDOWN to plain(
            "Rest breaks",
            "Pauses during long banners so the printer does not get too hot. This helps with big dark pictures. Sheets and labels print without breaks.",
            GlossaryTerm.PRINTHEAD
        ),
        HelpTopicId.DRIVER_PACING_DELAY to plain(
            "Slow down sending",
            "Adds tiny pauses while sending. Raise it a little if lines go missing from your prints.",
            GlossaryTerm.PACING, GlossaryTerm.BUFFER
        ),
        HelpTopicId.DRIVER_TEAR_FEED to plain(
            "Extra paper at the end",
            "Pushes out some blank paper after a banner so you do not tear through the last bit.",
        )
    )

    fun get(id: HelpTopicId): PlainHelp = entries.getValue(id)
}
