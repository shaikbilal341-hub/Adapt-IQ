BEGIN;
ALTER TABLE experiments
  ADD COLUMN "minAge" INTEGER NOT NULL DEFAULT 1,
  ADD COLUMN "maxAge" INTEGER NOT NULL DEFAULT 120,
  ADD COLUMN "ethicsApprovalRef" TEXT,
  ADD COLUMN version INTEGER NOT NULL DEFAULT 1,
  ADD CHECK ("minAge" BETWEEN 1 AND "maxAge" AND "maxAge" <= 120);
ALTER TABLE participants ADD COLUMN "withdrawnAt" TIMESTAMP(3);
ALTER TABLE sessions ADD COLUMN "experimentVersion" INTEGER, ADD COLUMN "assignedProtocol" JSONB,
  ADD COLUMN "androidVersion" TEXT, ADD COLUMN "devicePseudonym" TEXT;
CREATE TABLE experiment_assignments (
  "experimentId" TEXT NOT NULL REFERENCES experiments(id) ON DELETE CASCADE ON UPDATE CASCADE,
  "participantId" TEXT NOT NULL REFERENCES participants(id) ON DELETE CASCADE ON UPDATE CASCADE,
  "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY ("experimentId", "participantId")
);
INSERT INTO experiment_assignments ("experimentId", "participantId", "createdAt")
  SELECT "experimentId", participant_id, min(created_at) FROM sessions
  WHERE "experimentId" IS NOT NULL AND participant_id IS NOT NULL GROUP BY "experimentId", participant_id;
-- Legacy sessions have no evidence of a specific consent version or assigned order.
CREATE TABLE consent_records (
  "sessionId" TEXT PRIMARY KEY REFERENCES sessions(id) ON DELETE CASCADE ON UPDATE CASCADE,
  "acceptedAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "consentVersion" TEXT NOT NULL, "guardianConsent" BOOLEAN NOT NULL, "ethicsApprovalRef" TEXT
);
COMMIT;
