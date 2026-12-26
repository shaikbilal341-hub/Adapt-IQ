import enrollmentRouter from '../experiments/enrollment.controller';
import { Router, Request, Response } from 'express';
import bcrypt from 'bcrypt';
import crypto from 'crypto';
import prisma from '../../config/database';
import { generateSessionToken, generateAdminToken } from '../../middleware/auth.middleware';
import { generateRefreshToken, credentialDigest } from '../../middleware/auth.middleware';
import { adminLoginLimiter } from '../../middleware/rate-limiter.middleware';

const router = Router();

router.use('/participant', enrollmentRouter);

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
        const refreshToken = await generateRefreshToken(admin.id, null, admin.role);
        return res.json({ token, refreshToken, role: admin.role, email: admin.email });
    } catch (error: any) {
        return res.status(500).json({ error: 'Request could not be completed.' });
    }
});

// Prove that a replacement HTTPS tunnel reaches the original study database.
// Only a random challenge and anonymous session ID go to an unverified host.
router.post('/participant/server-proof', async (req, res, next) => {
    const { sessionId, challenge } = req.body;
    if (typeof sessionId !== 'string' || sessionId.length > 100 ||
        typeof challenge !== 'string' || !/^[a-f0-9]{64}$/.test(challenge)) return res.sendStatus(400);
    try {
        const credential = await prisma.refreshCredential.findFirst({where:{
            subject:sessionId, role:'PARTICIPANT_SESSION', expiresAt:{gt:new Date()}
        }});
        if (!credential) return res.sendStatus(404);
        const host = req.get('host')?.toLowerCase();
        const proof = crypto.createHmac('sha256', Buffer.from(credential.digest,'hex'))
            .update(['adaptiq-v1',host,sessionId,challenge].join('|')).digest('base64');
        return res.json({proof});
    } catch (e) { next(e); }
});

router.post('/refresh', async (req, res) => {
    try {
        const raw = req.body.refreshToken;
        if (typeof raw !== 'string' || !/^[a-f0-9]{64}$/.test(raw)) return res.sendStatus(401);
        const credential = await prisma.refreshCredential.findUnique({ where: { digest: credentialDigest(raw) } });
        if (!credential || credential.expiresAt <= new Date()) return res.sendStatus(401);
        if (credential.role === 'PARTICIPANT_SESSION') {
            const session = await prisma.session.findUnique({ where: { sessionId: credential.subject }, include: { participant: true } });
            if (!session || session.testId !== credential.participantId || session.participant?.withdrawnAt) return res.sendStatus(401);
            return res.json({ token: generateSessionToken(session.sessionId, session.testId) });
        }
        const admin = await prisma.adminUser.findUnique({ where: { id: credential.subject } });
        if (!admin) return res.sendStatus(401);
        return res.json({ token: generateAdminToken(admin.id, admin.role) });
    } catch { return res.sendStatus(503); }
});

router.post('/logout', async (req, res) => {
    try {
        const raw = req.body.refreshToken;
        if (typeof raw === 'string' && /^[a-f0-9]{64}$/.test(raw)) {
            await prisma.refreshCredential.deleteMany({ where: { digest: credentialDigest(raw) } });
        }
        return res.sendStatus(204);
    } catch { return res.sendStatus(503); }
});

export default router;
