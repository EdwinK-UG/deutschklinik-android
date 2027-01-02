# Liv · A1 visual practice on Android

## Build and disable

Use the project JDK and Android SDK 37 with build tools 37.0.0. Run from this checkout.

```sh
./gradlew :core:test
./gradlew -PlivVisualPractice=true :app:assembleDebug
```

Open an authorized A1 grammar chapter, above the exercises. Rebuild without the Gradle property to switch the feature off. This is local extra practice. It does not require the voice service.

## Review map

- `app/src/main/assets/liv-topics.json` matches the web catalog. Use internal chapter IDs, never the position of a chapter in the course.
- `core/src/main/kotlin/com/deutschklinik/core/grammar/LivVisualPractice.kt` validates the bundled JSON, handles first answers and controls the follow-up rounds. `core/src/test/kotlin/com/deutschklinik/core/LivVisualPracticeTest.kt` exercises the real grader and all first-round patterns.
- In `app/src/main/java/com/deutschklinik/app/feature/grammar/`, read `GrammarStore.kt`, `ChapterScreen.kt`, `Exercises.kt` and `LivVisualCard.kt`. The chapter owns the immutable practice state across rotation and list recycling. An eligible result can move the card beside the graded exercise. The original grade writer is unchanged.
- Signed-in learners can choose to save only a due date for a topic under their local account directory. It becomes available after 48 hours. Completion, cancellation and account changes remove it. Expired dates are discarded when read after a week. No background notifications or server sync.

## Test before release

Use the cases below and check rotation, process death, switching accounts, large fonts, TalkBack, reduced motion and offline use after loading a lesson. Compare course scores and writes with the flag on and off. Check both the ordinary chapter and paged exercises. Verify the catalog is bundled and a missing or malformed file leaves the existing chapter usable.

The JVM suite and a separate Compose compilation of the card against desktop libraries passed. Full app compilation needs a recognized Android SDK platform 37.0 and accepted SDK licenses. The isolated compilation used stand-ins for host app types. It cannot establish that the Android app compiles, renders or passes accessibility checks.

## Shared scenarios

Topic 3 asks about a book, apples, balls and a bottle. Start each case in a fresh session. Use 0 for the first answer and 1 for the second.

| Choices | Expected outcome |
|---|---|
| 0110 | Four correct, ordinary review |
| 1010 | One miss per direction, ordinary review |
| 0010 | Only one plural miss, ordinary review |
| 0000 | Offer one cup followed by two |
| 1111 | Offer two cups followed by one |
| 1001 | Offer a neutral comparison |

For each offer, check dismissal, replay and removal of the illustration before the follow-up. Use **Show an example** for help without a diagnosis. Later questions must be different from immediate questions. Test an eligible single-gap exercise with the same expected answer on two different prompts. A duplicate check, a blank, a reveal, another wrong word outside the contrast or a hinted fill must not count as a new miss. Each topic handles a single contrast. No model calls, image API, microphone interaction or new grading endpoint is used.

The shared catalog contains 30 A1 topics with 8 prompts each. Prompt positions 0–3 are diagnostics, 4–5 test immediate transfer and 6–7 test later recall. Expected choice indices are 0,1,1,0,0,1,0,1. All clients vary the order of the follow-up pair. Compare this catalog with the other clients before shipping changes. The new content and translations still need a German teacher's review.
