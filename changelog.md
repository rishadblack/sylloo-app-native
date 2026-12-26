# Changelog

All notable changes to `rishadblack/sylloo-app-native` are documented in this file.

## 0.3.4 - 2026-12-26

- Security: Back on Lock (also Sign in, PIN, Create PIN, Activate) showed the screen underneath, in Sylloo App the
  business's page with its session alive. Android takes the screen off by itself; each refused Back now
  changes the frame a little, so Android puts the screen back on top at once.

## 0.3.3 - 2026-12-08

- Works with NativePHP Mobile 4.9 (`~4.9.0`) and NativePHP Mobile UI 0.11 (`^0.11.0`).
- Tests: NativePHP 4.9 locks the element registry once the app has booted, so the test app registers the UI elements
  while it boots and each test starts with an open registry.

## 0.3.2 - 2026-11-22

### Security and fixes (audit 2026-11-21; needs the base's next release for C1, H3 and the poll part of H2)

- H1: Back on a shared screen the device must pass first (Activate, a state, Sign in, PIN, Create PIN, Lock) does
  nothing while the device is not ready; before, it showed the app screen underneath (Home below Lock).
- H1/H2: `NeedsReadyDevice` also asks on each tap of the person (the idle lock is checked before the action runs; the
  tap starts the idle time again) and in `onResume()` (a screen of the app with its own `onResume()` calls
  `deviceReady()` there).
- H2: `ReadyDevice::screen(bool $touch = false)`: a poll no longer starts the idle time again, so a till that polls
  every minute locks when left alone. `deviceReady()` (a screen opens) still does.
- S2: a fingerprint answer counts only for the prompt this app opened, once, within 2 minutes (`Fingerprint::ASKED_KEY`);
  the shortcut is turned on or off only on an unlocked phone; Android is asked for strong (class 3) biometrics only.
- S1: the cloud window's Kotlin filter refuses every port but the office's (`office_port` from `erp.base_url`, sent by
  `CloudWindow`), as `WindowRules` does; four port cases in the shared window cases.
- S3: a call recording whose name time is more than 15 s before the call's start, or that closed more than 15 s before
  its end, is not this call; the time in a name is read only as a whole run of digits, so a phone number keeps its
  digits for the other-number guard.
- H4: the SMS background job uses a flag instead of a thread-owned lock, which stayed taken when the run resumed on
  another thread after `setForeground()` and silently stopped every later run.
- H5: each reminder button has its own intent (`sylloo-notice://<action>/<id>`), so neighbouring ids no longer share one.
- H6: when Android hands back a cached (stale) fix, the location reading listens for a new one instead of timing out.
- H7: Bluetooth and network print writes have a deadline (15 s + 1 s per 4 KB, at most 2 min); then the job answers
  `failed` / `timeout`. A Bluetooth socket that did not connect is closed.
- S4: a network printer target on this device (`localhost`, `*.localhost`, `127.x`, `0.x`) or below port 1024 is refused
  (`PrinterTarget` and Kotlin `PrinterTarget`); the address is resolved first and a loopback, any-local or multicast
  one is refused too.
- S5: the cloud window's downloads follow redirects themselves (at most 5, https, or http after http, no user info)
  and send the window's cookies only to the page's own scheme, host and port (`WindowFilter.cookieFor`); Android's
  download manager kept them on a redirect to file storage on another host.
- S6: location, fingerprint and APK install permissions left `nativephp.json` for switches (`features.location`,
  `.fingerprint`, `.app_update`, env `SYLLOO_NATIVE_LOCATION` / `_FINGERPRINT` / `_APP_UPDATE`, on by default).
  Off, the permission is not in the APK and `Lock`, `Location::fix()` and `Update::install()` answer without asking
  the phone. **The till sets location and fingerprint off.**
- S7: the build hook writes a file only when it changed, fails the build when a write fails or the manifest is
  missing or still allows backup, and says "app backup turned off" or "already off".
- S8: call recording copies older than a week are swept, and all of them when the feature is off (also by
  `Calls.RecordingDrop`).

### Fixes (audit 2026-11-21, medium bugs)

- B1: the call list's last id stops before a call to an unknown number while the app's key list is empty or cut at
  5,000 (`CallRules.complete`), so a work call is never passed over for good.
