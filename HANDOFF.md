# Hand-over, 26 December 2026

For the next agent. Read this first, then `PLAN.md`, then the brief (`/Users/edwin/woerterbuch/docs/android-app-brief.md`,
24 November; its rules still hold, its film part is old). Where anything disagrees with https://deutschklinik.com, the
live site wins.

## 1. Where it stands

| Stage | State |
|---|---|
| 1 Project, design, navigation, home (visitor) | done, `4ef22e2` |
| 2 Dictionary, offline, English, audio, pictures, word map | done, `9bf5435` |
| 3 Accounts, settings, deletion, study sync | done, `0ffbeb6`; left-overs in section 6 |
| 4 Grammar: 199 chapters, 13 lists, grading, results, languages, Weitermachen | done, `2df6632`. Full unit tests, 5 device tests, lint: passed then |
| 5 Lists, flashcards, vocabulary, learner home & course page + `fixLesson` | done (`09fa464` + `1d532e0`). Unit tests, lint, 11 device tests (`ExercisesTest` + `Stage5Test` + `LessonFixTest`), and side-by-side checks passed; APK in `dist/Deutschklinik-stage5.apk` |
| 7 Films (Phase 3.1 + 3.2: unified Scene v1 player & 5 pilot films) | in progress (`6aff4bb` + Phase 3.2 commit): dynamic film discovery, C1 opening video (`OpeningVideoCard`), hybrid QuickJS Canvas 2D bridge (`5.78 ms/frame`), full Scene Format v1 player (`SceneModels`, `BakedAssets`, `SetRenderer`, `SceneCast`, `SceneAudio`, `ScenePropsAndFx`, `SceneOverlays`, `SceneController`, `FilmStageView`), post-film practice, archived films box, and all 5 pilot films (`97` DE+EN, `94` shared B2 + `detailbilder.js`, `401` C1 opening + Part 2, `1` A1 `photobooths`, `13` A2 `laundry`) verified side-by-side on phone & 800 dp tablet (`review/stage7-pilot-*.png`, `dist/Deutschklinik-pilots.apk`). All unit tests, lint, and 19/19 device tests pass. **Remaining in Stage 3f** (after owner reviews the 5 pilots): remaining live films fixed-moment checks (note: `film-survey.cjs` showed 35 new B1 films published on 26 Dec), "Watch the video" (`watch.js`), Chapter 57 2D saw workshop, archived films verification, film feedback form + screenshots, and fixing minor ~10px top-head Rive texture crop seen after live portrait->landscape rotation. |
| 6 Games · 8 Schools · 9 Speaking · 10 Founder · 11 Release preparation · final review | not started; their routes show a placeholder (`ComingScreen` in `ui/Screens.kt`) |

`dist/` (not in git) holds the APKs of stages 1, 4, 5, and the 5-pilot film build (`Deutschklinik-pilots.apk`). Never done: Android 7.0, 11 and 17, a real phone, 32-bit, a sign-in
on the real server.

## 2. Build, run, look

