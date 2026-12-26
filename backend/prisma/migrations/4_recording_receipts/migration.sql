ALTER TABLE "upload_batches" ADD COLUMN "payload_hash" TEXT;
ALTER TABLE "sensor_samples" ALTER COLUMN "acc_x" DROP NOT NULL;
ALTER TABLE "sensor_samples" ALTER COLUMN "acc_y" DROP NOT NULL;
ALTER TABLE "sensor_samples" ALTER COLUMN "acc_z" DROP NOT NULL;
ALTER TABLE "sensor_samples" ALTER COLUMN "gyro_x" DROP NOT NULL;
ALTER TABLE "sensor_samples" ALTER COLUMN "gyro_y" DROP NOT NULL;
ALTER TABLE "sensor_samples" ALTER COLUMN "gyro_z" DROP NOT NULL;
ALTER TABLE "sensor_samples" ALTER COLUMN "proximity" DROP NOT NULL;
ALTER TABLE "sensor_samples" ALTER COLUMN "acc_magnitude" DROP NOT NULL;
ALTER TABLE "sensor_samples" ALTER COLUMN "gyro_magnitude" DROP NOT NULL;
CREATE TABLE "refresh_credentials" (
  "digest" TEXT PRIMARY KEY, "subject" TEXT NOT NULL, "participant_id" TEXT,
  "role" TEXT NOT NULL, "expires_at" TIMESTAMP(3) NOT NULL
);
CREATE INDEX "refresh_credentials_expires_at_idx" ON "refresh_credentials"("expires_at");
ALTER TABLE "action_events" ADD COLUMN "protocol_trial" INTEGER, ADD COLUMN "difficulty" TEXT, ADD COLUMN "game_version" TEXT;
ALTER TABLE "sensor_samples" ADD COLUMN "protocol_trial" INTEGER, ADD COLUMN "difficulty" TEXT, ADD COLUMN "game_version" TEXT;