- B2: a recording the recorder may still be writing (changed in the last 10 minutes) that cannot be copied answers
  `none` (asked again) instead of the final `unsupported`.
- B3: `Notices::schedule()` answers `notifications_off` (kept and armed) while Android does not show the app's
  notices; the alarms are armed again after a clock or time zone change, a change of the exact-alarm permission and
  at each start (`Notice.Opened` with `rearm`); a tap carries a `tap` id, and `Notices::firstTap()` handles it once
  (the event and the kept answer).
- B4: a background send counts as done only when the command prints `DONE` or `NOTHING`; a run without either (a
  fatal PHP error) is tried 5 times, then given up. A new schedule replaces a run waiting for its backoff, and
  `period_minutes` 0 stops the repeating run.
- B5: a crashed or killed web view renderer no longer ends the app: the cloud window opens a new web view on the last
  page (at most 3 a minute, then `on_failed` with `renderer_gone`); the print page and pop-up catcher drop theirs.
- B6: links with `|`, `{`, `}`, `^` or a backtick in their path, query or fragment work in the cloud window (escaped
  for the Kotlin parser only; never in the host, never `\`). Two new shared window cases.
- B7: printing: a PNG is decoded off the main thread at most twice the paper's width; the receipt is drawn at the
  printer's dots (sharp on a density-1.0 till); jobs run one at a time in order.
- B8: an over-long keyboard scan is dropped whole (with its Enter), not delivered as its last characters; a Code 39
  from the camera counts only when two frames agree.
- B9: a permission or screen answer reaches PHP when Android made the activity again meanwhile (`OneAnswer`).
- B10: a GPS fix within 100 m wins over a network fix with a smaller accuracy number: its time is satellite time.
- B11: the print page's web view is dropped when Android's print screen is done, not after 60 s.

### Performance and battery (audit 2026-11-21)

- P1: screens that poll wake every 2 seconds (was every second) and build the base's view once per wake (the face
  keeps it for the turn; the base's `placeLines()` takes the built view).
- P2: the lock screen asks the phone and the person's choice for the fingerprint shortcut once per 30 seconds, not
  for every PIN digit.
- P3: the SMS job's own checks grow apart while nothing waits (5, 10, 20, then every 30 minutes); a run that sends
  starts over at the check time. The wake push still starts a run at once.
- P4: the live socket closes a minute after the app leaves the screen and opens again when it comes back
  (`LiveConnected` with `reconnected`).
- P5: the two wakes of one call end start one background run, online only, tried again after 1, 2, 3… minutes.
- P6: a recording asked for again uses the copy and its SHA-256 made before; one folder listing serves the calls of
  one run (20 s).
- P7: an update APK downloaded before is checked and used again after the "install unknown apps" setting; the
  download sends `UpdateProgress` (new event, tenths).
- P8: the QR screen keeps one decoder and one frame buffer.

### Low and quality (audit 2026-11-21)

- Unused camera photos for an upload are deleted at once, the others after an hour.
- The Keystore key is made, and a secret written, by one thread at a time.
- `Documents::forget()` and `Camera::forget()` delete only a file right inside their own folder (real path).
- `Sms::send()` with a slot never sends from another SIM: an empty slot answers `no_sim`.
- Seven base icons got a native icon (`arrow-clockwise`, `arrow-left`, `chat-dots`, `play-circle`, `shield-check`,
  `shop`, `x-circle`); a test checks every icon the base names.
- `.gitattributes` ships `resources/android-tests` and `tests/Fixtures/window-cases.json`, which the build hook
  copies; `nativephp/mobile` is `~4.8.0` (the Kotlin uses its internals).
- `PluginTest` looks for each bridge class inside its own object's braces.

### Added since 0.3.1 (not listed before)

- 4552812: Share file, document picker and second screen jobs (off by default); the live job; the call recording
  folder.
- ed88482: the bundled Bangla font (`SYLLOO_NATIVE_BANGLA_FONT`, off by default); the push permission, push token and
  update events broadcast globally, and `SyllooEvents` tries a dropped queue write again; `ShareFunctions` renamed
  `FileShareFunctions`.
- 9ba1032: fields keep what was typed above a notice; back arrow on screens opened on top; the QR scanner's Cancel in
  the app's look and language; PIN pad digits in Bangla.

## 0.3.1 - 2026-11-18

### Fixed

- Android release builds no longer stop at lint (`SpecifyForegroundServiceType`) when `features.sms_send` is off: the
  phone-SMS notice keeps its `dataSync` type, and the manifest line for it is still added only when the job is on.

## 0.3.0 - 2026-11-18

### Fixed

- The cloud window no longer shows the business's sign-in page after the page's own Sign out (as the desktop app):
  `/member/login` and `/login` end the session (`ENDED`, a new ticket) even though `/member/login` lies under
  `/member`; `/member/theme/logout`, `/member/logout` and `/logout` are the new decision `SIGN_OUT` (the `ended`
  callback gets the text `signed_out`, `WindowSession::SIGNED_OUT`), so the app signs the person out instead of quietly
  signing them in again. Each page the window starts to load is checked again in `onPageStarted`, which also sees a
  form sent with POST and the page its answer leads to (`shouldOverrideUrlLoading` never sees a POST).
  `WindowSession::decide()` answers `sign_out` / `ended` the same way; new cases in `tests/Fixtures/window-cases.json`.
- The page's own Sign out on the phone really signs out: Android shows `onPageStarted` the Sign out POST only after the
  business answered it, and its redirect to the sign-in page (on Practice the Live sign-in address) came through as
  `ENDED` with that address, so the app signed in again quietly. `shouldInterceptRequest` now sees the Sign out before
  it is sent, and for 15 s its answer counts as `SIGN_OUT` (`WindowFilter.afterSignOut`, JVM test).

### Added

- Call recordings (crm-call-recording-plan.md CR3), off unless the app turns on `features.calls_recording` (env
  `SYLLOO_NATIVE_CALLS_RECORDING`); it adds no Android permission. `Calls.Folder` (Android's folder chooser for the
  phone's own call recorder's folder, read grant of that folder only, kept; or `forget`; event `CallsFolderAnswered`),
  `Calls.FolderStatus`, `Calls.Recording` (one saved call's file found by `RecordingRules`, copied app-private, AAC
  re-wrapped as `.mp4` with MediaMuxer, with size and SHA-256) and `Calls.RecordingDrop`. PHP `CallRecordings`,
  `Data\CallRecordingFile`. JVM tests `RecordingRulesTest` (8); Pest `CallRecordingTest`.

- Work calls (crm-call-recording-plan.md CR2), each off unless the app turns it on: `Calls.Recent` (`features.calls_recent`,
  env `SYLLOO_NATIVE_CALLS_RECENT`) reads the call list after a row id and hands back only the calls whose number ends
  in one of the app's compare keys (the last 9 digits of the numbers of the employee's own records): a private call
  never reaches PHP; it reads only id, number, type, date and duration, never names. `Calls.Ended`
  (`features.calls_ended`, env `SYLLOO_NATIVE_CALLS_ENDED`) wakes the app's send command a few seconds after a call ends
  (a PHONE_STATE receiver, and a WorkManager watch of the call list as the second way). `Calls.Permission` (event
  `CallsPermissionAnswered`), `Calls.Status`. PHP `Calls` (also `Calls::key()`, the same compare key as Kotlin),
  `Data\PhoneCall`, `Data\CallsRead`. The build hook adds READ_CALL_LOG (calls_recent) and READ_PHONE_STATE plus the
  receiver (calls_ended) only when on; READ_PHONE_STATE shared with phone SMS is written once. JVM tests
  `CallRulesTest` (8); Pest `CallsTest`. Recording calls is not here (CR3).
- Push: a data message's `open`, `open_id` and `actions` (at most two buttons, labelled only from the app's own map
  `Push.Labels` / `Push::labels(['crm.call' => 'Call'])`; an unknown label shows no button). A tap keeps
  `{url, open, open_id, action}` for `Push.Opened` / `Push::tapped()` and sends `NoticeOpened` as well as `PushOpened`.
  JVM tests `PushRulesTest` (4).
- The CameraX libraries the photo, QR and barcode screens use (camera-core, camera-camera2, camera-lifecycle,
  camera-view 1.4.1) are declared in `nativephp.json`; before they only came from NativePHP's app template.

- Timed notices (crm-employee-app-plan.md §4.4), off unless the app turns on `features.notice_schedule` (env
  `SYLLOO_NATIVE_NOTICE_SCHEDULE`): `Notice.Schedule` (a notice shown by an exact alarm at its minute, also offline,
  with the app closed and after a restart or an app update; the app's texts; buttons Call (opens the app with the
  action `call`, no number kept on the phone) and Later (the app's choices: minutes or a fixed time)), `Notice.Cancel`
  (one id or a whole group), `Notice.Opened` (what the tapped notice opens, once; also the event `NoticeOpened`). PHP
  `Notices`. The build hook adds USE_EXACT_ALARM (SCHEDULE_EXACT_ALARM up to Android 12L), RECEIVE_BOOT_COMPLETED,
  the alarm and restart receivers and the two small screens only when on; a permission two switched-on jobs share is
  written once (all blocks are taken out first, then added). JVM tests `NoticeRulesTest` (6); Pest `NoticesTest`.

- Phone SMS (phone-messaging-plan.md SM2), off unless the app turns on `features.sms_send` (env
  `SYLLOO_NATIVE_SMS_SEND`): `Sms.Send` (one SMS from a SIM slot through that subscription's SmsManager, multipart for
  a long or Bangla text, sent and delivered answers, failure reasons no_signal, no_service, no_balance (a guess from
  the network's cause), wrong_number, radio_off, blocked, permission, other), `Sms.Sims` (slot and operator; no SIM
  number), `Sms.Permission`; the background job `Messages.Start`, `Messages.Work`, `Messages.Stop`,
  `Messages.Status` (the whole loop in Kotlin, with the app closed: get, claim, send, report, pace, daily limit, pause,
  five failures in a row, Android's 30 SMS in 30 minutes; a foreground notice while it works; woken by an exact alarm,
  the push `{wake: messages}` and every return to the app). PHP `Sms`, `Messages` (the base's
  `Contracts\MessagingPhone`, bound by the provider), events `SmsAnswered`, `SmsPermissionAnswered`, native faces
  `Faces\MessagesAccept`, `Faces\Messages` (routes only with the switch on), texts `pieces.messages_notice_*`. The
  build hook adds SEND_SMS, READ_PHONE_STATE (only this job adds it), the exact alarm, FOREGROUND_SERVICE(_DATA_SYNC),
  the receivers and WorkManager's dataSync service type only when on. JVM tests `MessagesRulesTest` (12),
  `MessagesLoopTest` (15); Pest `PhoneSmsTest`.
- `Scan.Answer` / `Scanner::answer($id, $text, $kind)`: one line (ok green, warn amber, error red) under the aim box of
  the open camera screen for about 2 s, read out by TalkBack (remote-scanner.md §5). Off-switch rules as `Scan.Camera`.
  JVM tests `ScanAnswerTest` (3).

### Fixed

- The QR screen's Cancel and the photo screen's buttons sat under the navigation bar on Android 15 and newer (the
  screen is drawn edge to edge, and they used fixed pixel margins): they now keep clear of the system bars and the
  display cutout, as the barcode screen does.
- `Faces\NeedsReadyDevice::deviceReady()` handed a screen over with `replace()` from `mount()`, before NativePHP set up
  the screen's callback list, so the last frame failed ("$nativeCallbacks must not be accessed before
  initialization", logged). It now makes the list first.
- The native text, code and PIN fields never showed a value set by PHP (a scanned code, the default device name, a
  PIN cleared after a wrong try): `native:model.debounce.300ms="fields.{{ $field->name }}"` gave a `:value` that read
  the key `fields.{{ $field->name }}` as written, so the field stayed empty while PHP held the value. `partials/field`
  now binds `:value="$fields[$field->name]"` itself (same debounced sync back).
- Activate's "Scan QR code" (owner, 2026-11-18: "qr code scan but not working on activation"): the answer is heard
  without a `when` filter (the id is checked in `ScreenFace::qrAnswered`, which writes each answer to a debug build's
  edge-nav log). The office's activation QR now fills the code and activates at once (the person chose to scan it);
  16 digits alone only fill the field; any other QR says it is not an activation code; a refused camera or a camera
  that did not start says so (`pieces.scan_qr_denied`, `scan_qr_failed`) instead of "Scanning comes in a later
  version".

- The camera screen's "Continuous scan" switch had no visible track or thumb (on and off looked the same): it is now
  drawn by the screen (teal track on, grey off, white thumb; TalkBack: a switch, On / Off), and the grey "Cancel"
  button is a dark pill reading "Done" in the app's language (`pieces.scan_on`, `scan_off`, `scan_done`). Two more
  `ScanModeTest` tests.

### Changed

- `Scan.Camera` reads faster and feels smoother (owner, 2026-11-18). The old screen read the whole 1280 × 720 frame
  with TRY_HARDER, as the sensor lies (sideways), then turned, each also inverted: up to four slow passes per frame,
  and a code held level on an upright phone always needed the second one (PC: 67–96 ms to read a code, 118 ms per
  empty frame). Now `BarcodeReader` cuts the aim box out of the visible part of the frame (CameraX view port), turned
  upright, and reads it quickly, plus one extra try that changes per frame (the box turned a quarter, light on dark,
  the whole visible picture): PC 0.4–0.6 ms to read a level code, about 8 ms per empty frame. The frame buffer is
  reused (no 1 MB allocation per frame).
- Many in a row: an item held under the camera now counts once, however long (before: again every 1.5 s). The same
  code counts again after it was out of sight for 0.8 s; a different code counts at once (`ScanRepeatGuard`).
- The camera screen: a line sweeps the aim box while it looks; a green flash with the beep and buzz per read; tap to
  focus; a torch button when the phone has a light; opens at 1.5× zoom with focus on the box; a quick fade instead of
  the slide on open and close; the camera service starts while the permission is asked. Its times (open → first
  frame, open → first read, read time per frame) go to the log under `SyllooScan` when it closes.
- Continuous scan on / off (owner, 2026-11-18): a switch "Continuous scan" / "একটানা স্ক্যান" / "Jatkuva skannaus"
  next to the torch on the camera screen. On: many in a row, as before; off: the screen closes after the first code
  and sends only that one (no second code can slip in before it closes). The phone keeps the person's choice per app
  (SharedPreferences `sylloo_app_native_scan`), and it wins next time: `Scanner::camera()`'s `continuous` is now the
  first-time default. New `switchable` argument (default true; false hides the switch and the app alone decides). The
  call also sends `switchable` and `continuous_label` (the switch's text in the app's language, new lang key
  `pieces.scan_continuous`). `ScanReceived` and `ScanCameraClosed` have a new optional `continuous` (null when not
  sent), so old listeners keep working. JVM tests `ScanModeTest` (5).
- The pure parts moved to `resources/android/BarcodeDecoder.kt` (`BarcodeDecoder`, `BarcodeReader`, `AimBox`,
  `ScanRepeatGuard`, `ScanStats`, `ScanMode`); JVM tests `BarcodeDecoderTest` (15) and the new `BarcodeReaderTest` (10).

## 0.2.0 - 2026-11-18

### Added

- Switched jobs for the Android till, each off unless the app turns it on (config `sylloo-app-native.features.print`,
  `features.scan_keys`; env `SYLLOO_NATIVE_PRINT`, `SYLLOO_NATIVE_SCAN_KEYS`). Off: the PHP class answers
  `not_set_up`, the Kotlin job refuses, and the build has none of its permissions.
- `Print.Receipt`, `Print.Printers`, `Print.Drawer` behind `Printer` (`receipt()`, `picture()`, `drawer()`,
  `printers()`): the receipt page drawn off the screen (no network, no scripts) as a 1-bit dithered ESC/POS raster
  picture for 58 / 80 mm paper, over Bluetooth (paired), USB or the network; the cash drawer kick. Plain outcomes
  (`Data\PrintOutcome`), the final one as the event `PrintAnswered`. `Data\PrinterTarget` reads and writes the printer
  addresses (`bt:…`, `usb:vvvv:pppp`, `net:host[:port]`).
- `Scan.Keys` behind `ScanKeys` (`on()`, `off()`): a scanner that types while no field has the cursor; each code as
  the event `ScanReceived` (config `sylloo-app-native.scan_keys`).
- `Scan.Camera` behind `Scanner::camera(string $id, bool $continuous = true)`, off unless `features.scan_camera`
  (env `SYLLOO_NATIVE_SCAN_CAMERA`): the package's own barcode screen (CameraX + ZXing core, like `Qr.Scan`) reads
  EAN-13, EAN-8, UPC-A, UPC-E, Code 128, Code 39 and QR, also a frame lying on its side. Many in a row: stays open, a
  beep and a buzz per read, the same code again within 1.5 s ignored, a Done button. Each code as `ScanReceived`
  (`source` camera, new `format` and `id`); the close as the new event `ScanCameraClosed` (`status`, `id`, `count`).
  On, the build adds only the optional camera feature lines (the CAMERA permission is already declared for `Qr.Scan`
  and `Camera.Take`). JVM tests decode generated barcode pictures (`BarcodeDecoderTest`).
- The build hook writes `res/values/sylloo_features.xml` and adds the print job's permissions (`BLUETOOTH_CONNECT`;
  `BLUETOOTH` up to Android 11; optional Bluetooth / USB host features) to the generated manifest only when it is on.
- App backup off for every app (plan §7.10): the build hook sets `android:allowBackup="false"` on the generated
  manifest and names two rule files it writes (`res/xml/sylloo_backup_rules.xml`,
  `res/xml/sylloo_data_extraction_rules.xml`) that exclude every domain from the cloud backup and from the
  device-to-device transfer (Android 12+) (`Support\BackupManifest`).
- JVM tests for the raster encoder, the drawer bytes, the printer addresses and the scanner's grouping.
- The fingerprint shortcut (`Faces\Fingerprint::addTo()`, `Contracts\FingerprintChoices`): "Use fingerprint" on the
  lock screen (`lock.below_pad`) for a person who chose it, and the on / off choice in PIN settings
  (`pin_settings.bottom`), both through `Lock.Prompt`; the PIN stays the only way after a restart of the app.
- The cloud window opens calls, mail, messages, maps and WhatsApp links in the phone's own apps
  (`WindowFilter.opensPhoneApp`, `WindowExternal`), instead of handing them to PHP as a leave.

### Fixed

- The build hook no longer adds a switched job's manifest block a second time when NativePHP's next build left the old
  block glued to the end of a line (`FeatureManifest::remove()` also matches a block that does not start a line).
- `Scan.Keys`: a scanner's Enter that comes after the quiet gap already ended its code (a slow Bluetooth link) is
  still kept from the app, within 1 s (`ScanKeyGrouper::LATE_ENTER_MS`); before, the stray Enter reached the screen
  and the next code was lost. An Enter that comes before the quiet timer ran now ends the code instead of dropping it.

### Changed

- The employee cloud window keeps its session alive too: `WindowSession::EMPLOYEE_KEEP_ALIVE`
  (`/employee/app/keep-alive`; the ERP answers 401 `device_disconnected` when the device or the sign-in ended).

## 0.1.0 - 2026-11-17

First release: the phone package of Sylloo App (NativePHP for Mobile 4, Android).

### Added

- Native faces (`nativephp/mobile-ui`) of the shared screens of `rishadblack/sylloo-app-base`: Activate (with Scan QR
  code), Sign in, Create PIN, PIN pad, Lock, the state screens, Businesses, PIN and lock settings, About, Language. Each
  face only drives the base's screen logic; `ReadyDevice` / `NeedsReadyDevice` ask the base's `FirstScreen`.
- Kotlin jobs, each behind its own PHP class: `Clock.Elapsed`, `Secret.Set/Get/Delete` (Android Keystore),
  `Lock.Prompt` (biometric), `Location.Fix`, `Camera.Take` (selfie with outline or back photo, no gallery, made small),
  `Qr.Scan` (CameraX + ZXing, offline), `Push.*` (FCM without the Google gradle plugin), `Sync.Schedule` (WorkManager),
  `Update.Install` (signed APK, SHA-256), the phone's name.
- The cloud window element `<native:sylloo-window>`: the business pages between native bars, without the app's bridge;
  filter from the base's window rules, uploads, downloads, print, back, keep-alive.
- Texts in English, Bangla and Finnish; Boost guideline.
