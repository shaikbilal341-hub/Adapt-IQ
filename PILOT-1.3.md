# AdaptIQ participant pilot 1.3

## Update the standard catalog on Windows

Start the same Docker backend you use with AdaptIQ Admin. Extract AdaptIQ-Server-Setup-1.3.zip. Double-click Enable-Standard-Activities.cmd in the extracted folder. The console should display Standard activities, adult, Active, and the enrollment deadline. Existing private studies retain their original settings. Running setup again reads the existing catalog and respects any pause or closure.

The default catalog accepts adults. To also enable the under-18 catalog, confirm the real study approval covers the activities, age range and recruitment window. In PowerShell, open the extracted folder and run the following commands one at a time. The second command uses the reference you entered.

```powershell
$studyApproval = Read-Host 'Actual approval reference for this under-18 study'
.\Enable-Standard-Activities.cmd "$studyApproval"
```

The default enrollment window is one year from setup, with a ceiling of 100,000 participants per catalog. Pause or close a catalog in AdaptIQ Admin when recruitment should stop. Existing deployments use the same database, upload credentials and backend API. No new admin APK is needed.

## Participant phone

1. Install the participant APK as an update to AdaptIQ Test 1.2. Its launcher becomes AdaptIQ Test 1.3.
2. For a fresh installation, open Server settings, enter the current HTTPS tunnel or server address, tap Save and verify server, then Check connection and Back. An updated phone uses its saved server address.
3. Enter age in years, choose a gender option, read the consent text, and select the applicable consent boxes. Under-18 participation requires both participant assent and guardian permission.
4. Tap Show activities. Open any of the 16 standard activities. Read its instructions and tap Start. Use the Tasks and Games filters to find a particular activity.
5. After finishing, tap Next activity or Activity list. A finished activity shows Done. The app reopens on this list if a session is in progress. Session options opens the dashboard with settings, history and transfer status.
6. Finish the full list to queue the session for upload. Check the session summary for Upload confirmed. Individual task completion is saved locally first.

An existing private session keeps its assigned activities and order. On a phone already in a session, return to the list and use Session options → Study settings and connection → Switch participant or Leave this session before starting a different person's session. Leaving an incomplete session interrupts it. Use separate sessions for different people.

## Measurement changes

Tap precision records successful and missed touch attempts, elapsed time, touch position as a fraction of the board, and distance from center in target radii. Misses keep the same target visible. An accessibility activation is labeled separately and has no invented touch coordinate. Reaction trials include elapsed time for early taps, the pre-signal wait in milliseconds, and the number of early taps. Scroll records include path length in display-independent pixels and displacement as a fraction of the task board. Target tracking reports mean distance in target radii as well as pixels. Events are stored with the task and protocol trial. Review real-device exports before recruiting participants.
