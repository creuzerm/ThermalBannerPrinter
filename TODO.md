# TODO — Shared Work List

The one work list for this repository, shared by the owner, Claude, and Antigravity. [PRD.md](PRD.md) says what the product should do; this file says what is left. Workflow rules are in [AGENTS.md](AGENTS.md).

**Using this file**
- To claim an item, set **Owner** to `claude`, `antigravity`, or a person, add the branch, and push that change before starting.
- When done, delete the row, add a line under **Done**, and update the matching PRD status in the same change.
- New items take the next unused number. Never reuse one. **Next ID: T-42**
- This repository is public: no passwords, MAC addresses, or personal details here.

## Needs the owner

| ID | Item |
| :--- | :--- |
| **T-1** | Record the exact models tested: a couple of Core Innovations printers and one Phomemo the owner recalls as about "835M" (check the label). Also record whether each used Classic Bluetooth or BLE, and whether USB has been tried (PRD section 7). |
| **T-9** | Confirm or change the **Proposed** decisions D-2, D-4 to D-6, D-8 and D-9 (PRD section 10), and the priorities (PRD section 11). |
| **T-27** | Turn on Dependabot alerts and security updates (Settings → Code security). They are off, so nothing warns about known problems in the libraries the app uses. |
| **T-39** | Protect `main` on GitHub: require a pull request and passing CI, and block force pushes. It has no protection today. |

## Now: reliability & privacy

| ID | Item | PRD | Owner / branch |
| :--- | :--- | :--- | :--- |
| **T-3** | Key `ThermalPrintJobBridge` by job ID so a second job cannot cancel or receive progress from the first; make cancelling from Android stop the active print; add a visible queue. | PRINT-5, ENG-6 | — |
| **T-4** | Save full settings (crop, tiles, tone, length, icons, custom size) in history so reprints match; handle missing source files. Until then `reprintHistoryEntry` keeps the crop, tiles, tone, and `selectedCustomPresetId` that are on screen, so a reprint can use the wrong label size. | HIST-2, HIST-3 | — |
| **T-32** | Stop treating other USB devices as printers: `ThermalUsbTransport.KNOWN_VIDS` accepts any device with those vendor IDs, including common chip makers' IDs. (The Bluetooth name match was tightened on 2026-12-25.) A found printer is now offered, not saved by itself (D-10), so this matters less. | UX-3, UX-8 | — |

## Next: planned experience

| ID | Item | PRD | Owner / branch |
| :--- | :--- | :--- | :--- |
| **T-11** | Guided setup checklist with live driver status and a test print. | UX-2, UX-6 | — |
| **T-37** | Keep unfinished text, the chosen picture, and a waiting Android job when Android closes the app in the background. | NFR-9 | — |
| **T-13** | Focused preview sheet for jobs arriving from Android Print. | PRINT-4 | — |
| **T-15** | Cut-mark toggle for text, image, and PDF Mega-Banners. | BAN-5 | — |
| **T-16** | Check printer status before printing and report mid-job faults. | ENG-8 | — |

## Check & fix

| ID | Item | PRD | Owner / branch |
| :--- | :--- | :--- | :--- |
| **T-19** | History records a job before checking that it can start, so prints that never ran are listed. Moving `recordHistory` after the checks is simple, but four existing tests rely on the old order with no printer linked; they need the fake printer socket from `PrintSurvivesClosingAppTest` first. | HIST-1 | — |

## Maintenance

| ID | Item | PRD | Owner / branch |
| :--- | :--- | :--- | :--- |
| **T-20** | Raise `targetSdk` above 34. `targetSdk` stays at 34, which sideloading allows, because raising it changes behaviour. 35 makes every screen draw edge to edge; 36 turns on predictive back and ignores fixed orientation and size limits on large screens. Android 17 (37) needs its own read of the behaviour changes. Robolectric pictures also need `sdk=` raised, which needs JDK 21 for 36 and up. Try printing, sharing and rotation on a phone. | NFR-4 | — |
| **T-21** | Accessibility pass: TalkBack, touch targets, large fonts. | NFR-5 | — |
| **T-22** | Test what is still uncovered: fake Bluetooth/USB transports, `ThermalPrintService` and its bridge, PDF rendering, icon import, memory, and emulator tests for setup and Share. Line coverage is about 62%; `ThermalBluetoothTransport` is about 5%. | Section 9 | — |
| **T-23** | Split `ThermalBannerApp.kt` (3,100+ lines) by tab and `MainViewModel.kt` (2,300+) by responsibility. Claim this alone: it conflicts with most other work. | — | — |

