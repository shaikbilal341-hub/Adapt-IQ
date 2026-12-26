// The public alias shares eligibility, approval, capacity and enrollment history with the child catalog.
export const earlyYearsCode = 'adaptiq-standard-early-play-v1';
export const childCatalog = 'adaptiq-standard-v1-child';

export function earlyYearsPlan(age: number) {
    if (!Number.isInteger(age) || age < 1 || age >= 5) return null;
    const firstSteps = age < 3;
    const ageBand = firstSteps ? '1–2' : '3–4';
    const activities = [{activity: 'early_bubbles_v1', durationSeconds: 90, trials: firstSteps ? 2 : 3}];
    if (!firstSteps) activities.push(
        {activity: 'early_roll_v1', durationSeconds: 90, trials: 2},
        {activity: 'early_shapes_v1', durationSeconds: 90, trials: 2}
    );
    return {
        name: 'Early play · Ages ' + ageBand,
        activityProfile: firstSteps ? 'early-1-2-v1' : 'early-3-4-v1',
        instructions: 'Grown-up: show the child what to do before Start. Let the child make the touches. You can skip a task or stop at any time.',
        practice: false, randomized: false, activities
    };
}
