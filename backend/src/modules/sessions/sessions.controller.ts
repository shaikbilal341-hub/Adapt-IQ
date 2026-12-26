import { Router, Response } from 'express';
import crypto from 'crypto';
import { Prisma } from '@prisma/client';
import { ZodError } from 'zod';
import prisma from '../../config/database';
import { authenticateToken, requireRole, verifySessionOwnership, AuthenticatedRequest } from '../../middleware/auth.middleware';
import { sessionRegisterSchema, sessionFinalizeSchema, sessionUploadSchema } from '../../validators/session.validator';

const router = Router();

class SessionError extends Error {
    constructor(readonly status: number, message: string) { super(message); }
}

function sessionFailure(res: Response, error: unknown) {
    if (error instanceof SessionError) return res.status(error.status).json({ error: error.message });
    if (error instanceof ZodError) return res.status(400).json({ error: 'Invalid research record', fields: error.issues.map(i => i.path) });
    return res.status(503).json({ error: 'Session operation unavailable. Retry later.' });
}

async function lockedSession(tx: Prisma.TransactionClient, sessionId: string, testId?: string) {
    await tx.$queryRaw`SELECT id FROM sessions WHERE session_id = ${sessionId} FOR UPDATE`;
    const session = await tx.session.findUnique({ where: { sessionId }, include: { participant: true } });
    if (!session) throw new SessionError(404, 'Session not found');
    if (testId && session.testId !== testId || session.participant?.withdrawnAt) throw new SessionError(403, 'Enrollment no longer authorized');
    return session;
}

router.post('/', authenticateToken, verifySessionOwnership, async (req: AuthenticatedRequest, res: Response) => {
    try {
        const data = sessionRegisterSchema.parse(req.body);
        await prisma.$transaction(async tx => {
            const session = await lockedSession(tx, data.sessionId, data.testId);
            if (session.status !== 'COMPLETED') await tx.session.update({
                where: { id: session.id }, data: { orientation: data.orientation,
                    deviceModel: data.deviceModel, availableSensors: data.availableSensors, startTime: new Date(data.startTime) }
            });
        });
        return res.status(201).json({ message: 'Session registered', sessionId: data.sessionId });
    } catch (e) { return sessionFailure(res, e); }
});

router.post('/:sessionId/finalize', authenticateToken, verifySessionOwnership, async (req: AuthenticatedRequest, res: Response) => {
    try {
        const { sessionId } = req.params;
        const data = sessionFinalizeSchema.parse(req.body);
        await prisma.$transaction(async tx => {
            const session = await lockedSession(tx, sessionId, req.user?.testId);
            if (data.eventCount !== undefined && await tx.actionEvent.count({ where: { sessionId: session.id } }) !== data.eventCount ||
                data.sensorCount !== undefined && await tx.sensorSample.count({ where: { sessionId: session.id } }) !== data.sensorCount)
                throw new SessionError(409, 'Local and server record counts differ');
            if (new Date(data.endTime) < session.startTime) throw new SessionError(400, 'End precedes session start');
            if (session.status !== 'COMPLETED') await tx.session.update({ where: { id: session.id }, data: {
                endTime: new Date(data.endTime), status: 'COMPLETED'
            } });
        });
        return res.json({ sessionId, status: 'COMPLETED' });
    } catch (e) { return sessionFailure(res, e); }
});

