# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

Android remote control for Denon and Marantz AV receivers (`de.pskiwi.avrremote`, GPL v3).
Talks to receivers on the local network — there is no backend and no account.

**[TODO.md](TODO.md) is the backlog** — the next platform deadline, the structural items and the
housekeeping, each with file and line. Read it before proposing work of your own; what looks
like an oversight is usually already listed there with the reason it was left alone. When you finish
an item, **delete it** in the same commit rather than ticking it — the file only stays readable
because closed items do not accumulate, and the git history is where "what was done and why" lives.
If a closed item established something a live item still relies on, fold that into the live item.

**[CONNECTION.md](CONNECTION.md) is the reference for everything network-facing** — the two
transports, the reconnect loop and its generation counter, who decides when to hang up, and what
Doze does to all of it. Read it before touching `core/ResilentConnector`, `core/Connector`,
`ActiveHandler` or `http/HTTPSupport`; the non-obvious parts there are answers to field bugs.

**[RELEASE.md](RELEASE.md) is the release procedure** — where the version lives, how signing is
wired up, the tag convention, and the Play Console checklist with its deadlines. The one thing worth
knowing before reading it: the `v*` tag workflow publishes to **GitHub Releases only**; there is no
Play Store automation and never has been.

## Build and run

The build needs **JDK 17** and **Android SDK Platform 37.2**:

