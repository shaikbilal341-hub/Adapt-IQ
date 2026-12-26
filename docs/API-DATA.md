# API and research data · revision 1.1

All paths below except health are relative to /api/v1. Use HTTPS and JSON. Pass access tokens as Authorization bearer values. Keep refresh tokens out of URLs, logs and exports. Admin sign-in returns token, refreshToken, email and role. Participant enrollment returns token, refreshToken, sessionId, testId and experiment. Server access tokens default to 4 hours for participants and 12 hours for admins. Refresh credentials expire after 30 days. Logout revokes the refresh credential. An issued access token can remain valid until expiry.

| Method and route | Contract |
|---|---|
| GET /health and /health/ready | Process liveness and database readiness on the server root |
| POST /auth/admin/login | email and password. Login throttles after five requests per IP per 15 minutes |
| POST /auth/refresh or /auth/logout | refreshToken. Refresh returns token. Logout returns 204 |
| GET or POST /experiments | List studies or create a draft with a generated id and joinCode |
| PUT /experiments/{id} | Replace draft configuration and increment version |
| POST /experiments/{id}/duplicate | New editable draft and join code |
| POST /experiments/{id}/assignments | Reserve a seat for an eligible existing pseudonymId |
| PATCH /experiments/{id}/status | status is Active, Paused, Completed, Closed or Archived. Draft publishes to Active, paused studies can resume |
| POST /auth/participant/experiment/preview | joinCode and ageYears. Preview evaluates eligibility. The join transaction resolves available capacity |
| POST /auth/participant/session/start | joinCode, ageYears, consentAccepted, consentVersion, guardianConsent, optional gender, deviceModel, androidVersion and devicePseudonym. A previous participant bearer token reuses that identity |
| POST /auth/participant/server-proof | sessionId and random 32-byte hex challenge. HMAC response binds the request host and session to a stored credential digest |
| POST /sessions | Matching sessionId and testId, ISO startTime, orientation, optional availableSensors and deviceModel |
| POST /sessions/{id}/upload | Nonnegative batchIndex, events and sensorSamples. At most 500 events and 1,000 samples. Retries must reproduce the same payload. Response contains index and accepted counts |
| POST /sessions/{id}/finalize | ISO endTime, sensorCount and eventCount. Android supplies both. Mismatches produce 409. Sealed sessions reject new batches |
| GET /sessions or /sessions/{id} | Admin session list or detail. Detail includes up to 100 sample rows for viewing |
| GET /admin/dashboard | Server totals, grouped distributions, recent transfers and data quality |
| GET /admin/participants/{testId} | Participant, consent and recorded session history |
| POST /admin/participants/{testId}/withdraw | Mark withdrawn and remove participant refresh credentials |
| DELETE /admin/participants/{testId} | SUPER_ADMIN only, following withdrawal. Irreversible server erasure |
| GET /admin/datasets/preview or /admin/datasets/export.csv | 20-row preview with hasMore, or CSV streamed from a repeatable-read snapshot in pages of 500 |

Use query keys experiment, participant, session, activity, device, category (ADULT or CHILD), kind (all, sensor or event), from and until. Dates use UTC ISO text with inclusive start and exclusive end. Use the experiment ID for filtering, the join code for enrollment. Use the streaming route for bulk work. Legacy /sessions/admin/export materializes all rows in memory.

### Example draft

```json
{
  "name": "Motion pilot",
  "description": "Supervised dry run",
  "instructions": "Remain seated during both tasks.",
  "category": "ADULT",
  "minAge": 18,
  "maxAge": 70,
  "capacity": 3,
  "randomized": false,
  "practice": true,
  "startsAt": "2027-01-01T00:00:00Z",
  "deadline": "2027-01-29T12:00:00Z",
  "endsAt": "2027-01-31T23:59:59Z",
  "activities": [
    {"activity":"holding_phone","trials":1,"durationSeconds":150},
    {"activity":"portrait_match","trials":1,"durationSeconds":150,"difficulty":"STANDARD"}
  ]
}
```

Replace the dates with the actual window. A study admitting minors needs ethicsApprovalRef. Category is derived from the age in completed years, with 18 as the adult threshold. Each task key occurs once. Use trials for repetition. Duration is 1–3,600 seconds, trials 1–100, and difficulty EASY, STANDARD or HARD. For goal-based tasks a duration can act as a maximum. Timing must be piloted for each task. Order is frozen in assignedProtocol at enrollment. Changing enrollment status cannot recall an already-downloaded offline protocol.

### Data dictionary

The local schema version 2 CSV preserves the initial 25 columns and appends schema version, experiment ID, experiment version, protocol trial, difficulty, game version and orientation. Records have an event sequence within the session. Detected_Action equal to sensor_sample denotes a sample. Trial_ID tracks local attempts. Protocol_Trial tracks the assigned repetition. A stable trial key combines session, activity and protocol trial. Interrupted retries can share that key.

Admin export has a separate normalized schema. Each row is one sensor sample or one event. Keep recordType and rowId together. Join participant, session, experiment and configurationVersion before aggregating. Activity may include a colon followed by the game mode. Use protocolTrial, difficulty and gameVersion when comparing game results. A mixed set of versions requires explicit stratification.

| Columns | Interpretation |
|---|---|
| timestamp, elapsedMs | UTC Unix milliseconds and monotonic elapsed recording milliseconds. Paused segments can have equal adjacent elapsed values |
| accX, accY, accZ, accMagnitude | Accelerometer axes and Euclidean norm in m/s² |
| gyroX, gyroY, gyroZ, gyroMagnitude | Angular velocity axes and norm in rad/s |
| proximity | Sensor-reported distance in cm. Some devices expose near/far states only |
| eventId, attemptId | Event sequence in session and task-specific attempt number |
| expectedAction, detectedAction, result, durationMs, touchInfo | Task response and task-specific timing in milliseconds, with -1 for unavailable latency. Timing semantics vary by activity |
| device, category, ageYears, gender | Model, derived age group, age and optional self-report. These are potentially identifying in combination |
| additionalFields | JSON for payload attributes outside the fixed columns |

NA in local sensor cells becomes SQL NULL and an empty export cell. True zero remains numeric. Check availableSensors in session metadata to distinguish unsupported hardware. Text cells beginning with spreadsheet formula characters are protected by a leading apostrophe. Batches are keyed by session ID and batchIndex with a content hash. Duplicate-time quality warnings require review. A replay with a different batch index can still duplicate sensor samples. Server quality estimates are based on observed spans, excluding invisible phone queues.
