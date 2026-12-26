import { Router, Response } from 'express';
import { once } from 'events';
import { Prisma } from '@prisma/client';
import { z } from 'zod';
import prisma from '../../config/database';
import { authenticateToken, requireRole, AuthenticatedRequest } from '../../middleware/auth.middleware';

const router = Router();
router.use(authenticateToken, requireRole('RESEARCHER'));

router.get('/dashboard', async (_req, res, next) => {
    try {
        const [participants, sessions, events, samples, experiments, devices, categories, completions,
            daily, activities, uploads, recent, incompleteMetadata, quality, uploadTrend, activityCompletions] = await prisma.$transaction(async db => Promise.all([
            db.participant.count(), db.session.count(), db.actionEvent.count(), db.sensorSample.count(),
            db.experiment.groupBy({ by: ['status'], _count: true }),
            db.session.groupBy({ by: ['deviceModel'], _count: true }),
            db.$queryRaw<{ label: string; count: number }[]>`
                SELECT COALESCE(category,'Unspecified') AS label, COUNT(*)::int AS count FROM
                (SELECT DISTINCT ON (participant_id) "participantCategory" AS category FROM sessions
                 WHERE participant_id IS NOT NULL ORDER BY participant_id, start_time DESC, id DESC) AS latest
                GROUP BY category`,
            db.session.groupBy({ by: ['status'], _count: true }),
            db.$queryRaw<{ label: string; count: number }[]>`
                SELECT to_char(start_time,'YYYY-MM-DD') AS label, count(*)::int AS count FROM sessions
                WHERE start_time >= (now() AT TIME ZONE 'UTC')::date - 6 GROUP BY label ORDER BY label`,
            db.sensorSample.groupBy({ by: ['activity'], _count: true }),
            db.uploadBatch.findMany({ orderBy: { receivedAt: 'desc' }, take: 5, select: { receivedAt: true, sessionId: true, batchIndex: true } }),
            db.session.findMany({ orderBy: { startTime: 'desc' }, take: 5, select: { testId: true, startTime: true, status: true } }),
            db.session.count({ where: { OR: [{ participantId: null }, { ageYears: null }, { availableSensors: null }] } }),
            db.$queryRaw<Array<{missing:number; gaps:number; repeated:number; invalid:number; expected:string}>>`
                WITH ordered AS (
                    SELECT session_id, elapsed_ms, timestamp, acc_x, acc_y, acc_z, gyro_x, gyro_y, gyro_z, proximity,
                      elapsed_ms - lag(elapsed_ms) OVER (PARTITION BY session_id ORDER BY elapsed_ms) AS step
                    FROM sensor_samples
                )
                SELECT count(*) FILTER (WHERE num_nulls(acc_x, acc_y, acc_z, gyro_x, gyro_y, gyro_z, proximity)>0)::int AS missing,
                  count(*) FILTER (WHERE step>250)::int AS gaps,
                  count(*) FILTER (WHERE step=0)::int AS repeated,
                  count(*) FILTER (WHERE elapsed_ms<0 OR timestamp<=0)::int AS invalid,
                  COALESCE(sum(CASE WHEN step IS NULL THEN 1 ELSE step/100.0 END),0)::bigint::text AS expected
                FROM ordered`,
            db.$queryRaw<Array<{label:string;count:number}>>`
                SELECT to_char(received_at,'YYYY-MM-DD') AS label,count(*)::int AS count FROM upload_batches
                WHERE received_at >= (now() AT TIME ZONE 'UTC')::date - 6 GROUP BY label ORDER BY label`,
            db.actionEvent.groupBy({by:['activity'],where:{detectedAction:'activity_completed'},_count:true})
        ] as const), {timeout:30000, isolationLevel: 'RepeatableRead'});
        const completed = completions.filter(s => ['COMPLETED','SYNCED'].includes(s.status)).reduce((n,s) => n + s._count, 0);
        res.json({ participants, sessions, completed, events, samples, incompleteMetadata,
            experiments: experiments.map(x => ({label: x.status, count: x._count})),
            devices: devices.map(x => ({label: x.deviceModel ?? 'Unspecified', count: x._count})),
            categories, daily, activities: activities.map(x => ({label: x.activity, count: x._count})),
            quality: {...quality[0],expected:Number(quality[0].expected)}, uploadTrend,
            activityCompletions: activityCompletions.map(x=>({label:x.activity,count:x._count})),
            uploads, recent, checkedAt: new Date() });
    } catch (e) { next(e); }
});