```sh
export JAVA_HOME=/opt/homebrew/opt/openjdk@17          # keg-only formula, not on PATH by default
export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools

./gradlew assembleDebug     # APK -> app/build/outputs/apk/debug/app-debug.apk
./gradlew build             # what CI runs: assemble + lint, both variants
$ANDROID_HOME/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`local.properties` is deliberately untracked — the SDK path comes from `ANDROID_HOME`.

`compileSdk 37` needs `compileSdkMinor 2` beside it: there is no base package `platforms;android-37`
in the SDK repository, only the minor versions `37.0`/`37.1`/`37.2`, and without the minor AGP looks
for `android-37` and fails with *"Failed to find target with hash string"*. Compile SDK 37.2 needs
AGP 9.4 or newer; the project is on 9.5.3 with Gradle 9.9.4.

`enableKotlin = false` in `app/build.gradle` is load-bearing: AGP 9 has Kotlin built in and otherwise
puts the kotlin-stdlib into the APK of this pure Java app (release 381 KB -> 1012 KB, measured).

**The tests cover the logic, hardly the screens.** They live in `app/src/test`, in the package of
the class they test, and run on the JVM with `./gradlew test` (since AGP 9 only for the debug
variant); there is no `src/androidTest`. Parsers, model lookup and the socket layer are covered
best, the reconnect loop against a receiver on localhost. The menus are not covered, and the
screens are only started. So do not report a change as verified because the build passed; verify on
a device or emulator instead. Worth knowing before writing more tests:

- `ScreenStartTest` opens every activity of the manifest in Robolectric's simulated Android 7 and
  15, turns it to landscape and closes it. It finds crashes on the main thread, layouts that do not
  inflate and framework calls newer than `minSdk` on that path, not wrong looks or behaviour. A
  crash on a background thread stays green, no connection is ever attempted, and what a screen shows
  only later is not covered: the tuner and Blu-ray layouts of the OSD, dialogs, menus. A new
  activity is covered without being named there; one that needs extras or a setting to stay open has
  to get them in the test. Robolectric downloads the Android images from Maven Central on the first
  run, in CI and the release workflow on every run, and 35 is the newest that runs on JDK 17. Tests
  without `RobolectricTestRunner` see the stub `android.jar` described below.
- **Stored data has to survive an update.** `SavedDataTest` reads the settings, renames and macros
  that 1.8.0 and 1.9.1 wrote, from `src/test/resources/de/pskiwi/avrremote/saved/`. Those files came
  out of the code of that version, with invented data; do not edit them. When a release stores
  something in a new way, add a folder written by it.
- All of them run on the desktop JVM, not on Android's OkHttp-backed stack. Anything Android-specific —
  the implicit `Accept-Encoding: gzip`, chunked request bodies — cannot be pinned here, only
  documented. `HTTPSupportTest` says so at the assertions concerned.
- `http/AVRXMLInfoParser` cannot be driven from a JVM test without changing the class: it reads only
  SAX `localName`, which stays empty on a standard non-namespace-aware `SAXParserFactory`. Android's
  Expat-based parser fills it anyway, which is the only reason the scraping path works.
  `core/RenameService` falls back to `qName` for that reason, so its test reads with the desktop
  parser, not with Android's. The XXE hardening of `AVRXMLInfoParser` is Android-specific for the
  same reason: Android's `SAXParserFactoryImpl` rejects `disallow-doctype-decl` with `SAXNotRecognizedException`, so the
  parser disables `external-general-entities` and `external-parameter-entities` instead — those two
  are supported. Verified on a Pixel 8; do not "simplify" it to the usual one-liner.
- A test that reads project files from disk rather than from the classpath — `res/` and `src/` are
  on neither — must be declared as a task input, or Gradle calls the test up to date on exactly the
  change it exists to catch. `ModelConfiguratorTest` reads `res/values/lists.xml` (and lends its
  reader to `ModelSuggestionTest`) and `SettingsKeysTest` reads `res/xml/settings.xml`, hence the
  `tasks.withType(Test).configureEach { inputs.file(...) }` block at the bottom of `app/build.gradle`
  (it covers every test task there is). It also
  resolves its paths against both the module and the root directory, because the working directory
  depends on how the run was started.
- Real device output belongs in `src/test/resources`, not next to the source or read from disk.
  `Series08ParserTest` parses two captured AVR-3808 pages from
  `src/test/resources/de/pskiwi/avrremote/http/` through `getResourceAsStream`; Gradle puts that
  directory on the test classpath and tracks it as a task input by itself, so it needs neither an
  `inputs.file` entry nor the module/root path dance above. Keep such captures byte-exact — one of
  the two has CRLF line endings and both pad their values with spaces, and the tests exist to pin
  what the parsers do with that. `scan/ssdp-search-response.txt` beside them is an AVR-3310's reply
  to an M-SEARCH with exactly one field changed — the half of the UUID that is the device's MAC —
  and its neighbour `ssdp-notify.txt` is *derived* from it rather than captured, because the
  receiver repeats its advertisement only every ~900 s. The test's Javadoc says which is which; keep
  it that way rather than letting the next reader assume both are real.
- `ReceiverSimulator` in the test package `simulator` answers on localhost what a real AVR-3310
  answered, byte for byte and with its delays; `core/SimulatedReceiverTest` runs the app's connection
  and states against it. It is only worth something while it stays independent: it uses no class of
  the app, no model file and no protocol document, and what the recordings in
  `src/test/resources/de/pskiwi/avrremote/simulator/` do not hold it does not answer but reports, and
  the test fails. So never add an answer by hand; record it. Commands are known only in the order they
  were recorded, `startBefore()` jumps there. The recordings are unedited; one for another receiver
  has to be checked for names, addresses and titles before it is committed.
- A second XML parser, a second approach: `http/DeviceDescription` reads five flat fields out of
  the receiver's UPnP `description.xml` with regexes rather than SAX, precisely so it *can* be
  tested here — `http/AVRXMLInfoParser` cannot, for the `localName` reason above. Five fields
  without nesting do not buy enough from a parser to be worth losing that.
- **A static initialiser that touches Android locks the whole class out of JVM tests.** Three
  different behaviours in the stub `android.jar`, and only the third one throws by itself:
  constructors are no-ops (`new Handler()` works), **field reads return null or 0**
  (`Build.PRODUCT` is null), and **method calls throw** `RuntimeException: Method … not mocked`
  (`SystemClock.uptimeMillis()`, `TextUtils.isEmpty`). `testOptions.unitTests.returnDefaultValues`
  is not set here, and turning it on would only paper over the third case.
  So a class dies at load time either when a static initialiser calls an Android method, or when it
  uses a null that a field read handed back. `core/InData` had the second kind: an `EXTENDED_DEBUG`
  field calling `EmulationDetector.isEmulator()`, which then did `Build.PRODUCT.toUpperCase()` — an NPE
  inside `<clinit>`. Every test touching `InData` then died with `ExceptionInInitializerError`,
  including tests of classes that merely *use* it, which makes the cause hard to see (restoring the
  field kills 20 of the 50 tests). It is now read inside `toDebugString()`, where it is used, and
  that is what makes `core/InDataTest` and `core/display/NetDisplayTest` possible at all —
  `NetDisplay.DisplayStatusReader` takes an `InData`. The display classes need no keep-alive trick
  beyond that: the test builds `new NetDisplay(null, null, DisplayType.NETWORK)` — a `Handler` in a
  field initialiser is harmless — and reaches the inner `DisplayStatusReader` directly, because for
  `NETWORK` the constructor touches neither argument. `TunerDisplayTest` reaches `TunerFrequency`
  the same way.
  **Deferring the field only moved the NPE from load time to call time**, and `toDebugString()` is
  called on every line the receiver sends (`Connector.Receiver.run()`). On a JVM that killed the
  `receiver` thread at the first byte — silently, because the default uncaught handler writes to
  stderr and nothing in the test asserts on the thread. `EmulationDetector` therefore compares
  `Build.HARDWARE` null-safely (`"ranchu".equals(…)`); on a device it cannot be null, so nothing
  changes there. Without that guard no test can exercise a receive path at all.
- `core/ThreadHandlerTest` asserts on wall-clock time, as does `Series08ParserTest`'s
  `largeLineStaysFast`. Its threshold sits between "no wait" and the `join(1000)` it replaced
  (measured 1003 ms), so keep that margin if you touch it. It reaches
  `ResilentConnector.ThreadHandler` because that nested class is package-private for exactly this
  reason — the enclosing class wants an `EnableManager`, which posts to a `Handler` (its second
  constructor, for tests, takes an `IGUIExecutor` instead; it is what lets
  `core/AVRStateModelChangeTest` build an `AVRState`). Same trick as
  `ModelConfigurator.createModel(String)`. The load-bearing half of the argument — that a detached
  thread publishes nothing after `stop()` returns — is in `core/ResilentConnectorTest`: it fails
  with the generation checks removed; see [CONNECTION.md](CONNECTION.md) → *The generation counter*.
  That test runs the real loop under Robolectric with the real pauses, so each case takes seconds.
  Its address carries a port, which switches the probing off: `Reachable`, `controlPortBusy` and
  everything Doze does still need a device.
  `core/ConnectorTest` is on the clock as well. It injects its four timings through a
  package-private `Connector` constructor, so the suite spends milliseconds where the app waits
  seconds; its floor is the `Thread.sleep(1000)` in that constructor — one second per test,
  whatever the timings say. The silent connections fail with the watchdog removed, the one hung up at
  once without `checkNotHungUp()`, the reset one without the close after a read error; the others
  are the positive controls and pass either way.

**What the user is promised about a report is kept in `log/Privacy`.** The notices before sending
(`R.string.FeedbackNotice`, `CrashNotice`) say that IP addresses, names the
user has chosen, titles, station names and search terms are not in it. `Logger` replaces addresses in
every line by itself; text it cannot recognise, so **a new log line carrying text from the receiver
or the user has to pass it through `Privacy.text()` or `name()`**, and a receiver command that
carries text belongs in the pattern behind `Privacy.textStart()`; one the app sends itself goes into the log
through `Privacy.command()`. Debug builds replace nothing.
`core/PersonalDataInLogTest` sends invented titles and names through the connector, the displays and
the web page parsers and fails when one shows up in the log. It only sees what it feeds in, so **a new
display, parser or text command needs an entry there**; whatever wants a `Context` (macros, renames,
settings, the NET search, the report header) it does not reach.

**A log a user sent in** (`log/SDLogger` writes it, `log/FeedbackReporter` mails it) has one
header line per entry and carries a `#seq` and a thread name. Sort by `#seq`, never by timestamp
or line order, and split runs on `openend at` first — the reasoning, and how to read a connection
problem out of one, is in [CONNECTION.md](CONNECTION.md) → *Reading a log*.