## Done
- 2026-12-26 (`claude`): Auto trim on banners now cuts right up to the ink instead of leaving a margin (T-40). It used to find the edges on a 200-pixel picture and add back 2% of the *page* per side, which is a lot when a roll-width print sits in the middle of a Letter sheet. All pages of a PDF share the same side edges, so they are enlarged equally. A one-page job from Android's Print dialog now starts on Auto trim; several pages, or an exact picked length, still start with the whole page. The PDF part cannot run in the JVM tests, so only its edge-finding math is covered there. Tried on a phone with a `CorePrint` printer: a 16-card strip that arrived on a Letter page filled the roll.
- 2026-12-26 (`claude`): Long Bluetooth prints wait longer before hanging up (T-41). A phone's Bluetooth log from two long prints on a `CorePrint` printer showed it filling its buffer, stalling for up to 30 s, and still holding data when sending ended. The app now measures the real speed from those stalls (`PrintPaceMeter`), uses it when it is slower than the setting, and keeps a margin of 20% of the print time (at least 8 s). The same printer also seems to answer the completion probe before the paper stops, so an answer no longer ends the wait before the estimated print time. The owner confirmed a 3.17 ft, 16-card print on that printer over Classic Bluetooth. Not tried over Bluetooth LE or on other models.
- 2026-12-25 (`claude`): With the owner's OK: a printer found while none is saved is offered with **Use this printer** and **Not now** instead of being saved by itself (D-10, `suggestFirstPrinter`); banner and note text sent to icon add-ons is cut to a few safe words from the first line (T-34); the unused per-printer Bluetooth LE hint setting is removed and an old saved value is ignored (T-35). Covered by `TodoCleanupTest`, `IconContextSeedingTddTest` and `IconPluginAndLayoutTddTest`. Not tried on a phone or printer.
- 2026-12-25 (`claude`): Printing a different picture or PDF while an Android job waits no longer marks that job as printed; only a print of the job's own file is linked to it (T-31, `stagedJobIdForPrint`, covered by `TodoCleanupTest`). Not tried on a phone or printer.
- 2026-12-25 (`claude`): Bluetooth names match printers only by whole word or model code, so "Soundcore", "Catalina" and "Starlink" no longer count (Bluetooth half of T-32). One damaged saved printer or custom size is skipped instead of emptying the list (T-33). The app's USB setup uses `DriverRegistry.detectProtocolForUsb` (T-36). `release.yml` refuses a tag that already has a release unless **Replace existing** is ticked (T-38). `TodoCleanupTest` covers the first three. GitHub Actions are pinned to full commit SHAs with the version in a comment, which Dependabot keeps current (T-28). Not tried on a phone or printer.

- 2026-12-24 (`claude`): Brought the PRD in line with the code on `main` after v2.6.2. Added 19 requirements for features and gaps it did not cover, corrected statuses that claimed too much (UX-3, ICON-2, HIST-1), and added success measures, journeys, priorities, risks, and an acceptance and evidence table for every requirement. Found by reading the code, not by running it: T-31 to T-39.
- 2026-12-24 (`claude`): Build tools and libraries updated (first part of T-20) and Gradle download checksum added (T-29): AGP 9.4.1, Gradle 9.8.1 (with checksum), Kotlin 2.5.0, `compileSdk` 37.2, Compose BOM 2026.12.00 and current AndroidX libraries. Same versions as the other three Android repos. Not tried on a phone; verified by CI only.
- 2026-12-24 (`claude`): Added `.github/dependabot.yml`: one grouped pull request a month for GitHub Actions, and up to two for Gradle (build tools, libraries). The Gradle ones started with the build tools update.
- 2026-12-24 (`claude`): Finished T-8, T-17, T-26 and T-30. Unsaved USB printers get the same default protocol in the app and in Android Print (`DriverRegistry.detectProtocolForUsb`); the print service used to assume the M832-style protocol for any unnamed USB printer, so an unnamed one from another vendor now gets ESC/POS there too. The help says cooldown pauses apply to banners only. A failed icon import now shows a plain message on the status bar. Files copied in from Share or Open with stop at 256 MB and stay at their original link instead. Not tried on a real device or printer; verified by CI only.

