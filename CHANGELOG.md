# Changelog

What changed in each version of Satz, newest first. Detailed notes and known limitations are in [docs/releases](docs/releases). Signed APKs are on the [releases page](https://github.com/BloodBullet69/satz/releases). Numbers like PR #63 or Issue #58 in these notes refer to the development history, which is not public.

## Version 0.11.6

A slash in web address fields, several fixes, and the sentence check as a quiet helper: if a slip is left in a sentence after the usual correction, the strip offers a better version.

### New
- In web address fields the key left of the space bar types "/". Hold it for the comma. All other fields stay as before.
- Sentence check: when you end a sentence with a period, question or exclamation mark, Satz checks the whole sentence in context. It is a second step behind the usual correction and speaks up only when something still does not fit, such as a real word in the wrong place ("bon" for "bin"); Space already fixes most slips, so it appears rather rarely. If changing some words explains it clearly better, the strip shows the sentence with the changes highlighted. One tap takes it, one undo takes it back with the cursor at the end of the sentence. Nothing changes without a tap; a key, the X or moving the cursor hides the offer. Not in password fields, private input or with autocorrect off.
- Below "Open download" Satz says which site opens in the browser.

### Better
- Satz learns no words that look like passwords, IBANs, card numbers or access keys, also not as typing fixes.
- A typo you fix with the sentence check is not learned as your own word. Undo the sentence and Satz sets that learned fix aside for now.

### Fixed
- In most apps, one undo takes back a date, sum or unit from the strip, also "5 km in mi". The space before a date stays.
- If an app keeps a different selection after undo, Satz writes nothing at the wrong place.
- A pasted or hidden copy stays the same copy for a minute, even when the phone reports it twice. The comparison lives only in memory.
- Voice setup counts "Open download" as done only once Android has handed the page to a browser.

## Version 0.11.5

Fixes after further testing. This version also brings the improvements of 0.11.4, which was not published here: the paste offer as a small pill, three words more often with the cursor in a long word, and a question before unsaved changes to your own design are lost.

### Fixed
- Password fields known only by their hint ("Password", "PIN"): Satz learns no words there, shows no suggestions and does not correct. Copies from such a field stay out of the clipboard history also with the keyboard hidden.
- Undo works again in the same field after you turn private input off; what came before stays discarded.
- A suggestion no longer sticks to a word whose accent is stored as a separate character (such as "Café" from some apps).
- A suggestion tapped while the cursor moves is no longer written at the new place.
- The copy pill responds even when new suggestions arrive while you tap it, and pastes nothing at a new place if the cursor moves meanwhile.
- Your own design keeps a design's type size (for example High contrast) when you change the accent or use the mix, and no longer falls back to an earlier design after a detour through the keyboard.
- An interrupted replacement of the voice model keeps its backup if it cannot be moved back right away, also when a new import fails in between.
- A hidden paste offer no longer keeps the copied text in memory longer than needed.

## Version 0.11.4

Small improvements: an offer to paste copied text now sits as a small pill beside your words, the strip shows three words more often with the cursor in a long word, and your own design asks before unsaved changes are lost.

### Better
- After you copy text, the offer to paste it is a small tinted pill at the front of the strip. Words and tools stay beside it. Tap the pill to paste, hold it to hide the offer. Password, email and address fields keep the full row as before.
- With the cursor inside a long word, such as "Straftatbestand", the strip now fills free places with known words that start the same way, so it shows three words more often.
- Leaving "Your own design" with changes you have not saved now asks first: cancel, discard or save. Before, the changes simply stayed in use.
- The eight accent colors on the Design page stand in one row.

## Version 0.11.3

More choice in how the keyboard looks: five new designs, four more accent colors and a design of your own, mixed from the building blocks of every design. The strip is calmer with the cursor inside a word, and setup can download the voice model.

### New
- **New: Your own design.** At the top of Design, "Your own design" lets you take the background, key colors, key shape, type and accent from any design; every tap applies at once. Satz keeps every mix readable: keys whose characters would get lost on the chosen background get their own surface, and only accents that stand out are offered. "Surprise me" rolls a mix. Up to twelve mixes can be saved under a name of your own and used again or removed later.
- Five new designs: Onyx, Dune, Porcelain, Home Computer and Blueprint, 25 in all.
- Four more accent colors: Neutral, Gold, Rosé and Coral for Satz Black, Satz Light and Onyx, eight in all.

### Better
- With the cursor inside a word, the strip now shows whole words instead of the word's start before the cursor (such as "oth") and fills all three places. An empty place no longer reacts to a tap.
- Without a voice model, the setup's voice dictation step offers the download and picking the downloaded file directly, with progress. Before that it says that Satz deletes the file once it is taken over.
- Android's list of keyboards shows Satz once instead of separately as English and German. You pick the languages in the app as before.

### Fixed
- A word picked from the strip for a word you went back to can be taken back whole with one undo, also at the end of the text.
- On Android 16, the card for adding a word or text shortcut sometimes sat under the keyboard and could only be used after closing it. It now opens above the keyboard.

## Version 0.11.2

Small improvements: after a sentence the strip offers three words, the clipboard history keeps more of what you copy, undo and number mode are more precise, and the period key no longer offers duplicates by default.

### Better
- After a period, question or exclamation mark the strip now offers three common sentence starts in the language of the sentence before, such as "I", "The", "He" after an English sentence. It used to stay empty there or show only single learned words. "Suggestions at sentence start" is now off by default; with it on, your own learned sentence starts come first, filled up with the common ones. An empty field stays as before.
- Holding the period gives nothing extra by default, and the "?!" in the key's corner is gone, since "?" and "!" have their own keys. To keep the sentence signs on hold, choose them under Keys and appearance › Advanced keys › Holding the period, or pick a single sign of your choice there.

### Fixed
- Text copied in an address bar, a search field, or an email, number or terminal field showed in the strip but was missing from the clipboard history. It now shows in the history too. Copies from password fields, incognito fields and private input stay out as before.
- After an app restarted, its empty field sometimes still showed Redo from the previous session, which did nothing. This no longer happens.
- Turning private input or the learning pause on or off in Settings while the keyboard is open (for example in split screen) now takes effect at once.
- "5 km" at the start of a sentence became "5 Km". After a number the next word now stays lower case, as in the middle of a sentence. After "1." and a space a capital still follows.
- With a lot of text before a sum using "x" or "^", number mode could offer a wrong result. It now works out the whole sum or offers nothing.

## Version 0.11.1

The calculator stays open and is easier to find, and holding Enter no longer sends by accident.

### New
- **New: Turn the calculator off or add it as a tool.** Under Keys and appearance › Typing and swiping, turn off Calculator on the emoji key and the emoji key only opens the emojis. The calculator is also available as a toolbar tool (not in the toolbar by default).

### Better
- A faint calculator icon in the corner of the emoji key and "?!" on the period key show what holding them gives. Both follow the setting for secondary symbol hints.
- The calculator names its mode ("Calculator" or "Numbers") next to the icon. Tap the result in the strip to insert it.
- In number mode, a sum at the end of the field such as "12+30" gets "= 42" offered in the strip. A tap adds "=42".

### Fixed
- The calculator closed when you tapped the text field. It now stays open in the same field, with its sum.
- Holding Enter sometimes sent the message when released just after the hold time. It now makes a line break in multi-line fields. The same fix applies to the emoji key, which sometimes opened the emojis instead of the calculator.

## Version 0.11.0

A calculator behind the emoji key, text shortcuts created right in the keyboard, more on long press, and a fix for undo.

### New
- **New: Calculator.** Hold the emoji key. In calculator mode (icon at the top left highlighted) the sum and its result stand in the strip and Insert result writes the result; held, it writes the whole sum ("7 + 5 = 12"). A tap on the icon switches to number mode (grey icon), where every key goes straight into the field. Satz keeps the mode you chose last. A tap on the emoji key still opens the emojis.
- **New: Create text shortcuts in the keyboard.** The Text shortcuts panel has New text shortcut and, when you have just copied text, From clipboard. You enter the shortcut and the text in the strip and tap Save. A shortcut that is already taken is shown instead of being overwritten.
- **New: Hold Enter** for a line break in multi-line fields whose Enter key does something else, such as Send.
- **New: Hold the period** and slide to choose ? ! : ; … or -, as with letters.

### Better
- The lock is gold while private input is on. During a learning pause it is gold and empties with the remaining time.
- Under Privacy, the learning pause now has its own button below the text to start and end it.
- The number pad in number fields has four straight columns instead of a staggered bottom row, with the same keys.
- On new installs the toolbar starts with Clipboard, Emoji and Undo. After the update, Text shortcuts and Layout leave the toolbar too unless you have text shortcuts or have ever switched the layout; a toolbar you customized stays as it is.
- The app now uses the same words everywhere (for example Text shortcuts, Strip, Tools, Touch accuracy), and the English texts use American spelling.

### Fixed
- In some apps, undo and redo only selected the text instead of changing it, especially after Bring back deleted text. They now change the text; if the text no longer matches, it stays unchanged.
- When a stylus hovers over a tool, the highlight and the name label now appear in the right place.

## Version 0.10.3

Undo and redo, date, result and emoji offers in the strip, actions for selected text, a learning pause and new strip designs.

### New
- **New: Undo and redo.** The toolbar has a new Undo button. After the first undo, the strip shows Undo and Redo as two wide buttons in fixed places until you change something again; suggestions do not push them away.
- One step is a word with its space and punctuation, a run of deletions, deleted selected text, an insertion (clipboard, text snippet, dictation, a date or result from the strip, a text action), a word from the strip or from swiping, or a correction.
- After you delete selected text, for example after Select all and Backspace, the strip offers "Bring back deleted text".
- **New: Date, result and emoji in the strip.** After "today", "tomorrow" or a weekday followed by a space, the strip offers the date; after a calculation ending in "=" (for example 12*7=) it offers the result, and after "5 km in mi" the conversion. A long date is written smaller instead of being cut off.
- A word that clearly names an emoji, such as "pizza", gets the emoji in third place; a tap replaces the word. Turn it off under Prediction and learning > While typing > Suggest emoji.
- **New: Actions for selected text.** When you select words, the strip offers Abc, ABC, abc, quotation marks and brackets. Back takes back one action per tap. A text copied shortly before no longer hides these actions.
- **New: Learning pause.** Hold Private on the keyboard, or use Privacy > Learning pause: Satz learns nothing for one hour, then turns private input off on its own.
- **New: Strip designs.** The strip now stands on the keyboard's black (or its colour in coloured designs) with a fine line and a quieter microphone. Under Design > Strip you can also choose Classic (the previous grey band), Capsule or Plain, and under Customize mix the background for tools and for words, the divider line, the emphasis of the first word and the dictation key (Classic, Light, Quiet).

### Better
- Undo is part of the default toolbar; Cursor is no longer, and can be turned back on under Toolbar. A toolbar you have customised stays as it is.
- In an empty field, a tap on the menu button on the left lets you turn tools on and off and reorder them by holding and dragging, Cursor included; Done ends it.
- On the Design page, swipe across the large preview to change the design; Character, Strip and Swipe trail sit right below it.
- Settings opened from the keyboard now always start on their home page, and Design on the Design page.
- Keys and appearance is now an overview with four topic pages (Language and layout, Size and position, Typing and swiping, Vibration and timing); no setting was removed.

### Privacy
- The undo history stays in memory only, at most for the last three fields. It is forgotten after 30 minutes without use, when the screen locks and when private input is turned on. Nothing is recorded in protected fields or in private input.
- Date, result, emoji and text actions only act when you tap them and never appear in protected fields. Date, result and emoji do not appear in private input either.

### Known limitations
- Undo only changes something when the field still shows exactly the expected text; otherwise it changes nothing and the button stays dimmed.
- Text actions are only offered in apps that report the selection to the keyboard.

## Version 0.9.4

**New: split keyboard.** On a tablet in landscape, draw two fingers apart on the keys and the keyboard splits into two halves at the edges, each with a space bar under your thumb; push them together to join it again (also under Keys and appearance, off by default). Swipe typing is off while the keyboard is split. **New: swipe trail.** Under Design > Swipe trail you choose one of five shapes (trail, thread, pixel, ink, key glow) or turn it off, and set strength, duration, width and colour. Better: Satz now fits tablets and foldables. On a tablet in landscape (900 dp wide or more) the keyboard stays 960 dp wide in the middle instead of stretching across the whole width, and on any large screen the keys are as tall as in portrait; the row "Key height in landscape" is not shown there. Settings and setup pages are at most 640 dp wide and centered, also on a phone in landscape. Phones in portrait look and work as before. Because the keys on large landscape screens are laid out differently, Satz learns its own touch profile there. Fixed: if you had changed the key height in landscape, Satz did not learn your personal key centres there; it does now. Fixed: scrolling a page with step sliders (for example Character) no longer changes a value.

## Version 0.9.3

Better: under My details you can now store up to five email addresses and five phone numbers, and a field for middle names. In an email or phone field Satz offers the other ones too, and each fills the whole form. An email address that you typed yourself on at least three days appears at the top of the page as a suggestion; it is only added when you tap Add, and Not mine means it is never suggested again. Names are never suggested.

## Version 0.9.2

Better: a German compound that you choose twice in the suggestion strip after swiping is now learned for good; you find it under Learned words › Learned from swiping and can forget each one there. With the QWERTY layout and both languages, a lone "i" at the very start of a field becomes "I". Fixed: if you tap a new cursor position right after a swipe, the swiped word no longer lands there and no letter behind it disappears.

## Version 0.9.1

Better: swipe typing (beta) also works in the address and search bar of browsers and in other text fields that ask for no suggestions; Satz learns no words there and uses no learned words, and private tabs, password and email fields stay without swiping. Fixed: after deleting learned data, the typing practice no longer keeps showing the old “Today’s focus”. The install guide describes the clipboard history as on by default.

## Version 0.9.0

**New: swipe typing** (beta, off by default, under Keys and appearance), in German and English, entirely on the device. Better: correction of capitalized words in the middle of a sentence (missing umlauts, compounds, swapped letters), of slips right before a full stop, comma, question or exclamation mark, and words with "ß" are weighted correctly; a lone "i" becomes "I" in English sentences, also after a swipe and in the typing practice; the typing practice has many more sentences; the clipboard history is on by default (a switch you turned off stays off), the copied-text suggestion survives small actions, and deleted clips stay deleted; the back key no longer deletes twice; the key preview appears reliably, also in search and address fields; the last correction decision stays visible in the app after switching apps; the licenses page groups entries by kind. New: after an update the app shows once what changed ("What’s new", with a small yellow dot at the settings icon until you have looked). Known limitations: after swiping, version 0.8.12 cannot read the learned words (updating again restores them); a lone "i" at the very start of a field stays lowercase when both languages are on.

## Version 0.8.12

Fixed: the key preview no longer flickers while typing fast; the letter always stands above the pressed key. Small hardening of the speech model import. Everything else is as in 0.8.11.

## Version 0.8.11

Fixed: an apostrophe typed from the symbols page right after a word no longer replaces that word; it is attached to the word as on the letters page ("geht'" and on to "geht's"). Everything else is as in 0.8.10. Known limitations: "English only" replaces correctly typed English words slightly more often; slips right before a period or comma are not corrected. [Release note](docs/releases/0.8.11.md)

## Version 0.8.10

A maintenance release with small fixes. The suggestion strip no longer shows a word twice when it differs only in its apostrophe ("it's" and "it’s"), and "My details" shows its count on the first open after a start. Space correction, dictation, the keyboard and what is stored are the same as in 0.8.9. The project page now opens with a picture, explains updates with Obtainium and lists the known limitations, and the release page now says correctly that the dictation model is a separate download that you import in Satz under Dictation. Known limitations: "English only" replaces correctly typed English words slightly more often; slips right before a period or comma are not corrected. [Release note](docs/releases/0.8.10.md)

## Version 0.8.9

New: "English only" for people who never write German. Choose it in setup or under Keys and appearance › Typing languages; Satz then suggests and corrects only English words, keeps German words you type untouched, uses QWERTY without umlauts and shows the app and the keyboard in English. Going back to both languages restores the layout chosen before; what Satz learned stays. Fixed: in some apps (such as editing a sent message in a chat app) the space after a correction went missing. The copied-text suggestion now also appears for long blocks copied with an app's copy button; clipboard history keeps a star and a delete button (former pins become favourites); the in-app keyboard preview follows the chosen layout and language; and the Character slider is no longer cut off at both ends. Known limitations: "English only" replaces correctly typed English words slightly more often; German sentence starters learned earlier can still be suggested there; slips right before a period or comma are not corrected. [Release note](docs/releases/0.8.9.md)

## Version 0.8.8

Fixed: punctuation typed after a space now moves next to the word. "gut ." becomes "gut. " and the next sentence starts with a capital; before, this only happened after a suggestion or correction and left no space after the mark, which gave "gut .Auf". Backspace right after gives back what you typed, a closing bracket or quote joins the mark directly, and after a single period a small letter or a digit keeps the typed order (".de", ".5"). Never after a digit, with colon or semicolon, in protected fields or with correction on Space switched off. In a desktop replay against 0.8.7 on held-back forum text, 300 control lines stayed unchanged and 870 sentence ends, 72 commas and 6 stuck capitals were swapped correctly; 10 ellipses ("word ...") are debatable. New: "Character" (off by default) adds meaningful haptics, small pixel effects and milestones, storing only two numbers; a password copied in the last 45 seconds is offered as dots in password fields and never stored; the copied-text suggestion now also appears in address and e-mail fields; "Design" is its own group on the start page; and the start page says so when the safety net from 0.8.7 has paused the context model. Checked on the emulator and in desktop replays (the paused-model notice only compiled); not checked yet on a phone. [Release note](docs/releases/0.8.8.md)

## Version 0.8.7

Fixed: on phones with the Snapdragon 8 Elite Gen 5 the keyboard closed at once on every letter, without an error message. The runtime of the small context model (ONNX Runtime 1.23.2) used instructions this processor does not have; Satz now uses ONNX Runtime 1.28.0 and switches that part (KleidiAI) off on every device. Should the model still fail to load or run, this version falls back to suggestions without the context model instead of closing again. On the desktop the model gives nearly identical results with the new runtime (top five words equal in 2,996 of 3,000 cases) and Space corrections are unchanged (40 and 40 false replacements in 58,365 correct words). Also new since 0.8.6: an "Advanced customization" page for second characters on letter keys, the order of the symbol layers and a calculator-style number pad; a "Design" row on the start page and a design step in setup; the copied-text suggestion now disappears after three minutes on its own and comes back in the next field. Checked on the emulator and in desktop replays; not checked yet on an affected phone. The APK is about 7.8 MB larger. [Release note](docs/releases/0.8.7.md)

## Version 0.8.6

The keyboard now comes in 20 designs, from the familiar black one (unchanged) to light, colourful, gradient and character designs such as Typewriter, Terminal and Neon. A new page "Design" (Keys and appearance) shows them as real small keyboards; a tap chooses one, a design pair can follow the system's dark mode, and a try-out field switches designs live over the real keyboard. A design only changes how the keys look, never their size, touch areas or your learned key centres. Holding the clipboard tool now pastes what you copied last, and for two minutes after a copy the copied text stands in the strip until the next key (switch "Suggest what you copied", on by default); nothing is stored. Fixed: fast typing with two thumbs no longer swaps a space with the next letter or loses a letter after Shift, and Shift no longer turns on right after a period without a space ("www.google.de"). Letters on the keys grow with the system font only up to 130 %. Correction and prediction are unchanged. Checked on the emulator and in desktop renders; not checked yet on a phone. [Release note](docs/releases/0.8.6.md)

## Version 0.8.5

The space bar now repairs many more slips in words you capitalize with Shift in the middle of a sentence (nouns, names, English words in titles). Until now such a word could only become a word the dictionary writes with a capital, but many are stored in lower case ("Start", "Million", "Church"); now they count too, and the result keeps its capital. A missing umlaut is now also added when the typed word is itself a word (in a desktop replay "die beiden Bruder" became "Brüder"), only when the sentence clearly asks for it. The strict 98 % check for Shift words stays; words at the start of a sentence and lower-case words are unchanged. In a desktop replay against 0.8.4 on development data, natural Shift slips were repaired in 31 % instead of 21 % of 27,559; correctly typed Shift words that were replaced rose from 5 to 10 of 15,771 (names 2 to 6, for example "Xamax" becoming "Xanax"), and slips that got a wrong word rose from 21 to 78. Also: "Show key above your finger" now shows the letter on quick taps too. Measured in desktop replays and on the emulator for the key preview; the correction is not checked yet on the emulator or a phone. [Release note](docs/releases/0.8.5.md)

## Version 0.8.4

The space bar now repairs swapped letters even when one more tap lands on a neighbouring key, and it adds missing umlauts when the umlaut word is clearly meant ("fur" becomes "für" in a German sentence). The tap decoder reads two neighbouring taps in the wrong order, each on the key of the other letter. On held-back text in a desktop replay against 0.8.3, swaps with an extra slip were repaired in 61.8 % instead of 4.1 % of 6,010 cases, and running text gained 129 repairs; correctly typed words that were replaced rose from 22 to 26 of 29,894 (mostly rare names). Words typed without their umlaut came out right in 69 % instead of 44 % of 4,273 cases; of 2,401 words meant without an umlaut (schon, waren, wurde) none more was replaced. Also: an optional switch "Suggest phrases" (off by default) lets the strip offer a likely two-word phrase such as "Vielen Dank"; the dictation wave scales instead of clipping, and the heart on "Support Satz" matches the other row icons. Measured in desktop replays and compiled; not checked yet on the emulator or a phone. [Release note](docs/releases/0.8.4.md)

## Version 0.8.3

The space bar now repairs many more heavy slips, also when several letters land on a neighbouring key. Until now it replaced a word only when Satz was 93.5 % sure of the candidate, even when the typed letters were plainly no word. Now Satz also estimates how likely the typed letters were meant exactly as typed; when that is very unlikely, a less certain candidate is enough. This applies only to typed letters of four or more that are no word of the dictionary, never to words begun with Shift; known and learned words stay protected as before, and everything replaced before is still replaced. On held-back text in a desktop replay against 0.8.2, repairs rose from 53.4 % to 60.6 % of 30,298 slips; correctly typed words that were replaced rose from 34 to 55 of 29,810 (names 11 to 18), mostly new names, abbreviations and deliberate spellings Satz does not know yet, and slips that got a wrong word instead of the meant one rose from 207 to 677. With learning on, undoing a replacement with Backspace pauses it for 7 days, a second undo for good. Nothing new is stored. Measured in desktop replays and compiled; not checked yet on the emulator or a phone. [Release note](docs/releases/0.8.3.md)

## Version 0.8.2

More steps for the keyboard settings under Keys and appearance. Key height now has five steps from 36 to 54 dp, and landscape has its own key height (30 to 46 dp; 35 dp as before). The long-press delay goes down to 150 ms (150, 220, 320 ms, system default, 650 ms). Vibration has five strengths instead of three styles; the middle three feel exactly like the old styles. Bottom spacing has five steps, and a new setting sets how fast the cursor moves when you hold and slide on the space bar. A new switch shows the pressed key above your finger (off by default, never in password fields or private mode). Your current settings stay as they are. Correction, prediction and what is stored are unchanged. Compiled and rendered on the desktop; not checked yet on the emulator or a phone. [Release note](docs/releases/0.8.2.md)

## Version 0.8.1

After an automatic correction or a chosen suggestion, the following space now reaches WhatsApp again: Satz sends the word and the space separately, as when you type them (not reproduced outside WhatsApp; to be confirmed on a phone). Punctuation typed right after a chosen suggestion or an automatic correction now replaces the space Satz added ("word." instead of "word ."); colon and semicolon keep the space because they start emoticons; a space you type yourself always stays, and pressing Space out of habit after a suggestion still writes nothing. Without the speech model the keyboard no longer shows the dictation key, setup can be finished without it, and dictation counts as optional. The import page no longer shows a large purple shape instead of its progress bar. The toolbar reaches both screen edges, "?" sits where m is on the letter layer in the symbol layer, the dictation wave no longer flattens against the top edge when you speak loudly, and "Support Satz" moved up on About with a small heart. Compiled and rendered on the desktop; partly checked on the emulator (see the release note); the WhatsApp fix is not checked on a phone yet. [Release note](docs/releases/0.8.1.md)

## Version 0.8.0

The speech model for dictation is no longer inside the APK, which makes the app about 670 MB smaller. **After updating, download it once:** in Satz, open Dictation, tap "Open download", let your browser fetch the file (about 478 MB), then tap "Choose file". Satz checks every part of the model against the checksum built into Satz, copies it into its private storage and deletes the downloaded file where the storage location allows it; a wrong or damaged file is rejected and nothing changes. The import needs about 738 MB of free storage in addition to the download. Until then, the dictation key explains that the model is missing and, in other apps, opens that page. "Remove speech model" on the Dictation page frees the space again. Satz itself still has no internet permission: your browser downloads the file. Learned words and settings stay, as with every update (not checked with learned data yet). Compiled; importing a copy of the model archive, rejecting a damaged one and dictation afterwards were checked on the emulator. The dictation page and file picker, deleting the download, the dictation key without the model, keeping learned data across the update and everything on a phone are not checked yet. [Release note](docs/releases/0.8.0.md)

## Version 0.7.17

Suggestions now learn which words you write after each other and how you start sentences. After a word, the strip favours the words you have followed it with before, including your own words and names; before the first letter, your frequent words push out the words that fit the sentence less often. At the start of a sentence the strip shows only words you have begun at least two sentences with, never general words (dictionary entries and remembered entries show as before); until then it stays empty as before. The new switch "Suggestions at sentence start" under Prediction and learning › While typing turns this off. Nothing new is stored: Satz has counted these word pairs since 0.7.0. At the very bottom of About, a plain line "Support Satz" leads to an optional donation on Ko-fi in the browser; Satz itself still has no network permission. Correction, the space bar, dictation and the keyboard's look are unchanged. Measured in a desktop replay on held-back writers (37.95 % of letters saved instead of 37.02 % with 0.7.16); not checked yet on the emulator or a phone. [Release note](docs/releases/0.7.17.md)

## Version 0.7.16

The daily typing practice now aims at your own weak spots. When you open it, Satz looks at what it already keeps on the device: slips you corrected on at least two earlier days (for example "e" typed for "r", a swapped "ie", a missing letter) and keys your taps land on noticeably less precisely (about a quarter further from the key centre than on a typical key). Seven of the ten daily sentences then contain those letters or pairs, three stay random. "Today's focus" above the sentence names them; without such data the practice says it uses mixed sentences. Six new sentence frames add sentences with rarely practised letters (j, q, x, ö, ß) and more with y, z, ä, ü. With learning off, practice stays as before. Nothing new is stored; correction, prediction and the keyboard are unchanged. 0.7.15 was withdrawn; this version follows 0.7.14. Measured in a desktop simulation and checked on the emulator; whether slips become rarer is not measured yet. [Release note](docs/releases/0.7.16.md)

## Version 0.7.14

Keys now vibrate the moment your finger lands instead of when it lifts; lifting no longer gives a second pulse. Satz now drives the vibration motor itself (new permission VIBRATE, granted at install), so keys also vibrate when Android's touch vibration is turned off; the three vibration styles are the system's tick, click and heavy click. With suggestions showing, the dictation key and the tools button keep about the size they have when the tools show, and long words in the strip are drawn smaller instead of being cut off with "…" (only very long words at a large font size may still be cut). Correction, prediction, learning and what is stored are unchanged. Compiled and rendered on the desktop; vibration is not checked yet on the emulator or a phone. [Release note](docs/releases/0.7.14.md)

## Version 0.7.13

The app is now simply called "Satz": the start page title and the name under the app icon. Android's keyboard list, setup and About keep the official name "Satz Keyboard". Satz is now licensed under GPL-3.0. Correction, prediction, learning, dictation and stored data are unchanged. Compiled and rendered on the desktop; nothing yet on the emulator or a phone. [Release note](docs/releases/0.7.13.md)

## Version 0.7.12

The clipboard history now also catches what you copy while the keyboard is closed, for example with a copy button on a web page or in an AI app, or a selection copied in the browser (which Android delivers as HTML and Satz used to skip). Entries show up to two lines and how long ago they were copied. Password fields, private mode, clips marked sensitive and a field that asks not to learn, such as a field in an incognito tab, stay excluded (with the keyboard closed, the last opened field counts). The history is still off by default; correction, prediction and learning are unchanged. Checked on the emulator in Chrome; other apps and the phone are not checked yet. [Release note](docs/releases/0.7.12.md)

## Version 0.7.11

On a German phone, TalkBack now reads the keyboard's keys and controls in German, for example "Leertaste", "Löschen", "Umschalttaste", "Vorschlag …" and the dictation controls. English descriptions are unchanged, apart from the emoji back tab, which now says "Back to Smileys" like its visible title. Single emoji are still announced with their English names. Nothing visible changes; correction, prediction and what is stored are unchanged. The key names were checked on the emulator through the accessibility tree; TalkBack speech itself and the phone are not checked yet. [Release note](docs/releases/0.7.11.md)

## Version 0.7.10

The keyboard's own texts now follow the phone's language: on a German phone the dictation strip, the hints in the strip, clipboard, snippets, emoji tabs and search, and the words on the action key appear in German. If a word on the action key or a dictation button does not fit at a large font size, it is drawn smaller instead of being cut off (checked up to 130 % font size). Going back in the app keeps the previous page where it was instead of jumping to the top. Dictation starts only by tapping; holding and sliding up on the dictation key no longer exist. TalkBack descriptions stay English for now. Correction, prediction and what is stored are unchanged. Checked on the emulator; nothing yet on a phone. [Release note](docs/releases/0.7.10.md)

## Version 0.7.9

While you dictate, the recording strip in the toolbar is now black and white: a soft line of small square pixels follows the loudness of your voice, with two faint offset lines behind it, and lies flat in silence. While Satz transcribes, a light runs along the flat line. Cancel is a dark circle, Finish a light button, and "Discard" is light instead of red. The line's height is measured, its wave shape is drawn. Recording, transcription and insertion work as before; keys, suggestions and the rest of the toolbar are unchanged. Checked on the emulator with public speech samples; nothing yet on a phone. [Release note](docs/releases/0.7.9.md)

## Version 0.7.8

Private input can now be turned on in e-mail and web address fields too, as long as "Learn personal details" is on. Since Satz learns whole entries there, the lock in the strip lets you keep a single address from being remembered. While private input is off, password, number and incognito fields still show no lock. Nothing else changes in correction, prediction or what is stored. Checked on the emulator in an e-mail field; nothing yet on a phone. [Release note](docs/releases/0.7.8.md)

## Version 0.7.7

An entry you typed yourself and Satz remembered (an e-mail address, name or web address) now also shows when an autofill service fills the suggestion strip with its chips: as a chip of the same shape after the service's chips, following your typing. When Satz itself is the autofill service, an entry equal to one of "My details" is left out because Satz's own chip already shows it; the keyboard only compares, it does not show or store those details itself. Two small design fixes: the status dot in card headers sits on the first line when the status wraps, and the typing portrait description says "1 key". Corrections, predictions and stored data are unchanged. The entries were checked on the emulator, the design fixes in desktop renders; nothing yet on a phone. [Release note](docs/releases/0.7.7.md)

## Version 0.7.6

The last two app pages of the redesign are done. Toolbar shows the strip as the keyboard draws it, follows every change on the page and groups the tools into "On the strip" and "Hidden", each with a line on what it does. Dictation shows the dictation key and the three ways to record (tap, hold, slide up) instead of a paragraph of instructions. With large system font, interface text hyphenates above 130 %, status words and values move under their titles instead of breaking words, legends wrap per entry and numbers stay with their units. The older charts (typing portrait, single key, calibration, learning activity curve) now describe themselves to TalkBack in German and English. The keyboard, corrections, predictions and stored data are unchanged. Checked on the emulator and in desktop renders; nothing yet on a phone, and TalkBack announcements were read from the accessibility tree, not heard. [Release note](docs/releases/0.7.6.md)

## Version 0.7.5

Every dialog in the app is now a card that rises from the bottom edge: choices show the current value in the accent colour, questions put the question first and the answer on the button, forms name their fields and show errors under them. Turning the phone keeps an open card and what you typed. Licenses and credits are reading pages, and About groups them by what Satz needs them for. Space now also repairs typos in words you capitalised yourself with Shift, such as German nouns and names mid-sentence, but only towards a word the lexicon writes capitalised and only when the touch gate is very sure or the letter rules name the same word; in a held-out replay it repaired 2,608 of 11,945 such typos and changed 7 of 7,162 correctly typed words (3 of them really wrong; measured before a later rule that never drops a final s). It is on right after the update and turns off only together with "Correct mistaps on space". Lower-case typing is decided exactly as before. Checked on the emulator, each change on its own before the merge (the final-s rule only in desktop checks), and in desktop checks; nothing yet on a phone. [Shift report](docs/research/leertaste-shift.md) · [Release note](docs/releases/0.7.5.md)

## Version 0.7.4

The four list pages of the app are redesigned: Learned words, Learned corrections, Personal dictionary and Text shortcuts. Learned words are grouped by what Satz does with them ("Learned" from three days, "Still learning", and spellings Satz knows as typos with their target), corrections by whether Space already applies them, each pair shown letter by letter. From ten rows a search field filters words and remembered entries; it learns and stores nothing. When learning, Space correction or private mode stop a list from being used, a note above the list says so. Nothing about what Satz stores, learns or suggests changed. The suggestion strip no longer shows autofill chips in a password field, even when Android continues a form from the username field; saved passwords stay reachable through the field's own Autofill menu. Both changes were checked on the emulator, each on its own on top of 0.7.3, and in desktop checks; nothing yet on a phone. [Release note](docs/releases/0.7.4.md)

## Version 0.7.3

Satz can now fill in whole forms. Enter your name, address, email and phone once under Prediction and learning › My details (stored encrypted on the device, never taken from typing or forms), choose Satz as Android's autofill service, and one tap fills every recognised field of a form; password, code and card fields never. Android allows only one autofill service, so with Satz, Google or Samsung Pass no longer fill passwords in apps; the page says so before you choose. On Android 11 and newer, suggestions from whichever autofill service you use now appear as chips in the suggestion strip; Satz neither sees nor stores them, and never asks for them in password fields or private mode. Remembered entries now come only from what you type yourself, not from text that autofill or the app put into the field (checked in apps on the emulator; web pages not yet). The app itself got the first part of its redesign: Intelligence shows your keyboard lit by where you actually touch, Start stays calm, Back returns to where you were. Checked on the emulator on the release code (forms, remembered entries, settings, typing, voice gestures) and in desktop checks; inserting dictation with real audio and everything on a phone are not yet checked. [Forms paper](docs/research/formular-ausfuellen.md) · [Release note](docs/releases/0.7.3.md)

## Version 0.7.2

Satz now remembers names, email addresses and addresses you enter again and again. When you leave an email, name, address or web address field (including the browser's address bar), it keeps the whole entry encrypted on the device, as text only from the second day you used it (the third if it is close to one it already knows); before that only a salted check value. Email, name and web address fields show matching entries first, followed by ordinary suggestions. In running text a capitalised start offers a name from four letters, a lower-case one an email address from six letters or once its first part before a dot is typed. Address fields show ordinary word suggestions only. A new switch, "Learn personal details" (on by default), turns all of this off, and remembered entries can be forgotten one by one or reset with the learned words; password fields and private mode never learn. Space now also reads the neural sentence context for words after the first one: in a held-out replay it repaired 59.5 instead of 57.6 percent of typos, replacing 30 instead of 27 correctly typed words out of 31,229, and it never changes letters right after a digit (2nd, 3te). The context model now runs on a single thread, which cut its p95 under CPU load from 5.8 to 2.0 ms on the desktop. Each change was checked in replays and on the emulator, typing and speed also all together on the release code; nothing yet on a phone. [Entries paper](docs/research/eintraege-lernen.md) · [Space context](docs/research/leertaste-kontext.md) · [Release note](docs/releases/0.7.2.md)

## Version 0.7.1

The suggestion strip now learns from how you write. The encrypted counts that 0.7.0 started to keep now shape the ranking: words you use often rise, common words you never use step back, and a word outside the dictionary that you typed twice by hand appears with your spelling, names capitalised. Words you wrote recently, even once, show up for a while from the third letter. Known typos never enter the strip, a form you corrected once leaves it at once, and a word one letter away from a dictionary word only becomes yours after you take back the Space correction and keep it. Learned words no longer jump ahead of everything else; they are ranked with the rest. Fixing a word with the cursor inside it now counts as a correction too: like deleting and retyping, it is saved as a learned correction that Space applies after three days. Space also repairs more typos: unknown words from four letters are replaced at an estimated confidence of 0.93 instead of 0.95, known and short words at 0.97 instead of 0.98, capitalised dictionary words (names, German nouns) still only at 0.98. In a held-out replay that repaired 56 instead of 52 percent of typos, with 9 instead of 8 correct words replaced out of 28,929. Checked in replays and on the emulator one change at a time, not yet on a phone. [Personal engine paper](docs/research/persoenlichkeits-engine.md) · [Space thresholds](docs/research/leertaste-schwellen.md) · [Release note](docs/releases/0.7.1.md)

## Version 0.7.0

Satz starts to build a personal memory of how you write, the foundation for suggestions that adapt to you. For every word it now counts how it came about (typed, picked from the strip, a Space correction you kept or took back) and in which kind of field (chat, mail, search, note), and for word pairs in the same sentence how often they follow each other, including the sentence start. It keeps only sums, sorted, without text, order or time, encrypted on the device in its own file. Password fields, private mode and fields that ask for no learning are never counted. Turning off learning from typing stops it, resetting learned words erases it, and forgetting a word forgets its counts. Suggestions and Space behave exactly as in 0.6.9; later versions will use these counts. Only with "Count learning activity" on (off by default) does Satz also keep daily totals for 30 days of whether the finished word was in the strip with and without what it learned, which will measure the next step on your phone. Checked on the emulator, not yet on a phone. [Personal engine paper](docs/research/persoenlichkeits-engine.md) · [Release note](docs/releases/0.7.0.md)

## Version 0.6.9

The suggestion strip now ranks what the touch decoder reads from your taps together with the sentence so far. Until now the decoder picked its words from tap positions and word frequency alone, and the context model only ordered ordinary completions. Both now compete on one scale, so a word that fits the sentence shows up earlier. In a held-out replay with real human tap offsets on news text, questions, tweets and assistant dialogues, the intended word was among the three suggestions after two taps for 9,617 instead of 7,955 of 20,397 words (144 dropped out), and tapping it as soon as it appeared saved 8.8 percent more letters. At the end of a mistyped word it was in the strip 604 times more and 198 times less; correctly typed words kept their place (21 came in, 18 dropped out of 12,102). No new model and no size change. Space also scores your taps around your personal key centres now, as the strip does since 0.6.7: in a held-out replay it repaired 46 percent of mistyped words instead of 43 percent, with 8 instead of 9 of 31,350 correctly typed words changed. Not yet checked on a phone. [Context replay](app/everyday/results/context-bench) · [Decision paper](docs/research/kontextmodell-schritt-e.md) · [Release note](docs/releases/0.6.9.md)

## Version 0.6.8

Space now reads where your taps landed, like the suggestion strip, and replaces a word only when a calibrated check is confident which word you meant: 95 percent, or 98 percent for a known or very short word. In a held-out replay with real human tap offsets, Space repaired 52 percent of mistyped words instead of 28 percent, put in a wrong word for 163 of them instead of 692, and changed 4 of 29,175 correctly typed words instead of 20. Take a correction back with Backspace and Satz leaves that correction alone for a week; after the second time it keeps your spelling for good. This memory stays encrypted on the device and clears with your learned corrections. Not yet checked on a phone. [Space evaluation](app/everyday/results/touch-space) · [Release note](docs/releases/0.6.8.md)

## Version 0.6.7

The suggestion strip now learns where you really hit each key. From your confirmed taps Satz estimates a personal centre for every key and, after about 100 taps, scores each tap around it. In a held-out replay with real human tap offsets this put 17 more of 1,080 mistyped German words and 28 more of 999 English ones into the strip when typing fast, while correctly typed words kept their place (one of 3,097 dropped out, two came in). For this Satz now counts taps per key area by default, without text, order or time, encrypted on the device; "Learn from everyday typing" switches it off and the reset erases it, and password fields and private mode are never counted. Suggestions also appear as early as before 0.6.6 again when you type cleanly: a correction from the touch decoder only takes a slot when it is nearly as likely as a continuation of what you typed. [Personal key replay](app/everyday/results/touch-personal) · [Touch replay](app/everyday/results/touch-strip)

## Version 0.6.6

The suggestion strip now reads where you tapped, not just which letter came out. A new touch decoder weighs every tap against the nearby keys and the lexicon, so a word typed fast and sloppily shows up in the strip far more often: in a held-out replay with real human tap offsets, the intended word was in the strip at the end of 82 % instead of 58 % of mistyped German words when typing fast, and no correctly typed word lost its place. Space correction is unchanged, nothing is replaced automatically. Tap positions stay in memory for the current word only. Suggestions after a comma or period no longer stick to the punctuation, a replaced last word gets its space, Space right after a suggestion no longer adds a second space, and the switch thumb in settings is fully round again. [Touch replay](app/everyday/results/touch-strip)

## Version 0.6.5

Space now also fixes words with several typos when the repair is unambiguous. It leaves compounds of known words, word parts and ß spellings alone, and Backspace right after restores what you typed. On held-out word types without sentence context, Space fixed two to four times as many simulated mistyped words, with about one wrong word for every six extra fixes and no change to valid control words in the held-out sets; names outside the lexicon can still be replaced. The touch heatmap now matches the keyboard's row geometry. [Held-out replay](app/everyday/results/space-multi)

## Version 0.6.4

Repair suggestions for badly mistyped words appear faster and now also cover seven-letter words with three typos. Undoing a learned personal correction pauses it until you confirm it again on three later days. If dictated text may already have reached the field, retrying asks first, so it is not inserted twice. Silent recordings skip recognition, and private settings fields stay out of autofill. [Held-out repair replay](app/everyday/results/fuzzy-heldout)

## Version 0.6.3

Suggestions now pick up phrases you already used in the current text field, including mixed German–English repeats. After you choose the same fix for a badly mistyped word on three different days, Space applies it. Optional encrypted daily totals fill the learning activity chart, and the intelligence hub explains when a module runs with limitations. The app and settings now use Inter on every device, while the keyboard keeps its look. [Evidence](app/everyday/FINDINGS.md)

## Version 0.6.2

The suggestion strip now searches for words even when several letters were mistyped, including the first letter. Space corrections keep their existing confidence rules. An optional local diagnostic shows the latest Space decision. [Spelling evaluation](app/everyday/results/fuzzy-recovery)

## Version 0.6.1

Touch accuracy now shows where confirmed taps land on each key. Everyday sampling was opt-in until 0.6.6. Since 0.6.7 it is on by default and can be switched off. Its heatmap stays on the device and can be reset. It ships as a signed Android APK with its offline models included. [Emulator verification](app/everyday/results/touch-histogram)
