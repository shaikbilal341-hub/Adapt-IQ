import { randomInt } from 'crypto';
import { Experiment, Prisma } from '@prisma/client';
import { z } from 'zod';

const activity = z.enum(['holding_phone', 'tap_precision', 'reaction_time', 'typing', 'gestures',
    'scrolling', 'drag_drop', 'target_tracking', 'slider_control', 'visual_search', 'navigation',
    'multi_touch', 'portrait_runner', 'portrait_match', 'landscape_driving', 'mixed_interaction']);

export const configuration = z.object({
    name: z.string().trim().min(1).max(160),
    description: z.string().max(4000),
    instructions: z.string().max(8000),
    category: z.enum(['ADULT', 'CHILD', 'BOTH']),
    minAge: z.number().int().min(1).max(120).default(1),
    maxAge: z.number().int().min(1).max(120).default(120),
    ethicsApprovalRef: z.string().trim().max(200).nullable().optional(),
    capacity: z.number().int().min(1).max(100000),
    activities: z.array(z.object({
        activity,
        durationSeconds: z.number().int().min(1).max(3600),
        trials: z.number().int().min(1).max(100),
        difficulty: z.enum(['EASY', 'STANDARD', 'HARD']).optional()
    })).min(1).max(activity.options.length),
    randomized: z.boolean(),
    practice: z.boolean(),
    startsAt: z.coerce.date(),
    endsAt: z.coerce.date(),
    deadline: z.coerce.date()
}).superRefine((x, ctx) => {
    function issue(message: string, field: string) {
        ctx.addIssue({ code: 'custom', message, path: [field] });
    }
    if (x.startsAt >= x.endsAt || x.deadline < x.startsAt || x.deadline > x.endsAt)
        issue('Deadline must fall within the enrollment window.', 'deadline');
    if (x.minAge > x.maxAge || (x.category === 'ADULT' && x.maxAge < 18) ||
        (x.category === 'CHILD' && x.minAge >= 18)) issue('Age range excludes eligible participants.', 'minAge');
    if (new Set(x.activities.map(a => a.activity)).size !== x.activities.length)
        issue('Each activity must appear once. Set trials for repeats.', 'activities');
});

export function eligible(experiment: Experiment, age: number, now: Date) {
    const category = age < 18 ? 'CHILD' : 'ADULT';
    return experiment.status === 'Active' && now >= experiment.startsAt && now <= experiment.deadline &&
        now <= experiment.endsAt && age >= experiment.minAge && age <= experiment.maxAge &&
        (experiment.category === 'BOTH' || experiment.category === category) &&
        (age >= 18 || Boolean(experiment.ethicsApprovalRef?.trim()));
}

export function assignedProtocol(experiment: Experiment) {
    // Also handle legacy aggregate game assignments. The published record itself stays immutable.
    const activities = z.array(z.object({
        activity: z.union([activity, z.literal('gaming')]), durationSeconds: z.number().int().positive(),
        trials: z.number().int().positive(), difficulty: z.enum(['EASY','STANDARD','HARD']).optional()
    })).min(1).parse(experiment.activities);
    if (experiment.randomized) {
        for (let i = activities.length - 1; i > 0; i--) {
            const j = randomInt(i + 1);
            [activities[i], activities[j]] = [activities[j], activities[i]];
        }
    }
    return { id: experiment.id, name: experiment.name, version: experiment.version,
        instructions: experiment.instructions, practice: experiment.practice,
        randomized: experiment.randomized, activities };
}

// The caller must hold the experiment row lock through commit.
export async function reserveSeat(tx: Prisma.TransactionClient, experiment: Experiment, participantId: string) {
    const key = { experimentId: experiment.id, participantId };
    const existing = await tx.experimentAssignment.findUnique({ where: { experimentId_participantId: key } });
    if (existing) return true;
    const occupied = await tx.experimentAssignment.count({ where: { experimentId: experiment.id } });
    if (occupied >= experiment.capacity) return false;
    await tx.experimentAssignment.create({ data: key });
    return true;
}
