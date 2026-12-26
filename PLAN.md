> **Plan approved by the owner on 23 December 2026.** Two parts are out of date; `HANDOFF.md` has the current facts:
> the films (the plan counts 10; since 26 December the site has 124) and the libraries (Room and DataStore were dropped on
> purpose, Compose BOM is 2026.09.00). The "mockups" it mentions are not in this folder; stages 1–4 show the approved look.

# Deutschklinik for Android: the plan

## Context

Learners have the website and an iPhone app. Android was briefed in November and never started. This builds a native Android app with the same content, exercises, grading, films and accounts as https://deutschklinik.com, for a wide range of phones. The live website is the specification; the iPhone app (`/Users/edwin/Documents/Deutschklinik_ios`) is the blueprint. `/Users/edwin/woerterbuch` stays read-only.

**Your decisions so far:** Android Lite is the emulator we use; one row of five buttons at the bottom; founder area included; a borrowed phone for real-device checks later.

## What approving this plan allows

1. **These downloads** (nothing else is installed; no Android Studio, no Homebrew):

| Tool | From | Download |
|---|---|---|
| Java 21 (Temurin 21.0.13.1), into `~/Library/Java/JavaVirtualMachines` | github.com/adoptium | 200 MB |
| Android command-line tools 24.0 | dl.google.com | 149 MB |
| Android platform 37.0 | dl.google.com | 67 MB |
| Build tools 37.0.0 | dl.google.com | 82 MB |
| Gradle 9.6.0 | services.gradle.org | 141 MB |
| Test system Android 7.0 | dl.google.com | 306 MB |
| Test system Android 11 | dl.google.com | 548 MB |
| Test system Android 17 (37.2) | dl.google.com | 1,079 MB |
| App libraries, fetched by Gradle | Google Maven, Maven Central, Gradle plugin portal | about 1–2 GB (estimate) |

2. **Accepting Google's Android SDK licence** for those packages.

**Android Lite stays yours and stays running.** I install and test the app on it, and never change, delete or close it on my own. This Mac's 8 GB of memory can't run a second emulator beside it, so before each short check on another Android version I ask you whether I may close it, and start it again afterwards.

**Disk:** 18 GB is free. I expect to use 7–9 GB at the peak (estimate). The three test systems are downloaded only when their check comes, one at a time, and removed after use. I stop and ask if free space falls below 6 GB.

## 1. What goes in

Counted today from the code at `origin/main` (`003b88a`) and the live server.

| Area | Content |
|---|---|
| Dictionary | 37,739 entries, 50 topics, English for every meaning and example, German audio, pictures, word map, word of the day, AI entries for missing words; works offline |
| Grammar | 199 chapters (A1 30, A2 20, B1 35, B2 66, C1 48) with 1,496 exercises; 13 reference lists with 190 exercises; explanations in English, French or Swahili for A1–B1 |
| Vocabulary | 52 topics (A1 16, A2 13, B1 10, C1 13) with 825 exercises; B2 shows "coming soon", as on the site |
| Films | 10: chapters 5 and 17 (German, English, French, Swahili); 87, 89, 90, 91, 97, 99, 439 and 482 (German, English), each with its practice |
| Other scenes | "Watch the video" for A1 chapters, the saw workshop with 2D Liv (chapter 57), Speak with Liv (chapter 5, access code) |
| Study | Word lists, flashcards with spaced repetition, progress page, "Weitermachen" shared with site and iPhone |
| Games | Memory, Article sprint, Quick quiz, Grammar challenge, own quizzes, live quiz (host, join by PIN, teams) |
| Accounts | Sign-up for learner, teacher and school; sign-in, reset, email confirmation, settings, account deletion |
| Schools | Live classes, school pages with their own branding, courses, assignments, classes, invitations, course mail, teacher dashboard |
| Founder | Statistics, accounts, site invitations, speaking codes |
| Other | Privacy page, light and dark, English and German menus, links for invitations and quiz PINs |

**Left out:**
- the 3D scenes (chapter 57 in 3D, the magic wand in chapter 94): the brief excludes 3D;
- *Im Dorf* (chapter 1): it is being removed from the site;
- films 86 and 88: not live yet; they appear by themselves once released;
- website-only parts: search-engine pages, browser install and cache features.