Lint runs with `abortOnError = false`, so lint *errors* do not fail the build — check
`app/build/reports/lint-results-debug.html` explicitly when it matters.

Release builds are only signed when a keystore is configured; otherwise the build silently produces
an unusable `app-release-unsigned.apk`. Conditions and setup: [RELEASE.md](RELEASE.md).

Debug builds show a greyed-out line with branch, short commit hash and commit time above the status
bar (`R.id.textBuildInfo` in `tabhost.xml`, switched visible in `AVRRemote.onCreate`), fed from
`BuildConfig.BUILD_INFO`. **The `buildInfo` block at the top of `app/build.gradle` explains
itself** in its comments — why `providers.exec` rather
than `ProcessBuilder`, why a detached HEAD falls back to `GITHUB_REF_NAME` instead of `git name-rev`,
why the value is charset-filtered, and why no `git` failure may break the build. Read the comments
there before changing any of it. One thing not said there: the exec spec deliberately takes no
`errorOutput`, because a value source rejects an arbitrary stream and the whole provider then fails
to be created, silently emptying `BUILD_INFO`.

## Architecture

### Two independent transports

Telnet on port 23 is the real control channel (`core/Connector`); HTTP on port 80 scrapes the
receiver's own web UI for what telnet does not expose — input and zone names, quick-select presets,
NET audio search (`http/AVRHTTPClient`, `http/Series08*`, all through `http/HTTPSupport`).