- Installed and to be used: Java 21 (`~/Library/Java/JavaVirtualMachines/temurin-21.jdk`), Android SDK
  (`~/Library/Android/sdk`, platform 37.0, build tools 37.0.0), Gradle 9.6.0. Node: `/usr/local/bin/node` (Homebrew's is broken).
- `./build.sh :core:test :app:assembleDebug` prints only errors and the exit code; full log `build/last.log`. About 75 s.
  Everything (`:core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest`) takes 8–9 minutes.
- Emulator: `android_lite` (Android 14, 360 × 640 dp). It belongs to the owner. `tools/dev.sh` expects it as `emulator-5580`;
  set `DK_DEVICE` if the number differs.
- `tools/dev.sh run | shot NAME | link URL | tapt TEXT | swipe … | log PATTERN | uitest [CLASS]`. Pictures go to `build/shots`.
  It sends touches only while our app is in front. Keep that guard: once, before it existed, three swipes landed in another
  app of the owner's.
- `tools/pages.sh` (a page, screen by screen), `tools/site-shot.cjs` (the live site at the same size; its scripts may not
  contain `|`), `tools/side.py` (pictures side by side).
- Test links in debug builds: `deutschklinik://g/5`, `v/201`, `settings`, `theme/dark`, `lang/en`, `debug-frame/800/1`,
  `debug-frame/360/2` (200 % text), `debug-frame/off`, `debug-offline/on`, `debug-server/on` (kills the app; start it again),
  `debug-sign-in/lena`.
- **Stand-in server** for everything signed in: `/usr/local/bin/node tools/fake-server.cjs`, then
  `adb -s emulator-5580 reverse tcp:9777 tcp:9777` and `debug-server/on`. Invented people: `lena` and `ben` (learners), `tom`
  (teacher), `schule` (school), `chef` (founder). Schools and games still need their parts: `tools/fake-schools.cjs`,
  `tools/fake-games.cjs`. The app on Android Lite may still be switched to it: `debug-server/off` before looking at live data.

## 3. How the app is made

- `core/`: plain Kotlin (grading, results, sync, cards, dictionary). `app/`: screens and services by area.
- `AppGraph` holds all stores (`LocalGraph.current`). Stores are plain classes with Compose state, changed on the main thread.
  Data lies in small files written atomically (`data/Files.kt`), not in a database.
- **Lessons:** the site's own scripts are fetched at run time (`net/SiteVersions.kt`) and run in QuickJS with no access to the
  device (`feature/grammar/LessonEngine.kt`, `assets/js/lesson-env.js`, `lesson-bridge.js`); the result becomes Kotlin data.
  Checked today: the hook still works with the site's `grammatik.js` of 26 December.
- Grading is a Kotlin port, proved by tables the website's own code writes (`tools/*-parity.cjs`). All three parity scripts now read `origin/main` (`182b5d0`) and pass.
- Traps: Android's `\s` and `\d` differ from JavaScript's (use `JsRegex`/`JsText`); no `java.time` below API 26 (use `Iso`);
  Android 7.0 needs the bundled ISRG certificate; Compose trims the first and last line of a text; `Rive.init(context)` must
  run before the first figure; a chapter's id is not its number (id 5 is "Kapitel 18"; `A1B1_NO`).
- The site's look has a second layer, `js/site-design.js`: read it for every new screen.

## 4. Films: what the site has since 26 December 2026

Run `/usr/local/bin/node tools/film-survey.cjs` for today's state; it reads the site's `origin/main` and the live server.

| Level | Chapters | With a film | Where the web page is |
|---|---|---|---|
| A1 | 30 | 30, English | `grammatik/a1/` with `catalog.js` |
| A2 | 20 | 20, English | `grammatik/a2/` with `catalog.js` |
| B1 | 35 | **none yet** | |
| B2 | 66 | 66: 6 in German and English (87, 89, 90, 91, 97, 99), 60 in English | 55 on the shared page `grammatik/filme/` (`filme.js`), 11 on pages of their own |
| C1 | 48 | 8 (401, 407, 408, 410, 412, 415 English; 439, 482 German and English); **40 not made yet** | pages of their own |

Vocabulary topics: A1 16, A2 13, B1 10, C1 13, **B2 none yet** ("coming soon" on the site).

All 124 were delivered today to a client with our header and no `Origin`. So a chapter without a film must look complete, and
a film that appears later must show up without an app update. Where the list comes from:

- `grammatik.js`: `WERKSTATT` (`hero: true` means a film at the top of the chapter), `englishFilm(c)` (A1 all, A2 numbers 31–50).
- `a1/catalog.js`, `a2/catalog.js` (title, figures, `minW`, `rounds`, `animation`), `filme/filme.js` (places, figures, title).
  They are ES modules: turn `export const` into `const` before QuickJS reads them.
- The page options passed to `playScene` (`roomy`, `art`, `details`, `z0`, `edge`, `corner`, `clothes`, `minW`) stand in each page's `main.js`.
- Never list films from the server's audio route alone: it also returns a withdrawn film (`/film-audio?chapter=1` without
  `edition`).

Voices and scene data: `GET <worker>/film-audio?chapter=<id>`; A1 and A2 add `&edition=a1` or `&edition=a2`. Cue ids:
`<tag>|<line>|<who>`; the scene itself is the JSON in `say` of `<tag>|data|-`. Tags: `a1-k1-en-long`, `a2-k13-en-long`,
`k97-long`, `k97-en-long`; chapter 439 plays `k439b…`. Links to recordings are short-lived: fetch the list again when they expire.

New since the brief, so new for the player:

1. **Opening films** (401, 407, 408, 410, 412, 415, 439): an MP4 with its own section "Zuerst ansehen", its poster, subtitles
   from `k<n>-opening|data|-`, then "Weiter zur Animation". Cue `k<n>-opening|film|-`; the link ends in `.mp3` but it is
   `video/mp4`. Media3 plays it.
2. **Lesson corrections** (127, 156, 166, 167, 176): **done.** `GrammarStore` fetches cue `k<n>-lesson|fix|-` from
   `/film-audio?chapter=<n>` whenever `WERKSTATT[n].fix` is true, caches `<n>-fix.json` atomically for offline use, and
   applies `fixLesson` in QuickJS (`LessonEngine.register` + `lesson-bridge.js`). Verified by `LessonFixTest` and live on
   `android_lite` (`176-fix.json`, `review/stage6-fix-176.png`).
3. **Earlier films** stay under "Archivierte Filme" / "Archived films" on A1 and A2 chapters: 5 and 17 (four languages), the
   A1 "Watch" films, *Im Dorf* (chapter 1; plays without voices, leave it out).
