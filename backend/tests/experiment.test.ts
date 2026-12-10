import request from 'supertest';
import app from '../src/server';
import db from '../src/config/database';
import { generateAdminToken } from '../src/middleware/auth.middleware';

test('publish a child study, enforce eligibility and capacity, and preserve the session link', async () => {
    const auth = 'Bearer ' + generateAdminToken('experiment-test', 'RESEARCHER');
    const result = await request(app).post('/api/v1/experiments').set('Authorization', auth).send({
        name: 'Enrollment test', description: '', instructions: '', capacity: 1, category: 'CHILD',
        activities: [{ activity: 'typing', durationSeconds: 30, trials: 1 }], randomized: false, practice: true,
        startsAt: new Date(Date.now()-60000), endsAt: new Date(Date.now()+60000), deadline: new Date(Date.now()+30000)
    }).expect(201);
    const { id, joinCode } = result.body;
    const join = (ageYears: number) => request(app).post('/api/v1/auth/participant/session/start').send({ joinCode, ageYears });
    try {
        await join(17).expect(409);
        await request(app).patch('/api/v1/experiments/' + id + '/status').set('Authorization', auth).send({status:'Active'}).expect(204);
        await join(18).expect(409);
        const admitted = await join(17).expect(201);
        const session = await db.session.findUniqueOrThrow({where:{sessionId:admitted.body.sessionId}});
        expect([session.ageYears, session.participantCategory, session.experimentId]).toEqual([17,'CHILD',id]);
        await join(17).expect(409);
    } finally {
        await db.session.deleteMany({where:{experimentId:id}});
        await db.experiment.delete({where:{id}});
        await db.$disconnect();
    }
});
