# AdaptIQ participant pilot 1.5

## Install and play

1. Open the participant 1.5 APK on the Android phone running the 1.4 pilot and tap **Update**. Android updates the app in place. Keep your existing installation and use its saved server settings. When installing on a new phone, enter the study's current HTTPS address in **Server settings**.
2. From **Your activities**, use **Games** to open **Landscape driving** or **Portrait runner**. Read the controls and start. If practice is enabled for this assignment, try the controls before the recorded trial.
3. In driving, place your left thumb near the center of the wheel pad and slide sideways. Small motions make fine corrections. Lift and touch again to start another stroke. With the other thumb, hold gas or brake. Slide between them to change pedals. Use the lane marker and the projected path to line up a pass. For a red light, slow down and stop in the 12 metres before the line. Hold for half a second until green.
4. In the runner, read the highlighted lane and the action symbol ahead. Swipe left or right to change lanes, up to jump or down to slide. If you change lanes, the warning continues to identify the same obstacle. The painted valley and trail textures ship inside the APK.

This participant update works with the existing 1.3 standard catalog setup and 1.2 admin pilot. See [catalog and upload instructions](PILOT-1.3.md) and [server setup](README.md).

## Collecting and comparing trials

Both motion games write game_version=5 in the official start event. Keep game version, difficulty, trial duration and practice conditions consistent across study groups. Analyze the 1.4 and 1.5 trials separately because control response, cue timing and course spacing changed. Pilot on the phones that will be used for collection.

Driving publishes a control_sample for each 100 ms of active simulation. Its touch information contains thumb (normalized horizontal command), wheel (smoothed display value), lane_x (car position), target_x (desired position), speed_kmh, wheel_held, gas and brake. Center lane is 0, left is −1 and right is +1. A completed wheel stroke adds path_dp, dx_dp and dy_dp to wheel_up and the measured touch duration in milliseconds. Pedal press and release are separate events. Stop outcomes report time from signal_cue to the first brake press after the cue, or −1 when no such press occurred. Continuous control samples are simulated-state snapshots, not raw hardware touch events. Standardize the controls before comparing groups.

Runner hazards enter the course 72 simulated metres ahead. The cue starts about 4.8 seconds before contact on Easy, 4.2 on Standard and 3.6 on Hard. Each official cue_on event includes the obstacle ID, type, lane (0 left, 1 center, 2 right), simulation time and lead in milliseconds. Outcomes retain the obstacle ID. A swipe reaction is measured from the simulated cue; −1 means no qualifying response. An open-lane pass can occur without a swipe. Cue time and game time exclude the pause period. Screen presentation latency varies by phone.

Practice game-control events are excluded from these official game records. For a phone check, complete a trial in each game, finish the assigned session, wait for **Upload confirmed**, and inspect a study export for control_sample and cue_on.
