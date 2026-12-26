# AdaptIQ 1.2 phone test

Install AdaptIQ-Participant-1.2-Test.apk on a participant phone and AdaptIQ-Admin-1.2-Test.apk on the researcher's phone. The launcher names are AdaptIQ Test 1.2 and AdaptIQ Admin 1.2. Both use separate package IDs and local storage. Keep your existing recordings and installations until you have verified or exported them. Existing sessions on the backend are visible to the same authorized admin account. Use a fresh synthetic participant and an experiment with an available enrollment slot.

Use the existing Docker backend and the current HTTPS tunnel origin. Enter the origin in Admin at sign-in and in the participant welcome screen under Research server settings. Keep the tunnel running.

## First run

1. In Admin create and publish a short adult test experiment. Assign holding, tap precision, slider control, and multi-touch. Use two trials for tap and slider so their transitions are visible. Keep a generous per-trial deadline.
2. Join in Participant. Start the recorded trial. Complete holding. Check that Done appears, leave for Activity list, and confirm holding remains marked Done.
3. Continue to tap precision. Hit the first circle and confirm the next is in a different position. Finish and use Next activity. Release the slider near each target. Perform a pinch or spread and lift both fingers.
4. In a second experiment include the other activities and both games. In drag and drop, try a miss then drop the center of the tile into the outlined box. In tracking, follow the dot for at least one second, then release. For visual search and navigation, try a wrong answer, then the correct one. Test scrolling both directions in the preview and double tap the message.
5. In Admin open a session detail, go back to its list, and go back to the dashboard. Compare the session's exported sensor and interaction rows with the tasks attempted. Completion on the phone and confirmation of upload are separate states.
6. On your phone try the default and enlarged system font. Test portrait and landscape games and check frame pacing during play. Real device FPS, GPU compatibility, and gesture feel must be evaluated on the handset.

## Source and signing

This archive contains the participant, admin and existing backend source. No backend migration is required for these mobile changes. The supplied APKs are release-configuration builds signed with a disposable test certificate. To build isolated pilot packages again use -PisolatedPilot=true with the release tasks. Use your own signing identity, as documented in README.md, for continuing distribution. Existing test phones require the same certificate for in-place updates.

## Verification for this revision

Both release APKs built and passed Android v2 signature verification. The 61 pre-existing participant unit tests passed. Seven additional Robolectric Compose tests on an emulated 320 × 568 dp layout covered six consecutive tap targets, slider release, two-finger spread, navigation, drag into the drop zone, vertical scrolling in both directions, and visual-search retries. A separate test launched the participant activity with a synthetic two-task assignment and verified that the first task was persisted as done before tapping Next, and that the second led to the session-summary button. The layout capture suites generated 38 participant and seven admin previews. These tests do not measure a handset GPU, confirm real sensor capture, or exercise a live transfer from this revision.
