import { Router } from 'express';
import { randomBytes } from 'crypto';
import { z } from 'zod';
import prisma from '../../config/database';
import { authenticateToken, requireRole } from '../../middleware/auth.middleware';
import { configuration, eligible, reserveSeat } from './protocol';

const router = Router();
router.use(authenticateToken, requireRole('RESEARCHER'));

router.get('/', async (_req, res, next) => {
    try { res.json(await prisma.experiment.findMany({
        orderBy: { startsAt: 'desc' }, include: { _count: {select: { assignments:true, sessions:true }} }
    })); }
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
            where: { id: req.params.id, status: 'Draft' },
            data: {...parsed.data, ethicsApprovalRef: parsed.data.ethicsApprovalRef ?? null, version: {increment: 1}}
        });
        return res.sendStatus(result.count ? 204 : 409);
    } catch (error) { next(error); }
});

router.post('/:id/duplicate', async (req, res, next) => {
    try {
        const item = await prisma.experiment.findUnique({where: {id: req.params.id}});
        if (!item) return res.sendStatus(404);
        const result = configuration.safeParse({...item, name: (item.name.slice(0, 153) + ' (copy)')});
        if (!result.success) return res.status(409).json({error:'This legacy configuration contains unsupported activities.'});
        return res.status(201).json(await prisma.experiment.create({
            data: {...result.data, joinCode: randomBytes(8).toString('hex')}
        }));
    } catch (error) { next(error); }
});

router.post('/:id/assignments', async (req, res, next) => {
    const input = z.object({pseudonymId:z.string().trim().min(1).max(120)}).safeParse(req.body);
    if (!input.success) return res.sendStatus(400);
    try {
        const status = await prisma.$transaction(async tx => {
            const id = req.params.id;
            await tx.$queryRaw`SELECT id FROM experiments WHERE id = ${id} FOR UPDATE`;
            const item = await tx.experiment.findUnique({where:{id}});
            if (!item) return 404;
            const participant = await tx.participant.findUnique({where:{pseudonymId:input.data.pseudonymId},
                include:{sessions:{orderBy:{startTime:'desc'},take:1,select:{ageYears:true}}}});
            if (!participant) return 404;
            const age = participant.sessions[0]?.ageYears;
            if (participant.withdrawnAt || !age || !eligible(item, age, new Date())) return 409;
            return await reserveSeat(tx,item,participant.id) ? 204 : 409;
        });
        res.sendStatus(status);
    } catch (error) { next(error); }
});

const transitions = new Map<string, string[]>([
    ['Active', ['Draft', 'Paused']], ['Paused', ['Active']],
    ['Completed', ['Active','Paused']], ['Closed', ['Active', 'Paused']],
    ['Archived', ['Completed','Closed', 'Draft']]
]);
router.patch('/:id/status', async (req, res, next) => {
    const status = req.body.status;
    const allowed = transitions.get(status);
    if (!allowed) return res.sendStatus(400);
    try {
        const result = await prisma.experiment.updateMany({
            where: { id: req.params.id, status: { in: allowed },
                ...(status === 'Active' ? {deadline:{gte:new Date()}} : {}) }, data: { status }
        });
        return res.sendStatus(result.count ? 204 : 409);
    } catch (error) { next(error); }
});

export default router;