**[CONNECTION.md](CONNECTION.md) is the reference for both**, and worth reading before touching
either: several things in `HTTPSupport` and in the reconnect loop look removable and are not.

### State flow

```
ResilentConnector (daemon thread, reconnect loop)  ->  Connector (socket)
        -> AVRState.received(InData)  ->  ZoneState[zone]  ->  listeners
        -> IGUIExecutor (Handler.post) ->  main thread
```

The reconnect loop behind that first arrow, who tears it down and what Doze does to it:
[CONNECTION.md](CONNECTION.md).

`AVRApplication` is the central object graph: `getAvrState()`, `getConnector()`, `getEnableManager()`,
`getModelConfigurator()`, `getDisplayManager()`, `getRenameService()`, `getMacroManager()` and more.
Activities reach everything through `(AVRApplication) getApplication()`.

`EnableManager` drives view enablement from a small set of `StatusFlag`s, which is why most buttons
are greyed out until a receiver is actually connected — worth knowing when testing without hardware.
The flags and their cascade: [CONNECTION.md](CONNECTION.md).

`IStateFilter` decides which screen currently receives state updates, so background activities do not
fight over the display listener.

`core/display/` parses the receiver's on-screen display into `DisplayLine`s. `NetDisplay`,
`TunerDisplay` and `BDDisplay` are three separate, large parsers for different input types.

The state objects are built once, in `AVRApplication.onCreate()`, and outlive the model: settings,
receiver switch and first-time setup all change it later. A state whose command or values depend on
the model therefore implements `ZoneState.IModelDependent`, and `AVRApplication.reconfigure()` moves
it over through `AVRState.modelUpdated()`. Reading the model only in a constructor keeps sending the
old model's commands until the app restarts; `AVRStateModelChangeTest` compares every model against a
fresh start.

The home screen widget (`widget/`) is a second view on the same connection and state, never a client of
its own. It is drawn by the launcher: no theme attributes, only views and methods that `RemoteViews`
allows, which `WidgetRendererTest` finds out by applying it. There are two entries in the
launcher's list, large and small, and `WidgetSize` holds how each is arranged in which space. How a
tap connects and who hangs up: [CONNECTION.md](CONNECTION.md) → *The home screen widget*. Its music
keys go to the receiver while that plays itself, otherwise they send a media key to the music app of
the device (`MediaKey`): to the app chosen for the widget (`MusicApp`), otherwise to the one Android
picks, as the key beside the input (`NextTitleKey`) always does. Android picks the app that last played
sound on the device itself, so music on a Chromecast does not count.

