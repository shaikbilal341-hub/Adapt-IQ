CREATE TABLE experiments (
 id TEXT PRIMARY KEY, name TEXT NOT NULL, description TEXT NOT NULL,
 instructions TEXT NOT NULL, "joinCode" TEXT NOT NULL UNIQUE, category TEXT NOT NULL,
 capacity INTEGER NOT NULL CHECK (capacity > 0), activities JSONB NOT NULL,
 randomized BOOLEAN NOT NULL, practice BOOLEAN NOT NULL,
 "startsAt" TIMESTAMP(3) NOT NULL, "endsAt" TIMESTAMP(3) NOT NULL,
 deadline TIMESTAMP(3) NOT NULL, status TEXT NOT NULL DEFAULT 'Draft'
);
ALTER TABLE sessions ADD COLUMN "experimentId" TEXT REFERENCES experiments(id);
ALTER TABLE sessions ADD COLUMN "ageYears" INTEGER, ADD COLUMN gender TEXT, ADD COLUMN "participantCategory" TEXT;