## 2. Android versions

**Minimum: Android 7.0 (API 24)** instead of the brief's 8.0. The current Compose, navigation and image libraries need exactly API 24; Rive needs 21, Media3 and the JavaScript engine 23. This covers **99.4 %** of active Android devices (Google, 1 October 2026) against 99.0 % for Android 8.0. Android 7.0 lacks the certificate authority the site uses, so the app carries that public certificate itself.
**Built for** Android 17 (API 37). Google Play currently asks for at least API 36.
**Fallback:** if Rive or Compose proves unreliable on Android 7 in stage 1, the minimum becomes 8.0, and I tell you.

**Android Lite (Android 14) is the main device: all daily work and every stage.** The others are short checks, to prove the app also runs on older and newer phones.

| Test device | Screen | When |
|---|---|---|
| **Android Lite**, Android 14 | phone, 360 × 640 dp | always, every stage |
| Android 7.0, oldest | small phone, 320 × 533 dp | stages 1, 4, 7 and the end |
| Android 11, older middle | tablet, 800 × 1280 dp | stage 7 and the end |
| Android 17, newest | large phone, 411 × 914 dp, and tablet | stages 1, 7 and the end |
| Borrowed phone | whatever it is | after stage 7 and at the end |

Only the borrowed phone can show real film speed, microphone quality and 32-bit behaviour (the app includes 32-bit code; this Mac cannot run it). If no phone turns up, `REVIEW.md` lists these as not verified.

## 3. Design

The mockups are in the conversation above: home, word, chapter with film, exercise, games in dark mode, and the bottom bar.

- **Look:** the site's exact colours (`index.html:31-50`), Fraunces, Inter and Newsreader, the approved logo from `assets/brand/`, the site's own drawings. Material supplies behaviour only (touch, keyboard, accessibility), not looks.
- **Phone navigation, signed in:** Home, Words, Vocabulary, Grammar, Games. *Words* holds Search, Topics, Lists and Cards. Signed out: Home, Search, Games, as on the site.
- **Account, settings, school and founder pages** open from the account button at the top.
- **Tablets and wide screens (600 dp and up):** the buttons move into the header, as on the site; films put the practice beside the picture.
- **Every screen:** text up to 200 %, TalkBack labels, 48 dp touch targets, Android's back gesture, reduced motion.

## 4. How it is built

New git repository `/Users/edwin/deutschklinik-android`, no remote. App id `com.deutschklinik.app` (changeable until a Play release).
Kotlin 2.5.0, Android Gradle plugin 9.5.3, Compose BOM 2026.12.00, Navigation, Room, DataStore, WorkManager, OkHttp, kotlinx.serialization, Coil, Media3 1.11.2, `rive-android` 11.17.2, `quickjs-kt` 1.1.4, AndroidSVG.

- **`core/`**: plain Kotlin without Android: grading, answer normalisation, sync merging, spaced repetition, quiz scoring, scene timing and parsing. Its tests run in seconds without an emulator.
- **`app/`**: screens and services, one package per area, mirroring `Deutschklinik/Features/*` in the iOS project.

| Part | Approach | Port from |
|---|---|---|
| Lessons | The site's own `grammatik.js` and the server's lessons run in QuickJS as a data interpreter, with no access to the device; the result becomes Kotlin data drawn natively | `GrammarJSEngine.swift`, `grammatik/grammatik.js` |
| New chapters and films | Chapter list, film table (`WERKSTATT`) and data versions are read from the live site at run time, so most need no app update. The film list never comes from the server's audio route alone: that still returns a withdrawn B2 film | `SiteDataVersions.swift` |
| Films | One player for scene format v1: every step, board item and practice kind, the baked pictures from `assets/scene/`, Rive characters. No code per film; unknown steps are skipped and logged | `docs/scene-format.md`, `tools/bake-scene-assets.player.js`, `SceneV1Engine.swift`, `grammatik/buehne/*.js` |
| Progress sync | Every attempt gets a UUID and is stored on the phone first, then sent; revision, base copy and unsent changes survive a restart; one upload at a time; each account's data kept apart | `js/study-sync.js`, `index.html:1754-1823`, `grammatik.js` results sync |
| Sign-in | Supabase REST, tokens encrypted with an Android Keystore key, email links with PKCE only (`deutschklinik://auth-callback?code=…`) | `AccountStore.swift`, `SERVER-CHANGES.md` §1b |
| Server calls | Header `X-Deutschklinik-Client: android/<version>`, never an `Origin`. Checked today: the film route accepts it | `worker/src/index.js:65` |
| Open or locked content | Taken from the server's answer, never hard-coded | `SERVER-CHANGES.md` §3 |