- 2026-12-24 (`claude`): The "Bluetooth is off" message has a **Turn on** button, and the Printer tab a **Turn on Bluetooth** button (was T-18). Both show Android's own question; without the Bluetooth permission the app asks for that first. Saying no leaves the button up with a plain message. Turning it on never starts a print by itself. Checked with simulated answers from Android, **not on a real device**.
- 2026-12-23 (`claude`): The manual release form no longer starts with `v2.0.0` in its tag box. A release started with that value by accident replaced the app file on the old v2.0.0 release. The box is now empty and has to be filled in. Typing an old tag still replaces that release's files.
- 2026-12-24 (`claude`): Banner length setting for Android Print (was T-7). A banner length picked in the Print dialog still keeps the page's real shape by default, but the Pictures tab now says so and offers the picked length with one tap. **Banner length from other apps** (Easy: Printer tab, Advanced: Driver tab) makes the picked length the default. Jobs with several pages always keep their shape, because the dialog's length is per page. Not tried on a real device or printer; verified by CI only.
- 2026-12-23 (`claude`): Code and security review. Files from other apps are now opened only as `content://` links served by another app (`IncomingUriPolicy`), so another app cannot hand over a `file://` link into this app's private storage. The USB permission request wraps an explicit `Intent`; on Android 14 the old implicit mutable `PendingIntent` is refused by the system. Release workflow fails without signing secrets, runs lint, validates the tag, keeps passwords to the build step and attests build provenance (was T-6); both workflows use read-only tokens by default. Not tried on a real device or printer; verified by CI only.

- 2026-12-24 (`claude`): Text Mega-Banners go up to `4×` (was T-14), with a line saying how much paper all strips use. Two problems that taller text makes more likely are fixed with it: a message too long for 32 ft lost its first and last letters and is now shrunk to fit, and the cooldown pause restarted on every strip, so short strips printed back to back without a rest; it now counts across strips and copies. Not tried on a real printer; verified by CI only.
- 2026-12-23 (`claude`): Reviewed the PRD against v2.5.0, added statuses and acceptance criteria, created this list, and set up shared agent instructions.
- 2026-12-23 (`claude`): Easy / Advanced Mode, plain-language help with a word list, and decluttered tabs (was T-10, T-12, T-24, T-25). Added Robolectric and Compose screen tests, a coverage report, and screen pictures in CI. Bugs found and fixed: Print did nothing visible when Bluetooth was off or not allowed; cropped pictures and PDFs could print the cropped-away part in the margins; no label size was highlighted on small printers. Verified on a real foldable Android device and thermal printer. Follow-up review fixes: repeatable status banner dismissal, hiding empty `More options` on small printers without media, Bluetooth permission/off feedback plus active-session disconnect in Easy Mode, zoomed-out PDF banner crop clipping, and `TemporaryFolder` cleanup in tests.
- 2026-12-23 (`claude`): Wi-Fi passwords are no longer stored in print history, ones already stored are erased, and history stays out of backups (was T-5). Reprinting a Wi-Fi label asks for the password. Not yet tried on a real device.
- 2026-12-23 (`claude`): Prints now carry on after the app's screen is closed (was T-2). The print, its status, its log, and the printer connections moved from the screen to `PrintExecutionHost`, so reopening the app shows the running print and can cancel it. The wake lock is renewed while the print moves instead of ending after 25 minutes. With "keep connected" on, closing the app right after a print now waits for the printer to finish before dropping the link. Also fixed: feeding paper left the "Printing" notification up, and stopping a print the moment it started could crash the app. Tested with a simulated Bluetooth printer only, **not on a real device or printer**.
