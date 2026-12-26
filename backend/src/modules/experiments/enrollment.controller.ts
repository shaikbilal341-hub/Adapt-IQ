import { Router } from 'express';
import { randomUUID } from 'crypto';
import { z } from 'zod';
import prisma from '../../config/database';
import { authenticateToken, AuthenticatedRequest, generateRefreshToken, generateSessionToken } from '../../middleware/auth.middleware';
import { childCatalog, earlyYearsCode, earlyYearsPlan } from './earlyYears';
import { assignedProtocol, eligible, reserveSeat } from './protocol';

const router = Router();
const registration = z.object({
    joinCode: z.string().trim().min(1).max(80).optional(),
    ageYears: z.number().int().min(1).max(120).optional(),
    participantType: z.enum(['ADULT', 'CHILD']).optional(),
    gender: z.string().trim().max(80).optional(),
    deviceModel: z.string().trim().max(160).optional(),
    androidVersion: z.string().trim().max(40).optional(),
    devicePseudonym: z.string().trim().max(120).optional(),
    consentAccepted: z.boolean().optional(),
    guardianConsent: z.boolean().optional(),
    consentVersion: z.string().trim().min(1).max(100).optional()
});
class EnrollmentUnavailable extends Error {}

function requestedCatalog(code: string | undefined, age: number) {
    const requested = code?.trim().toLowerCase();
    const early = requested === earlyYearsCode;
    return { code: early ? childCatalog : requested, early, plan: early ? earlyYearsPlan(age) : null };
}

router.post('/experiment/preview', async (req, res, next) => {
    const input = registration.pick({joinCode: true, ageYears: true}).required().safeParse(req.body);
    if (!input.success) return res.status(400).json({error:'A joining code and age are required.'});
    const route = requestedCatalog(input.data.joinCode, input.data.ageYears);
    if (route.early && !route.plan) return res.status(409).json({error:'This activity list is for ages 1–4.'});
    if (!route.early && route.code === childCatalog && input.data.ageYears < 5)
        return res.status(426).json({error:'Update the participant app for early play.'});
    try {
        const item = await prisma.experiment.findUnique({where:{joinCode:route.code!}});
        if (!item || !eligible(item, input.data.ageYears, new Date()))
            return res.status(409).json({error:'Experiment unavailable or participant ineligible.'});
        const { id, name, description, instructions, version, activities, practice, randomized, deadline } = item;
        return res.json({id, name, description, instructions, version, activities, practice, randomized, deadline, ...route.plan});
    } catch (e) { next(e); }
});

router.post('/session/start', (req, res, next) => {
    if (req.headers.authorization) return authenticateToken(req, res, next);
    next();
}, async (req: AuthenticatedRequest, res, next) => {
    const parsed = registration.safeParse(req.body);
    if (!parsed.success) return res.status(400).json({error: 'Invalid registration details.'});
    const input = parsed.data;
    const { ageYears, joinCode } = input;
    if (!joinCode && process.env.ALLOW_LEGACY_ENROLLMENT !== 'true')
        return res.status(400).json({error: 'An experiment joining code is required.'});
    if (!ageYears || !input.consentAccepted || !input.consentVersion ||
        (ageYears < 18 && !input.guardianConsent))
        return res.status(400).json({error: 'Age and versioned research consent are required. Minors also require guardian consent.'});
    if (!joinCode && (ageYears === undefined ? input.participantType !== 'ADULT' : ageYears < 18))
        return res.status(400).json({error: 'Legacy enrollment is available only for adult participants.'});
    if (req.user && (req.user.role !== 'PARTICIPANT_SESSION' || !req.user.testId)) return res.sendStatus(403);
    const route = requestedCatalog(joinCode, ageYears);
    if (route.early && !route.plan) return res.status(409).json({error:'This activity list is for ages 1–4.'});
    if (!route.early && route.code === childCatalog && ageYears < 5)
        return res.status(426).json({error:'Update the participant app for early play.'});
    const identity = req.user?.testId;
    try {
        const sessionId = 'SESSION_' + randomUUID();
        const result = await prisma.$transaction(async tx => {
            const code = route.code;
            if (code) await tx.$queryRaw`SELECT id FROM experiments WHERE "joinCode" = ${code} FOR UPDATE`;
            const experiment = code ? await tx.experiment.findUnique({where: {joinCode: code}}) : null;
            if (code && (!experiment || !eligible(experiment, ageYears!, new Date()))) throw new EnrollmentUnavailable();
            if (identity) await tx.$queryRaw`SELECT id FROM participants WHERE pseudonym_id = ${identity} FOR UPDATE`;
            const participant = identity ? await tx.participant.findUnique({where:{pseudonymId:identity}}) :
                await tx.participant.create({data:{pseudonymId:'PARTICIPANT_' + randomUUID()}});
            if (!participant || participant.withdrawnAt) throw new EnrollmentUnavailable();
            if (experiment && !await reserveSeat(tx, experiment, participant.id)) throw new EnrollmentUnavailable();
            const protocol = experiment ? (route.plan
                ? {id: experiment.id, version: experiment.version, ...route.plan}
                : assignedProtocol(experiment)) : null;
            const category = ageYears ? (ageYears < 18 ? 'CHILD' : 'ADULT') : input.participantType;
            await tx.session.create({data:{
                sessionId, testId: participant.pseudonymId, participantId: participant.id, startTime: new Date(),
                experimentId: experiment?.id, experimentVersion: experiment?.version,
                assignedProtocol: protocol ?? undefined, ageYears, participantCategory: category,
                gender: input.gender, deviceModel: input.deviceModel, androidVersion: input.androidVersion,
                devicePseudonym: input.devicePseudonym,
                consent: input.consentAccepted && input.consentVersion ? {create:{
                    consentVersion: input.consentVersion, guardianConsent: input.guardianConsent === true,
                    ethicsApprovalRef: experiment?.ethicsApprovalRef
                }} : undefined
            }});
            const token = generateSessionToken(sessionId, participant.pseudonymId);
            const refreshToken = await generateRefreshToken(sessionId, participant.pseudonymId, 'PARTICIPANT_SESSION', tx);
            return {sessionId, testId:participant.pseudonymId, token, refreshToken, experiment:protocol};
        });
        return res.status(201).json(result);
    } catch (err) {
        if (err instanceof EnrollmentUnavailable)
            return res.status(409).json({error:'Experiment unavailable or participant ineligible.'});
        next(err);
    }
});
export default router;