**The 32 findings in the iOS `REVIEW.md` become a checklist.** Each one that applies gets a test before its feature is written, above all the eight on data loss and the grading ones (class pass mark, `cases` scoring, results beyond 1,000 rows).

## 5. Stages

Each stage ends with a commit, an APK for you, screenshots from Android Lite, and a side-by-side comparison with the website in `review/`.

1. **Setup and the risky parts first.** Tools, project, theme, header, navigation. Trial on Android Lite, then a short check on Android 7.0 and 17: one lesson through QuickJS, a film act with several Rive characters at once. *First APK.*
2. **Dictionary**, including offline, English, audio, pictures, topics and word map.
3. **Accounts**, settings, email confirmation, deletion, study-data sync.
4. **Grammar**: all explanation blocks, all exercise types, grading, results, progress, languages, Weitermachen.
5. **Lists, flashcards, vocabulary.**
6. **Games and live quiz.**
7. **Films and scenes**: the ten films with practice, "Watch the video", the saw workshop, scene feedback.
8. **Schools and teachers.**
9. **Speak with Liv.**
10. **Founder area.**
11. **Release preparation**: start-up time, app size, release build signed only with a local test key, draft store text and data-safety answers. Nothing goes to Google.

**Time:** the writing is roughly two hours of my working time across all stages, judging by the iPhone app's size (67,000 lines with tests). Builds, emulator runs and reviews come on top; I can only estimate those after the first build.

## 6. Testing and review

**After every stage**
- `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug`, then UI tests on Android Lite.
- Ported tests, with invented examples: `grader-apostrophe`, `grammar-native`, `results-sync`, `account-sync`, `game-messages`, `scene-format`, `learner-place`, `lesson-help`, and the app-relevant flows of `site.test.cjs`.
- **Grading parity:** the same invented answers go through the website's own grader (Node) and the Kotlin grader; the verdicts must be identical. A second run covers live lessons in memory and stores only pass counts.
- **Films:** frames at fixed moments compared with the website for all ten films, at phone and tablet size, checking that nothing is cut off at the edges.
- Automatic search for WebView, `Origin`, keys and lesson text in the repository.

**At the end:** a separate Opus reviewer that wrote none of the code checks the app against the website and the brief: grading, sync without data loss (offline, killed app, two devices, account switch), films, offline use, security, accessibility, and each Android version. Findings go into `REVIEW.md`; I fix them and test again. Anything not verified is listed as such.

**On the live server:** reading only. Teacher, school, founder and message functions are tested against simulated answers, never real people.

**Machine:** one heavy job at a time, Gradle limited to 2 GB, long runs in the background, only emulators and processes I started are stopped, unless you agree.

## 7. What I need from you later

- **Before the stage 3 sign-in test:** a learner test account that you create, and you type its password into Android Lite yourself. The rest of stage 3 does not wait for it.
- **Stage 9:** a speaking access code for that account. Each spoken answer costs you about 2 US cents.
- **After stage 7 and at the end:** the borrowed phone. I'll have a short checklist ready.

## Done

Every screen above works like the website, checked side by side; the app runs on Android 7, 11, 14 and 17; grading and sync tests pass; review findings are fixed; you have an APK; `README.md` explains building and installing; `SERVER-CHANGES.md` lists anything the server still needs.

## Noticed on the website (not changed)

*Im Dorf* in chapter 1 is still offered on the live site, but the server now returns only the withdrawn B2 film's lines for that chapter. It probably plays without its recorded voices. Worth removing the button, or checking it, in a website session.
