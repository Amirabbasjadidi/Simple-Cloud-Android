# Android overrides of the Simple Cloud design system

The global design system lives in the server repo: `design-system/simple-cloud/MASTER.md`, with the
implemented colours in `static/app.css` (they win over MASTER.md where they differ). This file only
lists what is **different or extra on Android**, the same way MASTER's `pages/` files override it.
Anything not listed here follows MASTER.md and app.css unchanged. Never copy and diverge: change the
web source first, then mirror it here.

## Where each shared piece comes from

| Piece | Web source | Android | How to update |
|---|---|---|---|
| Colours (light + dark) | `static/app.css` `:root` / `[data-theme="dark"]` | `ui/theme/Color.kt`, same token names in camelCase | Copy the hex values by hand |
| Spacing, radii | `--space-*`, `--radius-*` | `ui/theme/Dimens.kt` (1 px = 1 dp) | By hand |
| Text sizes, weights, line heights | `--text-*`, `body`, `h1`–`h3`, `.btn`, `label` | `ui/theme/Type.kt` (px → sp) | By hand |
| Fonts | `static/fonts/` (woff2) | `res/font/` (TTF of the same releases: Vazirmatn v33.003 variable, Fira Sans 4.202) | Download the TTFs from the same releases |
| Icons | `static/icons.svg` | `res/drawable/ic_*.xml` | `python tools/svg_to_vectors.py <server>/static/icons.svg` |
| Persian wording | `simplecloud/translations/fa.json` | `res/values/strings.xml` | Copy exact terms; app-only strings are marked |

## Overrides

### Touch targets: 48dp
The web's `--tap` is 44px. Android's minimum is 48dp (Material, Android accessibility guidance), so
every tappable element is at least 48×48dp (`Dimens.tap`). Visual size can be smaller; the hit area
can't.

### Material 3 role mapping
Stock Material 3 components are used (`system-controls`), coloured from the web tokens
(`Theme.kt`):