router.get('/participants/:id', async (req, res, next) => {
    try {
        const profile = await prisma.participant.findUnique({
            where: {pseudonymId: req.params.id}, select: {
                pseudonymId: true, createdAt: true, withdrawnAt: true,
                assignments: {select: {experiment: {select: {id:true, name:true, status:true}}}},
                sessions: {orderBy:{startTime:'desc'}, select: {
                    sessionId: true, experimentId:true, ageYears:true, deviceModel:true, androidVersion:true,
                    status:true, startTime:true, endTime:true, assignedProtocol:true, consent:true,
                    _count:{select:{events:true,sensorSamples:true}}
                }}
            }
        });
        if (!profile) return res.sendStatus(404);
        const last = await prisma.uploadBatch.findFirst({where:{sessionId:{in: profile.sessions.map(s => s.sessionId)}},
            orderBy:{receivedAt:'desc'}, select:{receivedAt:true}});
        res.json({...profile, lastUpload: last?.receivedAt ?? null});
    } catch(e) {next(e);}
});

async function changeConsent(req: AuthenticatedRequest, res: Response, erase: boolean) {
    const outcome = await prisma.$transaction(async tx => {
        await tx.$queryRaw`SELECT id FROM participants WHERE pseudonym_id = ${req.params.id} FOR UPDATE`;
        const person = await tx.participant.findUnique({where:{pseudonymId:req.params.id}});
        if (!person) return 404;
        if (erase && !person.withdrawnAt) return 409;
        await tx.$queryRaw`SELECT id FROM sessions WHERE participant_id = ${person.id} FOR UPDATE`;
        const sessions = await tx.session.findMany({where:{participantId:person.id},select:{sessionId:true}});
        const ids = sessions.map(s => s.sessionId);
        await tx.refreshCredential.deleteMany({where:{role:'PARTICIPANT_SESSION', subject:{in:ids}}});
        if (erase) {
            await tx.uploadBatch.deleteMany({where:{sessionId:{in:ids}}});
            await tx.session.deleteMany({where:{participantId:person.id}});
            await tx.participant.delete({where:{id:person.id}});
        } else if (!person.withdrawnAt) {
            await tx.participant.update({where:{id:person.id},data:{withdrawnAt:new Date()}});
        }
        await tx.auditLog.create({data:{adminId:req.user?.id, action:erase?'DELETE_PARTICIPANT_DATA':'WITHDRAW_PARTICIPANT'}});
        return 204;
    });
    res.sendStatus(outcome);
}
router.post('/participants/:id/withdraw', async (req,res,next) => {
    try {await changeConsent(req,res,false);} catch(e){next(e);}
});
router.delete('/participants/:id', requireRole('SUPER_ADMIN'), async (req,res,next) => {
    try {await changeConsent(req,res,true);} catch(e){next(e);}
});

const filters = z.object({
    category: z.enum(['ADULT','CHILD']).optional(),
    participant: z.string().min(1).max(200).optional(), experiment: z.string().min(1).max(200).optional(),
    session: z.string().min(1).max(200).optional(), device: z.string().min(1).max(200).optional(),
    activity: z.string().min(1).max(150).optional(),
    from: z.string().datetime().optional(), until: z.string().datetime().optional(),
    kind: z.enum(['all','sensor','event']).default('all')
}).strict().refine(x => !x.from || !x.until || Date.parse(x.until) > Date.parse(x.from), 'Until must follow from');

const columns = ['recordType','rowId','participant','session','experiment','configurationVersion','category','ageYears','gender','device',
    'activity','timestamp','elapsedMs','eventId','orientation','expectedAction','detectedAction','result','attemptId','durationMs','touchInfo',
    'accX','accY','accZ','gyroX','gyroY','gyroZ','proximity','accMagnitude','gyroMagnitude','protocolTrial','difficulty','gameVersion','additionalFields'] as const;
type Cell = string | number | bigint | boolean | null | undefined;

