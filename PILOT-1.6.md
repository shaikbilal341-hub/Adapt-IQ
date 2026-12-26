# AdaptIQ 1.6 participant update

## Install

1. On the Windows laptop that holds the study database, start Docker Desktop and the existing AdaptIQ server. Use a break between sessions for this update. Leave the existing ngrok tunnel running.
2. Extract the server update ZIP to a folder. Double-click **Update-Child-Activities.cmd** inside the extracted folder. It looks for the current deployment in Downloads. If prompted, paste the existing project folder that contains docker-compose.prod.yml. The updater copies the two backend source files, saves the original enrollment controller in deployment/pre-1.6, rebuilds the backend service and previews the age-3 catalog on the laptop. The preview does not enroll anyone. Wait for **Under-5 activities ready**.
3. On the Android phone, open the 1.6 participant APK and tap **Update** over pilot 1.5.1. The APK uses the same study address and signing certificate. New installations use the configured ngrok address. Existing in-progress sessions finish with the list they received at enrollment.
4. For a new standard session, enter the actual age in completed years, choose gender and complete the consent steps. Tap **Show activities**, open an activity, then tap **Start**. Children under 18 use the child study's permission flow. Check that the study covers the ages and revised activities before collecting research data.
5. Close a test session and verify **Upload confirmed** on the phone. On the researcher account, check the session and its exported activity events before distributing the APK.

If the updater says the age-3 preview is unavailable, review the existing child catalog's enrollment window, age range and approval reference in the admin app. Custom invitation-based studies continue to use the list the researcher published.

## Standard activity lists

| Age in completed years | Activities | Number of turns |
| --- | --- | --- |
| 1–2 | Touch one large bubble at a time | 2 taps |
| 3–4 | Pop bubbles, roll a ball toward a hoop with one finger, match a circle or triangle to a sample | 3 taps, 2 slides, 2 matches |
| 5–17 | Existing standard child catalog | As configured |
| 18 and above | Existing standard adult catalog | As configured |

The participant form accepts ages 1–120. The younger activities use pictures and one-finger inputs. The caregiver can point or demonstrate in the air before the recorded attempt. If the child wants to stop or cannot perform the task, choose **Grown-up: skip** and confirm. A skipped task can advance the session. Its status and event result are **skipped**, and the completed-task count counts successes only. Earlier touches in a skipped activity remain available for review.

## Reading the data

The backend stores the assigned list, trial counts and early-play profile in the session snapshot. Early task identifiers are early_bubbles_v1, early_roll_v1 and early_shapes_v1. Each input records the task, trial, outcome, duration and available touch or motion fields. The skip marker uses detectedAction **activity_skipped**, result **skipped** and detail **source=caregiver**. A timeout leaves the task incomplete. Existing activity identifiers continue to describe the older protocols.

A different activity list makes age groups easier to identify even without observing behavior. Exclude task identifiers, the assigned list, number of assigned turns and caregiver markers from age-prediction features. To compare behavior across age groups, evaluate equivalent tasks under matched conditions. Supervised device testing is needed to see whether children in your study understand these particular tasks.
