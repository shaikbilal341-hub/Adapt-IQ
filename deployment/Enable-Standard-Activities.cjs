// Run inside the existing backend container. The two public catalogs are independent of private studies.
const { PrismaClient } = require('@prisma/client');

const activities = [
    ['holding_phone', 15, 1], ['tap_precision', 30, 5], ['reaction_time', 30, 5],
    ['typing', 120, 1], ['gestures', 90, 1], ['scrolling', 90, 1],
    ['drag_drop', 45, 3], ['target_tracking', 45, 3], ['slider_control', 45, 3],
    ['visual_search', 45, 3], ['navigation', 60, 3], ['multi_touch', 45, 3],
    ['mixed_interaction', 120, 1], ['portrait_match', 30, 1],
    ['portrait_runner', 30, 1], ['landscape_driving', 30, 1]
].map(([activity, durationSeconds, trials]) => ({ activity, durationSeconds, trials }));

async function enable(db, category, reference) {
    const id = 'adaptiq-standard-v1-' + category.toLowerCase();
    const end = new Date();
    end.setUTCFullYear(end.getUTCFullYear() + 1);
    const entry = await db.experiment.upsert({
        where: { id },
        update: {},
        create: {
            id, joinCode: id, name: 'Standard activities · ' + (category === 'ADULT' ? 'adult' : 'under 18'),
            description: 'Public participant activity catalog, version 1.',
            instructions: 'Choose an activity and tap Start when ready.',
            category, minAge: category === 'ADULT' ? 18 : 1, maxAge: category === 'ADULT' ? 120 : 17,
            ethicsApprovalRef: reference, capacity: 100000, activities, randomized: false, practice: false,
            startsAt: new Date(), endsAt: end, deadline: end, status: 'Active'
        }
    });
    if (entry.joinCode !== id || entry.category !== category || entry.ethicsApprovalRef !== reference)
        throw new Error('An existing catalog has different enrollment details. Review it in the admin app.');
    process.stdout.write(entry.name + ' | ' + entry.status + ' | enrollment ends ' + entry.deadline.toISOString() + '\n');
}

async function main() {
    const args = process.argv.slice(2);
    if (args.length > 1 || (args.length === 1 && (!args[0].trim() || args[0].trim().length > 200)))
        throw new Error('Pass only the actual under-18 study approval reference, or omit it for adult testing.');
    const db = new PrismaClient();
    try {
        await enable(db, 'ADULT', null);
        if (args.length) await enable(db, 'CHILD', args[0].trim());
    } finally { await db.$disconnect(); }
}
main().catch(error => { console.error(error.message); process.exitCode = 1; });