export function csvCell(value: Cell): string {
    if (value == null) return '';
    // Quoting alone does not stop a spreadsheet interpreting a leading formula.
    const text = typeof value === 'string' && /^(?:\s*[=+@-]|[\t\r\n])/.test(value) ? "'" + value : String(value);
    return '"' + text.replace(/"/g, '""') + '"';
}


async function* dataset(tx: Prisma.TransactionClient, filter: z.infer<typeof filters>, pageSize: number) {
    const session: Prisma.SessionWhereInput = { sessionId: filter.session, testId: filter.participant, experimentId: filter.experiment,
        participantCategory: filter.category, deviceModel: filter.device };
    const aliases: Record<string,string[]> = {
        portrait_runner:['portrait_runner:runner','gaming:runner'],
        landscape_driving:['landscape_driving:driving','gaming:driving'],
        portrait_match:['portrait_match:match','gaming:match']
    };
    const activity = filter.activity
        ? { in: [filter.activity, ...(Object.hasOwn(aliases,filter.activity) ? aliases[filter.activity] : [])] }
        : undefined;
    const where = { session, activity, timestamp: {gte: filter.from ? BigInt(Date.parse(filter.from)) : undefined,
        lt: filter.until ? BigInt(Date.parse(filter.until)) : undefined} };
    for (const type of ['sensor','event'] as const) {
        if (filter.kind !== 'all' && filter.kind !== type) continue;
        let after: string | undefined;
        for (;;) {
            const args = { where: {...where, id: {gt: after}}, take: pageSize, orderBy: {id: 'asc' as const}, include: {session: {select: { sessionId:true, testId:true, experimentId:true, experimentVersion:true, participantCategory:true, ageYears:true, gender:true, deviceModel:true, orientation:true }}} };
            const rows = type === 'sensor' ? await tx.sensorSample.findMany(args) : await tx.actionEvent.findMany(args);
            for (const row of rows) {
                const {session: s, id, sessionId: _key, ...payload} = row;
                const fields: Record<string, Cell> = {...payload, orientation: 'orientation' in payload ? payload.orientation : s.orientation,
                    recordType: type, rowId: id, participant: s.testId, session: s.sessionId, experiment: s.experimentId,
                    configurationVersion: s.experimentVersion,
                    category: s.participantCategory, ageYears: s.ageYears, gender: s.gender, device: s.deviceModel };
                const extra = Object.fromEntries(Object.entries(payload).filter(([key]) => !columns.some(c => c === key)));
                if (Object.keys(extra).length) fields.additionalFields = JSON.stringify(extra, (_k,v) => typeof v === 'bigint' ? v.toString() : v);
                yield columns.map(key => fields[key]);
            }
            if (rows.length < pageSize) break;
            after = rows[rows.length - 1].id;
        }
    }
}

async function write(res: Response, text: string) {
    if (res.destroyed) throw new Error('Client disconnected');
    if (res.write(text)) return;
    const controller = new AbortController();
    const cancel = () => controller.abort();
    res.once('close', cancel);
    try { await once(res, 'drain', {signal: controller.signal}); }
    finally { res.off('close', cancel); }
}

router.get('/datasets/:format', async (req, res, next) => {
    const preview = req.params.format === 'preview';
    if (!preview && req.params.format !== 'export.csv') return res.sendStatus(404);
    const result = filters.safeParse(req.query);
    if (!result.success) return res.status(400).json({error: 'Invalid filter or date range.'});
    try {
        if (!preview) {
            res.setHeader('Cache-Control', 'no-store');
            res.attachment('adaptiq-records.csv').type('text/csv');
        }
        const rows: string[][] = [];
        await prisma.$transaction(async tx => {
            if (!preview) await write(res, columns.join(',') + '\r\n');
            for await (const cells of dataset(tx, result.data, preview ? 21 : 500)) {
                if (preview) {
                    rows.push(cells.map(v => v == null ? '' : String(v)));
                    if (rows.length === 21) break;
                } else await write(res, cells.map(csvCell).join(',') + '\r\n');
            }
        }, {isolationLevel: 'RepeatableRead', timeout: 600000});
        if (preview) res.json({columns, rows: rows.slice(0,20), hasMore: rows.length > 20});
        else res.end();
    } catch (e) { if (res.headersSent) res.destroy(); else next(e); }
});

export default router;