| M3 role | Token |
|---|---|
| primary / onPrimary | primary / onPrimary |
| primaryContainer, secondaryContainer / on… | primarySoft / onPrimarySoft (selected tab indicator = web's active nav link) |
| background / onBackground | bg / fg |
| surface, surfaceContainer, …Low, …Lowest, …High (dialogs, menus: the web's `.dialog`) | surface |
| surfaceVariant, surfaceContainerHighest | surface2 |
| onSurfaceVariant | fgMuted |
| outline / outlineVariant | borderStrong / border |
| error / onError, errorContainer / on… | danger / onDanger, dangerSoft / onDangerSoft |
| tertiary | accent |

Tokens with no M3 role (success, warning, accent, borderStrong, ring, backdrop, …) are read from
`SimpleCloudTheme.colors`. Material You dynamic colour is **off**: the app always uses the web
palette. Hover tokens are mirrored for parity but unused (no hover on touch).

### Top-level navigation
The web has a sidebar (Files, Upload, …). The app has three top-level destinations: **Files**
(فایل‌ها, `folder` icon), **Transfers** (انتقال‌ها, `upload` icon, app-only: the upload queue) and
**Settings** (تنظیمات, `settings` icon).
- Width < 600dp (phones in portrait): bottom navigation bar.
- Width ≥ 600dp (phones in landscape, tablets): navigation rail at the start edge (right in RTL).
- Back from any tab returns to Files, then leaves the app. Each tab keeps its own state.
- The selected item uses primarySoft / onPrimarySoft, like the web's `aria-current` nav link.
- Labels scale with the system font. Above 130% the bottom bar gets 8dp extra top padding, because
  Material 3 otherwise leaves the selected indicator touching the bar's top edge.

### System bars (edge-to-edge)
The app draws behind the status and navigation bars (required from targetSdk 35). Bars are
transparent; their icons follow the system light/dark mode, which is also the app's mode. Content
is padded by the window insets (Scaffold), so nothing sits under the bars, the gesture area or a
display cutout. The window background before Compose starts is `bg`, so dark mode has no white flash.

### Storage usage (Settings)
Under the username, the web's sidebar usage box: «فضای استفاده‌شده», a bar when the account has a
quota (danger from 90 %, like `.progress-warn`), then «x از y استفاده‌شده (n٪)» or «x استفاده‌شده ·
بدون سهمیه». Used includes unfinished uploads, like the web. Loaded when Settings opens; nothing
shows if it can't be loaded (informational, like the web).

### Light / dark
Settings → «ظاهر» (Appearance), three radio rows: «مطابق سیستم» (follow the system, default, like the
web's `prefers-color-scheme`), «حالت تاریک», «حالت روشن» (the web's own words for its toggle). The
choice is put into the app's Configuration (`AppSettings`), so the window background before Compose
starts, the system-bar icons and every screen follow it; changing it recreates the screen and keeps
the current tab.

### Language and direction
Persian (RTL) by default regardless of the phone's language; English selectable in Settings and on the
pairing screen. The pairing screen uses the web's language link (base.html): a ghost button at the top
end with the language icon and the other language named in itself («English» / «فارسی»).
Layout uses start/end only, so RTL needs no overrides. Icons the web flips in RTL (`icon-flip`, e.g.
`logout`) are `autoMirrored`. Persian UI uses Vazirmatn for all text (as the web's `:root[lang="fa"]`);
English UI uses Fira Sans with Vazirmatn as the fallback for Persian characters (Android 10+; on
Android 8–9 the system font is the fallback). Language names in the picker are written in their own
language, as on the web.

### Buttons, inputs, alerts
Material 3's defaults differ from the web, so they are overridden to match app.css:
- Buttons (`ui/Buttons.kt`, `AppButton`): 8dp corners (`--radius`) instead of Material's pill.
  `primary` = `.btn-primary` (primary fill, onPrimary text); otherwise `.btn` (surface fill, fg text,
  1dp borderStrong outline). Danger actions use the `danger` colour as text (`.btn-danger-ghost`).
- Text fields: outlined, 8dp corners, borderStrong outline, a visible label (floats when filled),
  errors under the field in `danger` and announced by TalkBack. Latin values (addresses, codes,
  usernames) are typed and shown left-to-right in the Persian UI too.
- `ErrorAlert` (`ui/Alert.kt`) = `.alert-error`: dangerSoft box, onDangerSoft text, alert icon,
  announced politely.

- Dialogs: surface background and 12dp corners (`--radius-lg`), like the web's `.dialog`.

### QR scanner (app-only)
Full-screen camera, dark in both themes like any camera view: preview, a white 3dp square frame
(65 % of the shorter side, 12dp corners), a close button (48dp, top start, labelled «بستن») and the
instruction on a black 70 % scrim above the gesture bar (white text: ≥ 8.6:1 over any picture).
Status-bar icons are white while it is open. If camera access is denied: a message and
«باز کردن تنظیمات برنامه»; typing the code always remains as the alternative.

### File browser (Files tab)
- A list, not the web's grid: rows like the web's `.item` with a 40dp surface2 tile holding the kind
  icon (folders in `accent`, the web's folder colour), the name (two lines at most) and size · date
  (two lines at most, so large text still shows them). Rows are 64dp tall; the download button 48dp.
- Dates as the web's `toLocaleString()`: in Persian the Persian calendar with Persian digits.
- Top bar: back (in folders), search, sort. Search opens a field under the bar and searches all
  folders (debounced like the web). Sort = the web's six orders in a menu, remembered.
- Breadcrumbs under the bar in folders («فایل‌های من › …»), scrollable, 48dp crumbs.
- Each row ends with the web's «عملیات بیشتر» menu (`more` icon, labelled with the item's name):
  folders «تغییر نام», «انتقال»; files the same, after the download button. Folders read
  «پوشه · date» like the web's folder meta.
- The top bar's `more` menu holds «پوشهٔ جدید» (the web's toolbar button); later the other
  toolbar actions go there too, so the bar keeps four icons. At 200 % font the root title
  «فایل‌های من» is cut short in portrait (TalkBack still reads it whole; the Files tab names it).
- New folder / rename are the web's `SC.prompt`: a dialog with a labelled field, the keyboard
  open, the file's base name preselected (folders: all). Server errors (e.g. 409 name taken) show
  under the field and the dialog stays open, instead of the web's toast.
- Move is the web's move dialog: «انتقال «name»», every folder by full path as a radio list (a
  folder can't go into itself or its subfolders), the current folder preselected; «انتقال» is
  enabled once another folder is chosen. After any change every open folder reloads.
- Delete (last menu entry, danger colour like `.menu-item.danger`): a file goes to the trash at
  once and a snackbar ««name» به سطل زباله رفت.» offers «برگرداندن» (the web's 8 s toast; here
  Material's long duration). A folder asks first («پوشه حذف شود؟», danger «حذف»).
- Multi-select (the web's checkboxes + selection bar): long press a row, or «انتخاب» in its menu
  (so it doesn't depend on a gesture; TalkBack also offers the long press as «انتخاب»). While
  selecting, a tap toggles a row, a checkbox replaces its actions, and selected rows get primarySoft
  (details in fg there: fgMuted on dark primarySoft is 4.49:1). The top bar becomes the selection
  bar: close («لغو انتخاب»), «n مورد» (app-only: the web's «n مورد انتخاب شده» doesn't fit), then
  download, move, delete (danger). Back clears the selection. Download = one file as itself, else
  one ZIP from `/files/zip` named like the server does («folder.zip» / «Simple Cloud.zip»), with an
  indeterminate bar (no size). Move takes several items (app-only; the web moves one at a time).
  Delete: files go to the trash with Undo; with folders it asks first and has no Undo, like the web.
- Folder menu: «دانلود به‌صورت ZIP».
- Sentences that start with a quoted name begin with a direction mark (RLM in Persian, LRM in
  English): Android picks a paragraph's direction from its first strong letter and ignores the
  bidi isolates, so a Latin name would otherwise turn a Persian sentence left-to-right.
- Thumbnails in the 40dp tile (cropped, 8dp corners), over the kind icon so a failed load just
  shows the icon (the web's `onerror`): images load `preview_url` (Coil decodes at tile size; the
  server has no smaller size), PDF/video/audio load `thumb_url` when `thumb` is `ready` (audio also
  when `missing`: the server reads the cover then). Missing PDF/video thumbnails are drawn on the
  phone one at a time, like static/thumbs.js: PDF page 1 (PdfRenderer, PDFs ≤ 50 MB, white paper)
  or a video frame at min(1 s, duration/10) (MediaMetadataRetriever over HTTP with the token), 320 px
  wide, JPEG 75 (lower if over 300 KB), PUT to the server. A file that can't be drawn gets an empty
  PUT ("none"); a failed download is left for the next visit.
- Images open in a full-screen viewer (dark in both themes, pinch / double-tap zoom). Video, audio,
  PDF and text open the preview (the web's preview dialog as a screen, no bottom bar): title = name,
  back «بستن پیش‌نمایش», download (save a copy) and a menu with «باز کردن با برنامهٔ دیگر» (app-only).
  - Video/audio: Media3 PlayerView streaming `preview_url` (Range, Bearer token); nothing plays until
    the user taps play (ux: click-to-play), paused when the app goes to the background. The player
    and its timeline stay left-to-right in RTL (Material's bidirectionality rule for media). Audio:
    the cover (or the audio icon) in a 160dp tile above a 240dp control panel (smaller and PlayerView
    drops the time and the skip buttons).
  - PDF: downloaded to the cache copy "open" uses (progress bar), every page drawn on the phone with
    PdfRenderer at the screen width on white, on surface2, 12dp gaps, as they scroll near; each page
    is labelled «صفحهٔ n از m» for TalkBack, like the web's canvases. No zoom: «باز کردن با…» for that.
  - Text: the first 256 KB like the web, small monospace on surface2, each line in its own direction
    (the web's `dir="auto"`), and the web's note when the file is longer.
  Other files download with a progress dialog and open in another app; the download button saves a
  copy where the user picks.

### Share links and upload links (Files tab)
The web's share dialog and upload-link dialog become a screen each (more room than a dialog on a
phone): file/folder row menu «اشتراک‌گذاری», folder row menu and the top-bar menu «لینک آپلود» (the
folder being viewed). Under the title, the item's name; for folders and upload links the web's hint
as an info alert. «انقضای پیوند» as a radio list (the web's select; preselected like the web: 1 day
for shares, 7 days for upload links), password (LTR, hidden), the limit (digits only, «نامحدود»
placeholder), «فقط کاربران واردشده» as a whole-row checkbox with the web's hint, then a full-width
primary «ساخت پیوند». A new link is copied at once, like the web; on Android 13+ the system shows
its own "copied" confirmation, so the snackbar «پیوند کپی شد.» only appears on older versions. Then
«پیوندهای موجود»: the web's details line, «کپی پیوند» (`.btn`, disabled when expired) and «لغو»
(danger text, confirmed with the web's texts). The form pads for the keyboard (`imePadding`).
«پیوندهای اشتراکی» (top-bar menu) is the web's Shares page: «لینک‌های دانلود» and «لینک‌های آپلود»
with names, empty texts and the same actions. Names inside sentences («مقصد: …», «از: …», «آپلود
توسط …») are bidi-isolated so a Latin name doesn't reorder the Persian line.

### Fetch from URL («دریافت از نشانی», Files tab → top bar menu)
The web's fetch page as a screen: «نشانی‌ها (هر خط یکی)» (multi-line, LTR, URL keyboard) with the
web's hint as supporting text, «ذخیره در: path» as a button opening the folder list (the folder
being viewed preselected, like the web's `?folder=`), and a full-width primary «شروع دانلود». Then
«دانلودها»: each job's URL (LTR), a progress bar (success colour when done, danger when failed,
indeterminate while the size is unknown), the status in the web's words with size / name / the
server's error translated, and «دانلود» (done) plus «انصراف» / «برداشتن». The list refreshes every
second while a job is waiting or running (every 5 s after an error), then stops, like fetch.js.

### Trash («سطل زباله», Files tab → top bar menu)
The web's Trash page as a screen in the Files tab (back returns to the folder): the intro with the
number of days (taken from the files' own `purge_at − deleted_at`, the API has no setting for it),
«n فایل · size که هنوز از فضای شما کم می‌کند», and «خالی کردن سطل زباله» as a danger text button.
Each row: name, «size · از: path · n روز تا حذف همیشگی», then «بازگرداندن» (`.btn` with the refresh
icon) and «حذف همیشگی» (danger text). Delete forever and empty ask first with the web's texts. An
empty trash shows the trash icon, «سطل زباله خالی است.» and «رفتن به فایل‌ها». Pull to refresh.

### Uploads (Transfers tab, app-only)
- Files tab: an upload button in the top bar, and «بارگذاری فایل‌ها» on empty folders (the web's
  empty-state action). The system picker, then a dialog «بارگذاری فایل‌ها» with «پوشهٔ مقصد» as the
  same radio list of folder paths as move (the folder being viewed preselected, like the web's upload
  page opened from a folder) and «بارگذاری». A snackbar confirms.
- Transfers: one row per file, newest first: kind icon, name, «بارگذاری در «پوشه»» · size, a progress
  bar once bytes move, and the state in the web's words («در انتظار», «مشکل در اتصال، تلاش دوباره…»,
  «بارگذاری شد» in `success`, server errors in `danger`). Actions: cancel while unfinished; try again
  and remove when failed; remove when done; «پاک کردن تمام‌شده‌ها» as a text button (a bin icon would
  suggest deleting files on the server).
- One ongoing notification («صف بارگذاری» channel, low importance) with the current file and how many
  are left; notification permission is asked the first time files are picked (Android 13+).

### Share target (app-only)
"Share → Simple Cloud" from any app opens «بارگذاری در سیمپل کلاد»: a close button (back to the app
that shared), the shared file names, «پوشهٔ مقصد» as a radio list of folder paths («عکس‌ها / ۲۰۲۶»,
the last folder used preselected), and a full-width primary «بارگذاری». The files are copied into
the app first (the share's permission ends with the screen), with a progress bar, then queued; a toast
confirms. A share without files shows an error alert. Not paired yet: pairing first, then this screen.

### Automatic backup (Settings → «پشتیبان‌گیری خودکار», app-only)
- A whole-row switch with what it does under the title. Before the system permission prompt, an
  info alert (the web's `.alert-info`, primarySoft) says why photo/video access is needed, with
  «اجازه دادن». Limited access (Android 14 "selected photos") shows the same alert asking for all.
- Once on: «پوشه‌های گوشی», every phone folder with photos or videos (path left-to-right, count),
  each a checkbox row; ticking one asks for its destination (dialog: «پوشهٔ جدید «Camera»» named
  after the folder, preselected, or an existing server folder by path). A chosen folder shows
  «مقصد: …» under it, tappable to change.
- «شرایط»: «فقط با Wi‑Fi» (on by default) and «فقط هنگام شارژ», whole-row switches.
- Status: «آخرین پشتیبان: …» (Persian calendar) or «هرگز», how many files are backed up, and
  «پشتیبان‌گیری همین حالا» (the web's "Back up now").
- Backup uploads appear in Transfers like any upload, with their own notification.

### Battery guidance (app-only)
At the bottom of the backup screen, one row: a green ✓ «پشتیبان‌گیری می‌تواند در پس‌زمینه اجرا شود.»
when the app is exempt from battery optimisation, otherwise a red alert icon with «ممکن است گوشی
پشتیبان‌گیری را متوقف کند…». It opens «جلوگیری از توقف پشتیبان‌گیری»: why, then two numbered steps
(headings). 1: «اجازه دادن» asks Android for the exemption in place (status re-read on return,
then «انجام شد…» in `success`). 2: the phone maker's own setting in an info alert (Xiaomi, Samsung,
Huawei/Honor, Oppo/Realme/OnePlus, Vivo; general advice otherwise) and «باز کردن تنظیمات برنامه».

### Launcher icon
The web's `cloud` icon (its brand mark) in white on `primary`, as an adaptive icon with a monochrome
layer for themed icons.

### Empty states
Centered 56dp icon (the web's `.icon-xl`) in fgMuted above a fgMuted message in body size.

### Motion
Only stock Material transitions for now. They follow the system animation scale, so "Remove
animations" in accessibility settings turns them off.

### In-app update (app-only; terms from the server's app page)
The website has no update UI: the server's admin card and its public `/app` page are the source of
the terms («نسخه»، «یادداشت‌های انتشار»، «اجازه از این منبع»، «هنوز برنامهٔ اندرویدی بارگذاری نشده است.»).
- Settings → «به‌روزرسانی» (while paired), between automatic backup and appearance: «نسخهٔ نصب‌شده»
  as a value row; then either «نسخهٔ x آماده است · size», the release notes (UI language, else the
  other one, each in its own direction) and a full-width primary «دانلود و نصب»; or the status
  («در حال بررسی…»، «برنامه به‌روز است.» or the server's "nothing uploaded" text, announced politely)
  with «بررسی دوباره». A failure is shown under the button in `danger`, saying what to do.
- The download uses the same progress dialog as other downloads (cancel keeps the part for a resume).
- Android's "install unknown apps" permission is explained in a dialog first («اجازهٔ نصب»,
  «تنظیمات» opens that page); on return the update carries on by itself.
- Below the server's minimum version: a full screen instead of the app (cloud icon, «به‌روزرسانی
  لازم است», why, size, notes, «دانلود و نصب»), 480 dp wide at most like the pairing screen.
- One notification per new version (channel «به‌روزرسانی برنامه», default importance), never
  repeated; tapping it opens Settings.

### Grid view (the web's «شبکه‌ای / فهرستی»)
Grid by default, like the web; the choice is remembered and applies to every folder. The web's
segmented toggle sits next to its sort select; on a 360 dp top bar there is no room for two more
icons, so the view is the second group of the sort menu (its button reads «مرتب‌سازی و نما»).
Tiles follow `.item`: at least 150 dp wide (two columns on a phone, more in landscape), `surface`
card with a `border` outline and `radiusLg`, a 120 dp picture on `surface-2`, the name on one line
(semibold), details in muted text (two lines, so size and date survive large text), then the
download and ⋮ buttons at the end. Selected tiles use `primary-soft` with a `primary` border; while
selecting, a checkbox replaces the buttons, as in the list.

### Saving in the background (app-only)
«دانلود» saves (a file, a ZIP, from the preview or the fetch screen) no longer wait in a dialog: the
system «Save» picker, then a snackbar «دانلود در «انتقال‌ها» ادامه دارد.», and the row lives in
Transfers next to uploads: «دانلود در گوشی · size», a progress bar (indeterminate for a ZIP, which has
no size), «در حال دانلود · n٪», «مشکل در اتصال، تلاش دوباره…» while the network is away, then
«دانلود شد» in `success`. Cancel removes the half-written file. A low-importance «دانلودها»
notification shows progress. «باز کردن با…» and the app update still use the progress dialog: the
user is waiting to open the file.
