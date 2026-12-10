import { Router } from 'express';
import { randomBytes } from 'crypto';
import { z } from 'zod';
import prisma from '../../config/database';
import { authenticateToken, requireRole } from '../../middleware/auth.middleware';

const router = Router();
router.use(authenticateToken, requireRole('RESEARCHER'));
const configuration = z.object({
    name: z.string().trim().min(1).max(160),
    description: z.string().max(4000),
    instructions: z.string().max(8000),
    category: z.enum(['ADULT', 'CHILD', 'BOTH']),
    capacity: z.number().int().positive(),
    activities: z.array(z.object({
        activity: z.string().min(1),
        durationSeconds: z.number().int().positive(),
        trials: z.number().int().positive()
    })).min(1),
    randomized: z.boolean(),
    practice: z.boolean(),
    startsAt: z.coerce.date(),
    endsAt: z.coerce.date(),
    deadline: z.coerce.date()
}).refine(x => x.startsAt < x.endsAt && x.deadline >= x.startsAt && x.deadline <= x.endsAt,
    'Session deadline must fall within the experiment period');

router.get('/', async (_req, res, next) => {
    try { res.json(await prisma.experiment.findMany({ orderBy: { startsAt: 'desc' } })); }
    catch (error) { next(error); }
});

router.post('/', async (req, res, next) => {
    const parsed = configuration.safeParse(req.body);
    if (!parsed.success) return res.status(400).json({ error: parsed.error.flatten() });
    try {
        const data = { ...parsed.data, joinCode: randomBytes(8).toString('hex') };
        return res.status(201).json(await prisma.experiment.create({ data }));
    } catch (error) { next(error); }
});

router.put('/:id', async (req, res, next) => {
    const parsed = configuration.safeParse(req.body);
    if (!parsed.success) return res.status(400).json({ error: parsed.error.flatten() });
    try {
        const result = await prisma.experiment.updateMany({
            where: { id: req.params.id, status: 'Draft' }, data: parsed.data
        });
        return res.sendStatus(result.count ? 204 : 409);
    } catch (error) { next(error); }
});

const transitions = new Map<string, string[]>([
    ['Active', ['Draft', 'Paused']], ['Paused', ['Active']],
    ['Closed', ['Active', 'Paused']], ['Archived', ['Closed', 'Draft']]
]);
router.patch('/:id/status', async (req, res, next) => {
    const status = req.body.status;
    const allowed = transitions.get(status);
    if (!allowed) return res.sendStatus(400);
    try {
        const result = await prisma.experiment.updateMany({
            where: { id: req.params.id, status: { in: allowed } }, data: { status }
        });
        return res.sendStatus(result.count ? 204 : 409);
    } catch (error) { next(error); }
});

export default router;