The zone tabs are built only in `AVRRemote.onCreate`. `checkZones()` recreates the screen when the
number or the names of the zones have changed, on resume and after every `reconfigure()`: leaving the
settings calls that in `onStop`, which comes after the main screen's `onResume`.

The region (`ModelArea`) decides which inputs and whether DAB are offered. The one picked in the
settings wins, then the one the receiver reported (`SalesArea` on the status page, stored per
receiver together with its address), then the country of the phone's locale. Only `SalesArea` 0 and
1 are mapped; 4 and 6 have been seen and are not understood, so they fall through to the phone.

Up to 4 zones and up to 3 receivers are supported; the receiver index threads through
`AVRSettings.getAVRModel(ctx, receiverNr)` and the `receiverSuffix()` preference-key convention.

### Receiver models — reflection registry

`models/` holds **40 hand-written receiver classes**, one per receiver family, each overriding
capability predicates (`hasZones()`, `hasQuick()`, `getSupportedLevels()`, `supportsDAB()`, …). Eight
more files in that directory are infrastructure: `AbstractModel`, `IAVRModel`, `ModelArea`,
`ModelConfigurator`, `ModelSuggestion` and the enums `AudioRestorerMode` and `DynamicEQ*`. All 40 reach `AbstractModel`,
some directly and some through another model class.

Another **98 classes were generated**, one per model file — the AVR-3310 family, the AVR-4520, the
2014, 2015, 2017, 2018 and FY20–FY23 Denon receivers and the Marantz receivers up to 2019. They live
in `models/` like the others and are recognised by their header: a line starting with
`// Originally generated`, followed by a `// sha256` line, the hash of the file as
generated. **Editing them is fine.** A new run replaces a class only while its hash still matches;
once it has been edited, the run leaves it alone and says so. To take a newer generation into an
edited class, merge by hand. A class whose model file has gone is reported, never deleted.

```sh
uv run ./generate_java.py models/*.json --app ../avr-remote          # in avr-remote-specs
uv run ./generate_java.py models/*.json --app ../avr-remote --check  # what would change?
```

The same run sorts the generated models into the receiver block of `@array/modelNames` (the part
between its two comments, in natural order). A model has exactly one class: where a hand-written one
exists, the generated one replaces it.
Up to 1.8.0 the two stood side by side, the generated one as "AVR-3310-G (experimental)" →
`AVR3310G`; `ModelConfigurator.currentListName` moves such a stored name to the one without `-G`.
`GeneratedAVR3310Test` pins the AVR-3310, the only generated model checked on a receiver, so a
generator rule that shifts shows up there. Which document field answers which `IAVRModel` method is in
`APP_MAPPING.md` there.

**When a run adds or changes generated classes** (a new protocol document, a changed rule — the
full procedure is "Adding a document" in avr-remote-specs' CLAUDE.md), the same commit also
updates what this repository counts by hand: the expected number in
`GeneratedModelTest.everyGeneratedModelHasInputsInEveryArea`, the generated-model list and the
Denon count in README, and the class, `modelNames` and `<item>` counts below. New names go into
`ReleasedModelNamesTest` only with the release that ships them (RELEASE.md step 3). A class the
run reports as "edited by hand, left alone" has to have the new generation merged in by hand, or
it keeps the old one.

`ModelConfigurator.update()` resolves the model **by reflection** from the user's preference string:

```
"AVR-3310"  --strip "-"--> "AVR3310"  -->  Class.forName("de.pskiwi.avrremote.models.AVR3310")
```

A trailing remark in parentheses is stripped too (up to 1.8.0 many entries carried
`(experimental)`), and any failure logs via `Logger.error` and falls back to `AVRGeneric` — silent to the user, but visible in the log.

Consequences:
- Adding a receiver needs **two** changes: a class in `models/` *and* an entry in
  `@array/modelNames` in `res/values/lists.xml`. The names must correspond after dash-stripping.
  Both sides currently hold exactly 138 entries (40 hand-written, 98 generated) and resolve 1:1 — if they drift apart, the orphaned
  name falls back to `AVRGeneric` and the user just silently misses features. `ModelConfiguratorTest`
  is what turns that silent drift into a red build, in both directions; it drives the real lookup in
  `ModelConfigurator.createModel(String)`, split out of `update()` because there it sat behind a
  `Context`. Its own `expectedClassName` restates the dash and `(experimental)` stripping on purpose
  — that second copy is what pins the naming convention. (Note `lists.xml` holds 284 `<item>`s
  across 23 arrays; only the 138 in `modelNames` are receivers, `AVR-Generic` included.)
- The stored preference is the whole list entry, remark included, and `ModelConfigurator.update()`
  rewrites it to the list's current spelling on every load (`currentListName`, matched like the
  setup suggestion). That is how the `(experimental)` of 1.8.0 disappears; the
  model list says once, in its title (`ModelListPreference`), that feedback is welcome.
  Renaming or removing a *class* does (the `-G` step in `currentListName` is one):
  `ReleasedModelNamesTest` holds every name ever released and
  fails when one of them would fall back to `AVRGeneric` — RELEASE.md step 3 appends to it.
