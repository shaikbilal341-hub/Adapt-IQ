import { Router, Request, Response } from 'express';
import bcrypt from 'bcrypt';
import crypto from 'crypto';
import prisma from '../../config/database';
import { generateSessionToken, generateAdminToken } from '../../middleware/auth.middleware';
import { adminLoginLimiter } from '../../middleware/rate-limiter.middleware';

const router = Router();

// Anonymous participant session start (App 1)
router.post('/participant/session/start', async (req: Request, res: Response) => {
    try {
        const { participantType, condition, ageGroup } = req.body;

        // Use cryptographically secure random opaque UUIDs (no timestamps, sequential IDs, or device identifiers)
        const testId = `PARTICIPANT_${crypto.randomUUID()}`;
        const sessionId = `SESSION_${crypto.randomUUID()}`;

        const { joinCode, ageYears, gender, deviceModel } = req.body;
        if (joinCode && (!Number.isInteger(ageYears) || ageYears < 1 || ageYears > 120)) {
            return res.status(400).json({ error: 'A valid age is required to join.' });
        }
        const category = Number.isInteger(ageYears) ? (ageYears < 18 ? 'CHILD' : 'ADULT') : participantType;
        const created = await prisma.$transaction(async tx => {
            let experimentId: string | undefined;
            if (joinCode) {
                if (typeof joinCode !== 'string') return false;
                const code = joinCode.trim().toLowerCase();
                await tx.$queryRaw`SELECT id FROM experiments WHERE "joinCode" = ${code} FOR UPDATE`;
                const experiment = await tx.experiment.findUnique({ where: { joinCode: code } });
                const now = new Date();
                if (!experiment || experiment.status !== 'Active' || now < experiment.startsAt ||
                    now > experiment.deadline || now > experiment.endsAt ||
                    (experiment.category !== 'BOTH' && experiment.category !== category)) return false;
                const enrolled = await tx.session.count({ where: { experimentId: experiment.id } });
                if (enrolled >= experiment.capacity) return false;
                experimentId = experiment.id;
            }
            const participant = await tx.participant.create({ data: { pseudonymId: testId } });
            await tx.session.create({ data: {
                sessionId, testId, experimentId, participantId: participant.id, startTime: new Date(),
                deviceModel: typeof deviceModel === 'string' ? deviceModel : null,
                participantCategory: category, ageYears, gender,
                availableSensors: JSON.stringify({ condition, ageGroup }), status: 'PENDING'
            } });
            return true;
        });
        if (!created) return res.status(409).json({ error: 'Experiment unavailable or participant ineligible.' });

        const token = generateSessionToken(sessionId, testId);
        return res.status(201).json({
            sessionId,
            testId,
            token
        });
    } catch (error: any) {
        console.error("Error starting participant session:", error);
        return res.status(500).json({ error: error.message });
    }
});

// Admin login (Protected with rate limiting)
router.post('/admin/login', adminLoginLimiter, async (req: Request, res: Response) => {
    try {
        const { email, password } = req.body;
        if (!email || !password) {
            return res.status(400).json({ error: 'Email and password required' });
        }

        const admin = await prisma.adminUser.findUnique({ where: { email } });
        if (!admin) {
            return res.status(401).json({ error: 'Invalid credentials' });
        }

        const validPassword = await bcrypt.compare(password, admin.passwordHash);
        if (!validPassword) {
            return res.status(401).json({ error: 'Invalid credentials' });
        }

        const token = generateAdminToken(admin.id, admin.role);
        return res.json({ token, role: admin.role, email: admin.email });
    } catch (error: any) {
        return res.status(500).json({ error: error.message });
    }
});

export default router;
