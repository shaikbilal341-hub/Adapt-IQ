import { z } from 'zod';

const integer64 = z.union([z.number().int().safe(),z.string().regex(/^-?[0-9]{1,19}$/)])
    .pipe(z.coerce.bigint().min(-9223372036854775808n).max(9223372036854775807n));

export const sessionRegisterSchema = z.object({
    sessionId: z.string().min(1),
    testId: z.string().min(1),
    startTime: z.string().datetime(),
    orientation: z.string().default('portrait'),
    deviceModel: z.string().optional(),
    availableSensors: z.string().optional()
});

export const sessionFinalizeSchema = z.object({
    endTime: z.string().datetime(),
    eventCount: z.number().int().nonnegative().optional(),
    sensorCount: z.number().int().nonnegative().optional()
});

export const actionEventSchema = z.object({
    protocolTrial: z.number().int().positive().optional(),
    difficulty: z.string().max(80).optional(),
    gameVersion: z.string().max(80).optional(),
    eventId: integer64,
    timestamp: integer64,
    elapsedMs: integer64,
    activity: z.string().min(1),
    orientation: z.string().default('portrait'),
    expectedAction: z.string(),
    detectedAction: z.string(),
    result: z.string(),
    attemptId: z.number().int().default(1),
    durationMs: integer64.default(0),
    touchInfo: z.string().optional().default('')
});

export const sensorSampleSchema = z.object({
    protocolTrial: z.number().int().positive().optional(),
    difficulty: z.string().max(80).optional(),
    gameVersion: z.string().max(80).optional(),
    timestamp: integer64,
    elapsedMs: integer64,
    activity: z.string().min(1),
    accX: z.number().nullish().transform(value => value ?? null),
    accY: z.number().nullish().transform(value => value ?? null),
    accZ: z.number().nullish().transform(value => value ?? null),
    gyroX: z.number().nullish().transform(value => value ?? null),
    gyroY: z.number().nullish().transform(value => value ?? null),
    gyroZ: z.number().nullish().transform(value => value ?? null),
    proximity: z.number().nullish().transform(value => value ?? null),
    accMagnitude: z.number().nullish().transform(value => value ?? null),
    gyroMagnitude: z.number().nullish().transform(value => value ?? null)
});

export const sessionUploadSchema = z.object({
    batchIndex: z.number().int().nonnegative(),
    events: z.array(actionEventSchema).max(500).optional().default([]),
    sensorSamples: z.array(sensorSampleSchema).max(1000).optional().default([])
});
