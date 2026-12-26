import request from 'supertest';
import app from '../src/server';
import db from '../src/config/database';
import { generateAdminToken } from '../src/middleware/auth.middleware';

test('study publication, versioned assignments, guardian consent, concurrent capacity, repeat sessions and closure', async () => {
    const auth = 'Bearer ' + generateAdminToken('experiment-test', 'RESEARCHER');
    const path = '/api/v1/experiments';
    const body = {
        name:'Typing and swiping', description:'', instructions:'Follow the prompts.', capacity:1,
        category:'CHILD', minAge:12, maxAge:17, ethicsApprovalRef:'TEST-PROTOCOL',
        activities:[{activity:'typing', durationSeconds:30,trials:2},{activity:'gestures',durationSeconds:20,trials:1}],
        randomized:true, practice:true, startsAt:new Date(Date.now()-60000), endsAt:new Date(Date.now()+3600000),
        deadline:new Date(Date.now()+1800000)
    };
    const {body: draft} = await request(app).post(path).set('Authorization',auth).send(body).expect(201);
    const ids = [draft.id];
    const people = new Set<string>();
    const route = path + '/' + draft.id;
    const payload = {joinCode:draft.joinCode, ageYears:15, consentAccepted:true, consentVersion:'fixture-v1', guardianConsent:true};
    const join = (overrides = {}) => request(app).post('/api/v1/auth/participant/session/start').send({...payload, ...overrides});
    const status = (status:string) => request(app).patch(route+'/status').set('Authorization',auth).send({status});
    try {
        await join().expect(409);
        await request(app).put(route).set('Authorization',auth).send({...body,activities:[body.activities[0],body.activities[0]]}).expect(400);
        await request(app).put(route).set('Authorization',auth).send({...body,name:'Published name'}).expect(204);
        await status('Active').expect(204);
        await request(app).put(route).set('Authorization',auth).send(body).expect(409);
        await join({guardianConsent:false}).expect(400);
        await join({ageYears:11}).expect(409);
        await join({ageYears:18}).expect(409);
        await request(app).post('/api/v1/auth/participant/experiment/preview').send({joinCode:draft.joinCode,ageYears:15}).expect(200);
        const admissions = await Promise.all([join(),join()]);
        expect(admissions.map(x=>x.status).sort()).toEqual([201,409]);
        const first = admissions.find(x=>x.status === 201)!.body;
        people.add(first.testId);
        expect(first.experiment.version).toEqual(2);
        expect(first.experiment.activities.map((a:{activity:string})=>a.activity).sort()).toEqual(['gestures','typing']);
        const record = await db.session.findUniqueOrThrow({where:{sessionId:first.sessionId},include:{consent:true}});
        expect(record.assignedProtocol).toEqual(first.experiment);
        expect(record.consent).toMatchObject({guardianConsent:true,consentVersion:'fixture-v1',ethicsApprovalRef:'TEST-PROTOCOL'});
        const repeat = await request(app).post('/api/v1/auth/participant/session/start').set('Authorization','Bearer '+first.token).send(payload).expect(201);
        expect(repeat.body.testId).toEqual(first.testId);
        expect(repeat.body.sessionId).not.toEqual(first.sessionId);
        expect(await db.experimentAssignment.count({where:{experimentId:draft.id}})).toBe(1);
        await status('Paused').expect(204);
        await join().expect(409);
        await status('Active').expect(204);
        await status('Completed').expect(204);
        await status('Archived').expect(204);
        const {body: copy} = await request(app).post(route+'/duplicate').set('Authorization',auth).expect(201);
        ids.push(copy.id);
        expect(copy).toMatchObject({status:'Draft',version:1,activities:body.activities});
        expect(copy.joinCode).not.toEqual(draft.joinCode);
    } finally {
        await db.refreshCredential.deleteMany({where:{participantId:{in:[...people]}}});
        await db.session.deleteMany({where:{experimentId:{in:ids}}});
        await db.experiment.deleteMany({where:{id:{in:ids}}});
        await db.participant.deleteMany({where:{pseudonymId:{in:[...people]}}});
        await db.$disconnect();
    }
});