4. **Steps:** `hands`, `clip`, `amb`, `move.path`, `place.y`; board `turn`, `timing`, `visualCues` with `detailbilder.js`,
   own sounds and things. All in `docs/scene-format.md` on `origin/main`.
5. **A film never goes on silently** (`ton.js`), waits for its figures (`figuren.js`), and jumps cleanly between acts.
6. **Feedback:** a film shows the form only if its page passes `feedback` to `playScene` (the shared B2 page and most C1 pages do
   not). A1/A2 send `{ scene: "k5", animation: <from the catalog>, version: "en-long", act, line, position, openedAt … }`;
   screenshots go as multipart (`worker/src/feedback-screenshot.js`). The server refuses scenes it does not know.
7. **Founder page:** an inbox for film feedback (`js/film-feedback-inbox.mjs`, `/scene-feedback/owner`).

**Drawings that exist only as website code** (canvas drawing in JavaScript):

- A1 (`a1/drawing.js`, 2,965 lines) and A2 (`a2/drawing.js`, 1,615 lines): all places and things of these 50 films.
- 20 things and 2 pictures of chapters 86, 88, 151, 165 (names: the survey tool), and the small drawings of 55 B2 films
  (`detailbilder.js`).
- Everything else is ready as pictures: `assets/scene/` (six places, things, pictures) and `assets/film/k<n>/art.json`.

**Implemented and measured on `android_lite`:** `JsCanvasEngine` runs the live website JS drawing modules (`a1/drawing.js`, `a2/drawing.js`, `a2/opa-hands.js`, `buehne/detailbilder.js`, and unbaked `tiere.js`/`bilder.js`/`bewegung.js` fallbacks) in isolated IIFE scopes inside QuickJS against `assets/js/canvas-recorder.js`, replaying command lists onto Android `Canvas` via `CanvasReplay`. Benchmarked on A1 Chapter 1 (`JsCanvasBenchmarkTest`): hybrid mode (baked `dorf` WebPs + QuickJS booths/props) runs at **5.78 ms/frame** (~60 fps). The unified Scene Format v1 player (`SceneModels.kt`, `BakedAssets.kt`, `SetRenderer.kt`, `SceneCast.kt`, `SceneAudio.kt`, `ScenePropsAndFx.kt`, `SceneOverlays.kt`, `SceneController.kt`, `FilmStageView.kt`) drives all film types from live scene JSON with zero per-film hardcoding.

Figures: ten Rive files, `https://deutschklinik.com/tools/liv3d/models/cast/2d/<id>.riv`, artboard `<ID> 3q`, state machine
`Character` (liv, max, mia, finn, opa, anton, lena, huber, berger, adler). A1 draws Mia, and A2 Mia and Finn, from single
pictures (`assets/scene/cast/mia-a1`, `finn-a2`, code `a1/mia.js`). k176 and k415 bring clothes of their own (`.riv`).
`debug/…/lab/LabActivity.kt` shows how a figure is loaded and steered.

The iPhone app stops at 4 December (`5ca903f`): a good blueprint for the player (`Features/Scenes/`), but it has none of the above.

## 5. Stage 5: done

1. Compiled and verified: icon pictures (`LessonPicture`, `picOf`), `CardGrid`, C1 buttons (`WorldButton`, `Underlined`),
   word lists, flashcards (normal dictionary & C1 *Wortwelt* cards), classic topics (201, 202 family tree `data-cap`, 233),
   C1 *Wortwelt* (261), signed-out "Add to list" -> sign-in wish resume, and B2 vocabulary "coming soon".
2. Catalogue-based deep-link routing in `Links.kt` (`GrammarStore.isVocabChapter`) + live course counts (`Levels.kt`).
3. Learner's home (`LearnerHomeScreen.kt`: independent `.kd-hero`, school `.kd-hero.school-hero`, `PlaceCard`, term card,
   4 KPIs with streak counting back from today even when today is missing, assignments, courses, tools) and course page
   (`CourseScreen.kt`, `Route.Course`, phone & 800 dp tablet). Side-by-side screenshots saved in `review/stage5-*.png`.
4. Performance measurement for picture cards on Android Lite remains scheduled for stage 11.

## 6. Left-overs of earlier stages

- "Create this word" (AI entry) only asks to sign in; the request (`POST <worker>/entry?w=`) and picture creation are missing.
- Not looked at: teacher and school sign-up, the email link on the device, account screens in dark, German and 200 % text,
  locked groups in the overview, Home in dark, German and wide, the dictionary at 200 %, TalkBack anywhere.
- The iOS `REVIEW.md` lists 32 mistakes. 1–13 and 26 are covered by code and tests here; 14–25 and 27–32 belong to the stages ahead.

## 7. Small things noticed on the website (not ours to change)

- *Im Dorf* in chapter 1 has no voices on the server. Short glosses show a raw `&amp;`. The grammar cover drawing has black
  slivers. On phones the "open" arrow in the chapter list covers the level badge.
