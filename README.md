# AdaptIQ 1.5.1 · participant pilot

The signed participant pilot uses `https://tricky-riveter-spinout.ngrok-free.dev/`. Install it as an update over the 1.5 pilot. New participants can proceed directly from demographics and consent to **Show activities**. The app recognizes the two previously distributed Cloudflare tunnel addresses for this study. Existing session uploads require proof from the same study database before switching. Other explicitly configured study servers keep their settings.

For this pilot, run the original Docker deployment and keep `ngrok http http://127.0.0.1:4000 --inspect=false` running on the host. The readiness path is `/health/ready`. To reproduce this participant build with the pilot signing configuration, pass `-PisolatedPilot=true -PprodBackendUrl=https://tricky-riveter-spinout.ngrok-free.dev/` to `:app:assembleRelease`.

See [the new driving controls and runner cue timing](PILOT-1.5.md) and [the standard catalog setup](PILOT-1.3.md). The admin app remains at version 1.2. The verification report under docs describes the 1.1 baseline.

This source tree builds the participant app, researcher console and Express API. The intended use is a supervised data-collection pilot. The API and PostgreSQL were exercised with synthetic data. See [verification and open gates](docs/VERIFICATION.md) before collecting data. Historical STEP_* documents describe earlier revisions.

## Windows deployment

Use Docker Desktop with Linux containers, PowerShell 7, cloudflared and a current Android Studio installation with Android SDK 35. The wrapper uses Gradle 9.6 and the daemon requests Java 25. Run commands from the extracted source root. The repo root must remain the same across restarts so Compose resolves the same named volume. If upgrading an existing installation, use the original Compose project name, database credentials and volume. Back it up first. Applying migrations to a copy is the safest upgrade rehearsal.

### First start

For a **new database**, run the first command once. It creates a private root .env with separate random credentials, refusing to overwrite an existing file. Back it up privately. Existing installations should supply their existing settings.

```powershell
.\deployment\Initialize-Environment.ps1
docker compose -f docker-compose.prod.yml config --quiet
.\deployment\Start-Backend.ps1
.\deployment\Manage-Backend.ps1 Health
```

Wait for the readiness response to report ready and connected. On first boot the backend applies the migrations before listening. Inspect startup using `docker compose -f docker-compose.prod.yml logs --tail 60 backend`. Production Compose exposes only the API at 127.0.0.1 port 4000. PostgreSQL uses a Docker volume and has no host port. The development compose file is for disposable localhost testing.

```powershell
.\deployment\Manage-Backend.ps1 CreateAdmin -Email researcher@example.org -Role SUPER_ADMIN
.\deployment\Start-Tunnel.ps1
```

Replace the example email. Provisioning the same email again resets that account's password and role. Use an ordinary RESEARCHER account for routine work. Run the tunnel in a separate window. Keep Docker, the PC, internet connection and tunnel running. Copy its current public HTTPS origin. Check `/health/ready` on the phone. Anyone who knows the temporary URL can reach the login screen and public enrollment endpoints.

### Trying the included builds

Install only the participant package on the test participant phone. Keep the admin package on the researcher's device. Both release-configuration APKs in the delivery are **test-signed** and start with a deliberately inactive address. Choose Server settings on the participant details screen, paste the HTTPS origin, save it and check the connection. Enter the same address on admin login before signing in. Use synthetic accounts only. Debug variants permit HTTP and are for local development.

If a tunnel rotates, sign out and enter the new verified origin in Admin. In participant settings save the new address and retry uploads. Existing transfers use the original endpoint until the new host supplies a matching challenge response. The reverse proxy must preserve the public Host header. Inspect unresolved transfers before resetting a device. Expired credentials need researcher assistance. An upload confirmation is separate from finishing a task.

### Private release signing

The old repository signing key and its passwords were public. Retire it, rotate reused passwords and remove prior binaries from distribution. Historical clones may retain the material. Before replacing an installation signed by a different key, verify uploads and back up local recordings. Android may require a separate install or removal of the old build, which can erase app data.

Create a private signing key outside the checkout. Back it up securely. With a JDK on PATH, PowerShell 7 and the live tunnel running, use a new path and replace the example URL below. The PKCS12 example uses one password.

```powershell
$env:RELEASE_KEYSTORE_PATH = Join-Path $env:USERPROFILE 'AdaptIQ-private.p12'
$env:RELEASE_KEY_ALIAS = 'research'
keytool -genkeypair -storetype PKCS12 -keystore $env:RELEASE_KEYSTORE_PATH -alias research -keyalg RSA -keysize 3072 -validity 10000
$env:RELEASE_KEYSTORE_PASSWORD = Read-Host 'Keystore password' -MaskInput
$env:RELEASE_KEY_PASSWORD = $env:RELEASE_KEYSTORE_PASSWORD
try {
    .\deployment\Build-Apks.ps1 -ServerUrl 'https://replace-with-current-origin.example/' -App Both
} finally {
    Remove-Item Env:RELEASE_KEY_PASSWORD, Env:RELEASE_KEYSTORE_PASSWORD
}
```

Build outputs are app/build/outputs/apk/release/app-release.apk and admin/build/outputs/apk/release/admin-release.apk. Verify signing certificates with Android Build Tools apksigner. Keep the same private signing identity for updates.

### Standard activities

On the server PC, run deployment/Enable-Standard-Activities.cmd once. On the phone, enter age, select a gender option and give consent. Tap Show activities, open any task, then tap Start. The under-18 catalog requires separate setup with the approved study reference. See PILOT-1.3.md.

### Optional private study

1. In Admin, open Manage experiments, New experiment. Set the window and deadline using ISO UTC text such as 2027-01-15T12:00:00Z. Select activities, timing, trial count, practice and order. Save the draft, review, publish and share its join code and server origin privately.
2. For a private study, open Server settings on the participant details screen and expand Researcher setup for a private study. Enter the invitation, return to details, supply age and consent, review the protocol and confirm enrollment. The server allocates the participant ID and freezes the assigned protocol. Under-18 participation requires genuine institutional authorization, guardian permission and assent. The software stores declarations and a reference. The researcher must verify them independently.
3. Allow notifications. Complete each activity in order. WorkManager retries pending sealed files after connectivity returns. Check the resulting sample counts and CSV under Preview and export datasets. Use another study with this ID only for the same returning participant. Use Switch participant for a different person.
4. Restrict CSV access, record retention dates and process withdrawal requests. Server deletion requires prior withdrawal and a super admin. Manage device copies, shared exports and backups separately.

### Routine operations and recovery

```powershell
.\deployment\Manage-Backend.ps1 Database
.\deployment\Manage-Backend.ps1 Migrate
.\deployment\Manage-Backend.ps1 Restart
.\deployment\Backup-Database.ps1 -Destination .\study-backup.dump
.\deployment\Restore-Database.ps1 -Backup .\study-backup.dump -NewDatabase restored_review
.\deployment\Manage-Backend.ps1 Stop
```

Run backup while PostgreSQL is healthy. Restore to an unused name. Compare participant, session, action_events, sensor_samples and upload_batches counts with the source using psql. Test the restored copy before switching POSTGRES_DB and recreating the backend. Preserve the previous database and settings for rollback. Keep the original volume. Stop the tunnel with Ctrl+C.

## Development

Open this directory in Android Studio. See [API and dataset contract](docs/API-DATA.md) and [audit and test procedures](docs/VERIFICATION.md).