router.post('/:sessionId/upload', authenticateToken, verifySessionOwnership, async (req: AuthenticatedRequest, res: Response) => {
    try {
        const { sessionId } = req.params;
        const batch = sessionUploadSchema.parse(req.body);
        const serialized = JSON.stringify(batch, (_, value) => typeof value === 'bigint' ? value.toString() : value);
        const payloadHash = crypto.createHash('sha256').update(serialized).digest('hex');
        await prisma.$transaction(async tx => {
            const session = await lockedSession(tx, sessionId, req.user?.testId);
            const key = { sessionId, batchIndex: batch.batchIndex };
            const previous = await tx.uploadBatch.findUnique({ where: { sessionId_batchIndex: key } });
            if (previous) {
                if (previous.payloadHash !== payloadHash) throw new SessionError(409, 'Batch content cannot be reconciled with original receipt');
                return;
            }
            if (session.status === 'COMPLETED') throw new SessionError(409, 'Completed session is sealed');
            if (!batch.events.length && !batch.sensorSamples.length) throw new SessionError(400, 'Empty upload');
            if (session.assignedProtocol) {
                const protocol = session.assignedProtocol as {activities:Array<{activity:string;trials:number}>};
                const modes = new Map([['runner','portrait_runner'],['driving','landscape_driving'],['match','portrait_match']]);
                for (const row of [...batch.events,...batch.sensorSamples]) {
                    const [label,mode,extra] = row.activity.split(':');
                    const activity = mode ? modes.get(mode) : label;
                    const assigned = protocol.activities.find(a => a.activity === activity || (mode && a.activity === 'gaming'));
                    if (!assigned || extra !== undefined || (mode && label !== 'gaming' && label !== activity)
                        || (row.protocolTrial ?? 1) > assigned.trials) throw new SessionError(400,'Unassigned activity or trial');
                }
            }
            await tx.uploadBatch.create({ data: { ...key, payloadHash } });
            if (batch.events.length) await tx.actionEvent.createMany({
                data: batch.events.map(event => ({ ...event, sessionId: session.id }))
            });
            if (batch.sensorSamples.length) await tx.sensorSample.createMany({
                data: batch.sensorSamples.map(sample => ({ ...sample, sessionId: session.id }))
            });
        });
        return res.json({ batchIndex: batch.batchIndex, eventsProcessed: batch.events.length, sensorsProcessed: batch.sensorSamples.length });
    } catch (e) {
        if (e instanceof Prisma.PrismaClientKnownRequestError && e.code === 'P2002') return res.status(409).json({ error: 'Duplicate event ID in session' });
        return sessionFailure(res, e);
    }
});

// Admin list sessions (App 2)
router.get('/', authenticateToken, requireRole('RESEARCHER'), async (req: AuthenticatedRequest, res: Response) => {
    try {
        const sessions = await prisma.session.findMany({
            include: {
                _count: {
                    select: { events: true, sensorSamples: true }
                }
            },
            orderBy: { createdAt: 'desc' }
        });
        return res.json(sessions);
    } catch (error: any) {
        console.error("Error in admin list sessions:", error);
        return res.status(500).json({ error: 'Session service unavailable.' });
    }
});

// Admin export dataset (App 2)
router.get('/admin/export', authenticateToken, requireRole('RESEARCHER'), async (req: AuthenticatedRequest, res: Response) => {
    try {
        const sessions = await prisma.session.findMany({
            include: {
                events: true,
                sensorSamples: true
            },
            orderBy: { createdAt: 'desc' }
        });
        const serializedSessions = sessions.map(session => ({
            ...session,
            events: session.events.map(ev => ({
                ...ev,
                eventId: ev.eventId.toString(),
                timestamp: ev.timestamp.toString(),
                elapsedMs: ev.elapsedMs.toString(),
                durationMs: ev.durationMs.toString()
            })),
            sensorSamples: session.sensorSamples.map(s => ({
                ...s,
                timestamp: s.timestamp.toString(),
                elapsedMs: s.elapsedMs.toString()
            }))
        }));

        return res.json({ exportedAt: new Date().toISOString(), totalSessions: serializedSessions.length, sessions: serializedSessions });
    } catch (error: any) {
        console.error("Error in admin export:", error);
        return res.status(500).json({ error: 'Session service unavailable.' });
    }
});

// Admin session detail (App 2)
router.get('/:sessionId', authenticateToken, requireRole('RESEARCHER'), async (req: AuthenticatedRequest, res: Response) => {
    try {
        const { sessionId } = req.params;
        const session = await prisma.session.findUnique({
            where: { sessionId },
            include: {
                events: { orderBy: { timestamp: 'asc' } },
                sensorSamples: { take: 100, orderBy: { timestamp: 'asc' } }
            }
        });

        if (!session) {
            return res.status(404).json({ error: 'Session not found' });
        }

        // Serialize BigInt to string for JSON serialization compatibility
        const serialized = {
            ...session,
            events: session.events.map(ev => ({
                ...ev,
                eventId: ev.eventId.toString(),
                timestamp: ev.timestamp.toString(),
                elapsedMs: ev.elapsedMs.toString(),
                durationMs: ev.durationMs.toString()
            })),
            sensorSamples: session.sensorSamples.map(s => ({
                ...s,
                timestamp: s.timestamp.toString(),
                elapsedMs: s.elapsedMs.toString()
            }))
        };

        return res.json(serialized);
    } catch (error: any) {
        console.error("Error in admin session detail:", error);
        return res.status(500).json({ error: 'Session service unavailable.' });
    }
});

export default router;