- The model classes have no static references. Never enable R8/ProGuard shrinking without a
  keep rule for `de.pskiwi.avrremote.models.**`.

## Conventions and constraints

- **No AndroidX, no third-party dependencies.** `app/build.gradle`'s `dependencies {}` block holds two
  lines, `testImplementation` for JUnit and Robolectric — nothing ships in the APK.
  Everything is raw framework API. Keep it that way unless explicitly asked — adding AndroidX
  would pull the whole legacy UI stack into a migration. This is why `log/LogFileProvider` is a
  hand-written `ContentProvider` and not `androidx.core.content.FileProvider`: it exists only to hand
  the zipped log to the mail app as a content URI (`log/SDLogger.getLogURI()` →
  `log/FeedbackReporter.sendMail()`, which must set `FLAG_GRANT_READ_URI_PERMISSION`). There is no
  platform equivalent to fall back to at any API level — `FileProvider` has only ever shipped in the
  support library and AndroidX; the framework has no such class. It serves exactly one file name out
  of `SDLogger.getLogDir()`, read-only. The traversal guard is the `ZIP_NAME` comparison in
  `resolve()`: the file name is a constant and is only *checked* against the URI, never taken from
  it. Do not "harden" that with a canonical-path check — it could not fail.
- The UI is built on deprecated bases: `TabActivity`, `ListActivity`, `ExpandableListActivity`,
  `PreferenceActivity`, `TabHost`/`TabWidget` layouts, and pre-Holo platform themes
  (`Theme.NoTitleBar`, plus `Theme.Light` and `Theme.Dialog` used directly from the manifest).
  They still compile; match the surrounding style rather than modernising piecemeal.
