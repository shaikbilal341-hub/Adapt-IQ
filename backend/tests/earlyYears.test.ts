import { randomUUID } from 'crypto';
import request from 'supertest';
import app from '../src/server';
import db from '../src/config/database';
import { generateAdminToken } from '../src/middleware/auth.middleware';
import { childCatalog, earlyYearsCode } from '../src/modules/experiments/earlyYears';

const auth = '/api/v1/auth/participant';
const adultCatalog = 'adaptiq-standard-v1-adult';
const privateCode = randomUUID();
const standardTasks = ['typing', 'landscape_driving'].map(activity => ({activity, durationSeconds: 30, trials: 1}));
const fixtureIds: string[] = [];

function register(ageYears: number, joinCode = earlyYearsCode, guardianConsent = true) {
    return request(app).post(auth + '/session/start').send({
        ageYears, joinCode, consentAccepted: true, consentVersion: 'test-only-v1', guardianConsent
    });
}

beforeAll(async () => {
    for (const code of [childCatalog, adultCatalog, privateCode]) {
        const adult = code === adultCatalog;
        const study = await db.experiment.create({data: {
            id: code, joinCode: code, name: 'Test catalog', description: '', instructions: '',
            category: adult ? 'ADULT' : 'CHILD', minAge: adult ? 18 : 1, maxAge: adult ? 120 : 17,
            ethicsApprovalRef: adult ? null : 'test-fixture', capacity: 100, randomized: false, practice: false,
            startsAt: new Date(Date.now()-60000), endsAt: new Date(Date.now()+600000),
            deadline: new Date(Date.now()+600000), status: 'Active', activities: standardTasks
        }});
        fixtureIds.push(study.id);
    }
});

afterAll(async () => {
    const sessions = await db.session.findMany({where: {experimentId: {in: fixtureIds}}});
    const ids = sessions.map(s => s.sessionId);
    await db.$transaction([
        db.uploadBatch.deleteMany({where: {sessionId: {in: ids}}}),
        db.refreshCredential.deleteMany({where: {subject: {in: ids}}}),
        db.session.deleteMany({where: {sessionId: {in: ids}}}),
        db.experiment.deleteMany({where: {id: {in: fixtureIds}}}),
        db.participant.deleteMany({where: {pseudonymId: {in: sessions.map(s => s.testId)}}})
    ]);
    await db.$disconnect();
});

test.each([1,2,3,4])('preview, enrollment and saved assignment agree at age %i', async age => {
    const preview = await request(app).post(auth + '/experiment/preview').send({ageYears: age, joinCode: earlyYearsCode}).expect(200);
    const { body } = await register(age).expect(201);
    const tasks = body.experiment.activities.map((a: {activity: string; trials: number}) => [a.activity,a.trials]);
    expect(tasks).toEqual(age < 3 ? [['early_bubbles_v1',2]] :
        [['early_bubbles_v1',3],['early_roll_v1',2],['early_shapes_v1',2]]);
    expect(body.experiment.activities).toEqual(preview.body.activities);
    expect(body.experiment.id).toBe(childCatalog);
    const saved = await db.session.findUniqueOrThrow({where:{sessionId:body.sessionId},include:{consent:true}});
    expect(saved.assignedProtocol).toEqual(body.experiment);
    expect(saved.consent?.guardianConsent).toBe(true);
    expect(saved.participantCategory).toBe('CHILD');
});

test('older ages and invited private studies retain their published protocol', async () => {
    for (const [age, code] of [[5, childCatalog],[17, childCatalog],[18, adultCatalog],[4, privateCode]] as const) {
        const { body } = await register(age, code).expect(201);
        expect(body.experiment.activities).toEqual(standardTasks);
        expect(body.experiment.id).toBe(code);
    }
    await register(4, childCatalog).expect(426);
    await register(5, earlyYearsCode).expect(409);
    await register(0).expect(400);
});

test('under-five enrollment respects consent and child catalog eligibility', async () => {
    await register(3, earlyYearsCode, false).expect(400);
    await db.experiment.update({where:{id:childCatalog},data:{ethicsApprovalRef:null}});
    try {
        await register(3).expect(409);
        await request(app).post(auth+'/experiment/preview').send({ageYears:3,joinCode:earlyYearsCode}).expect(409);
    } finally {
        await db.experiment.update({where:{id:childCatalog},data:{ethicsApprovalRef:'test-fixture'}});
    }
});

test('the assigned activity, observed tap and caregiver skip survive upload and CSV export', async () => {
    const { body } = await register(3).expect(201);
    const path = '/api/v1/sessions/' + body.sessionId;
    const token = 'Bearer ' + body.token;
    const timestamp = Date.now();
    const tap = {eventId:1,activity:'early_bubbles_v1',protocolTrial:1,timestamp,elapsedMs:1200,
        expectedAction:'early_bubbles_v1',detectedAction:'tap_bubble',result:'successful'};
    const skip = {...tap,eventId:2,activity:'early_roll_v1',expectedAction:'finish_trial',
        detectedAction:'activity_skipped',result:'skipped',touchInfo:'source=caregiver'};
    const send = (events: object[], sensorSamples: object[] = []) => request(app).post(path+'/upload')
        .set('Authorization',token).send({batchIndex:0,events,sensorSamples});
    await send([{...tap,activity:'typing'}]).expect(400);
    await send([{...tap,protocolTrial:4}]).expect(400);
    const sample = {activity:tap.activity,timestamp,elapsedMs:1200,accX:0.1};
    await send([tap,skip],[sample]).expect(200);
    await send([tap,skip],[sample]).expect(200);
    await request(app).post(path+'/finalize').set('Authorization',token)
        .send({endTime:new Date().toISOString(),eventCount:2,sensorCount:1}).expect(200);
    const report = await request(app).get('/api/v1/admin/datasets/export.csv').query({session:body.sessionId})
        .set('Authorization','Bearer '+generateAdminToken('test-reader','RESEARCHER')).expect(200);
    expect(report.text.trim().split(/\r?\n/)).toHaveLength(4);
    expect(report.text).toContain('"activity_skipped","skipped"');
    expect(report.text).toContain('"source=caregiver"');
    expect(report.text).toContain('"tap_bubble","successful"');
});