- **The look comes from drawables and `colors.xml`, not from the platform theme.** The gap between two
  buttons is the inset inside the key drawables (`drawable/custom_button.xml`), so layouts must not add margins of their
  own; every state there keeps the same padding, or the text jumps. Icons are vectors tinted with
  `@color/button_text`, which also greys them out when disabled. Red (`accentBright`) is for surfaces
  and icons only; text is white and headings are bold, never tinted. The surfaces are translucent because
  the user can put a picture behind them (`OwnImageDrawable` crops it to the window, at the place chosen in `ImageCropActivity`, does the same for our own pictures, and darkens bright ones, as the
  text on it is always white). A background of our own (`BackgroundTheme`, `drawable/background_*`)
  is clearly darker or clearly lighter than the keys (#2E2E2E), or the flat ones disappear in it. Groups are headed by a band (`layout/section_heading`), as in the
  settings, and a view of our own in a dialog goes through `DialogContent.inset()`.
- **Every screen and dialog shows how to close it**: a full screen has the back arrow (`ScreenTitle`,
  `layout/screen_title`), a dialog that is only a list has an X (`DialogTitle.create()` instead of
  `setTitle()` and `create()`), any other dialog has its buttons. A dialog with a text field ignores
  a tap beside it (`RestorableDialog.create()`), or the typed text would be gone.
- **The keys come in three styles** (`KeyStyle`: flat, 3D, classic), and a style swaps only the surfaces.
  A layout names them as `?attr/keyBackground`, `?attr/roundKeyBackground`,
  `?attr/volumePanelBackground` and `?attr/rockerBackground`, never as a drawable. The power key has a
  red icon and a fine red ring while its zone is on, a light grey icon while it is off and a dark one
  until the receiver has answered (`SwitchImageButtonExtender.showPower`); classic keeps the one red icon of 1.9.0. The status
  bar follows the same idea: a surface slightly darker than the keys, with the state in its dot and hinted at in its edge; classic keeps the coloured gradients. The bar in
  the volume rocker (`?attr/volumeBar`) shows only, hence its darker red, and is absent in classic. `KeyStyle.install()`
  lays the chosen style over the theme of every activity. `KeyStyleActivity` sets the style and
  the background, from the settings and once by itself, for as long as `AVRLookChosen` is not stored; `AVRRemote.onCreate` hands over to it before anything else, so that
  permissions and setup only start once it is answered. After an update the news pages come first and lead
  to it (`NewsActivity.createStartIntent`); neither reports to `ActiveHandler` then, as nothing may connect yet.
- **JDK 17 builds the project, but the source level is Java 11** (`sourceCompatibility`/
  `targetCompatibility VERSION_11`). No records (16), no switch expressions (14), no text blocks (15)
  — Java 11 syntax only.
- **Within Java 11, write modern Java.** The code dates from 2010 and mostly predates it, but new and
  touched code should not imitate that. In particular use **try-with-resources** rather than the
  manual `try { … } finally { x.close(); }` pattern — `http/HTTPSupport` is the reference. The tree
  was converted in August 2026 and the one in the constructor of `core/Connector` — `boolean ok = false`
  ahead of the `try` — is the only manual block left: it is
  not convertible at all, it closes the socket only on the failure path (`if (!ok)`) — on success
  the socket has to outlive the constructor. It covers the whole setup, binding and connect
  included, and that is deliberate: `Network.bindSocket()` forces the file descriptor into
  existence and can then fail, whereas a failed `connect()` cleans up after itself (measured).
  The other reason to keep the manual form is when
  an exception from `close()` must be swallowed deliberately — see
  `HTTPSupportTest.serveOneRequest`, where letting it propagate would fake a test failure.
  This does **not** extend to the UI bases above: those are a migration, not a style choice.
- `minSdk 24`. Anything newer needs a `Build.VERSION.SDK_INT` guard. Lint reports this as `NewApi`,
  but `abortOnError false` means the build still succeeds — it will only fail on the device.
  `compileSdk` and `targetSdk` are both 37, so constants from that platform (for instance
  `Manifest.permission.ACCESS_LOCAL_NETWORK` and `VERSION_CODES.CINNAMON_BUN`) can be named
  directly: the compiler inlines them, nothing is looked up at runtime. That says nothing about
  whether the *feature* exists on the device — `minSdk 24` still means a guard.
- **Anything that opens a socket into the local network goes through `LocalNetwork`.**
  `bind(Socket, …)`, `bind(DatagramSocket)` and `openConnection(URL)` are the only way in —
  `core/Connector`, `http/HTTPSupport`, `scan/AVRTargetTester` and `scan/SSDPDiscovery` all go
  through them. A unicast target is bound **only when it lies in the Wi-Fi's own subnet**: the
  binding names a `Network`, and only Wi-Fi ones are tracked, so binding a target on another
  interface — Ethernet, tethering, a VPN — would pin it to the wrong routing table. SSDP binds
  unconditionally; its target is a multicast group and the binding is what picks the interface.
  A binding the system refuses with `EPERM`, which a non-bypassable VPN does, leaves the socket
  unbound. Without the binding the connection takes the default network, which beside active mobile
  data is not the Wi-Fi, and under Local Network Protection it is refused outright. Never
  `ConnectivityManager.bindProcessToNetwork()`: it applies process-wide. Without a Wi-Fi the socket
  stays unbound, as it always has — what is new is that the reconnect loop asks
  `LocalNetwork.mayConnect(ip)` before spending a round on an address that is in no subnet this
  device is attached to. The question is deliberately about the address and not about the default
  network's transport, because an unbound socket reaches every interface's own subnet; Ethernet and
  tethering leave `boundNetwork` null too. The reasoning is in [CONNECTION.md](CONNECTION.md).
- **The news pages show the real keys and backgrounds** (`NewsActivity`, `PagedScrollView`), not pictures of
  them. When to replace them: [RELEASE.md](RELEASE.md) step 2.
- **The help exists once per language** (`features`, `faq` and `moved` in `assets/`, German with `-de`; the
  string resources `Help…File` pick the file), and so do the release notes (`whatsnew`, `WhatsNewFile`). The help puts the names of keys and menu items in
  `<b>`, and `HelpPagesTest` fails when one no longer exists in the app. It does not notice an item that
  only moved, so change the paths there along with the menu or the settings. `moved` lists what changed since 1.9.0.
- **Lists that are stored and shown are two arrays**: `regions` holds the stored values and stays
  out of `values-de`, `regionNames` is what the user reads (`SettingsKeysTest` compares the lengths).
  The values of an option (`ON`, `LOW`) are translated on display by `menu/OptionText`; what is missing
  in `optionValues` is treated as a name and shown as it is. Feature names (Dynamic EQ, Audio Restorer,
  Source Direct, Quick Select) stay English in German.
- Indentation is tabs. Comments are a mix of German and English.
- `R` fields are not final (the AGP default), so `switch`/`case R.id.*` does not compile. Compare with
  `if`/`else`, as `menu/OptionsMenu.java` does.

### When adding an Activity

Five things are easy to forget; the first three are required at `targetSdk 37`, the last two by
Google Play's "Adaptive ready" tier (April 2027, see [TODO.md](TODO.md)):

1. `android:exported` in the manifest. For a component **with** an intent filter, omitting it is a
   build error; without a filter it is optional but set explicitly here for consistency.
2. `EdgeToEdge.apply(this)` right after `setContentView(...)`. Edge-to-edge is enforced with no
   opt-out; without it the content draws under the status and navigation bars, because none of the
   themes have an ActionBar to absorb the insets. Dialog-themed activities (`OptionActivity`) do not
   need it.
3. If the activity requests a runtime permission, gate the request on
   `savedInstanceState == null` — these activities are recreated on every rotation.
   `AVRRemote` and `OnScreenDisplayActivity` are the deliberate exceptions: they also ask on a
   restore after the process died (a revoke in the settings kills it, and recents restores whichever
   of the two was on top), sharing the static per-process flag
   `AVRRemote.permissionsRequestedInProcess`. The comment in `AVRRemote.onCreate` explains why,
   including the one duplicate request this accepts; do not "fix" it back.
4. `android:configChanges="keyboard|keyboardHidden|navigation|touchscreen"`, so that connecting a
   keyboard or mouse does not restart it. `AdaptiveResourcesTest` checks this.
5. A dialog the user opens goes through `RestorableDialog` and the activity's
   `onCreateDialog(int, Bundle)`, never `AlertDialog.Builder.show()`: rotating and unfolding recreate
   the activity, and a plain dialog vanishes with everything typed into it. Its id must differ from
   the one of the dialog it is opened from. Views built in code need an id from `res/values/ids.xml`,
   or Android does not save their content.

The main screen's landscape layout is `layout-w550dp-land`, not `layout-land`: a split-screen window
can be landscape and still too narrow for five columns. `w550dp` outranks `xlarge`, hence
`values-w550dp-xlarge-land`, which gives tablets their dimensions back. Its F1 to F3 stand beside the
other keys, so no `macro_panel` for landscape may have them again.

## What comes next

Local Network Protection is **in force**: `targetSdk` is 37, so without `ACCESS_LOCAL_NETWORK` no
socket reaches the local network — silently, by timeout, with no `SecurityException` to catch. That
is the first section in [TODO.md](TODO.md), which holds what is left of it, and the connection side
is in [CONNECTION.md](CONNECTION.md).
