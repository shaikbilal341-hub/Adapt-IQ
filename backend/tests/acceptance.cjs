// Run from backend/ after npm run build against a migrated disposable database.
const assert = require('node:assert/strict');
const { fork } = require('node:child_process');
const { once } = require('node:events');
const { randomUUID, createHash, createHmac, randomBytes } = require('node:crypto');
const { setTimeout: delay } = require('node:timers/promises');
const bcrypt = require('bcrypt');
const { PrismaClient } = require('@prisma/client');

const url = new URL(process.env.DATABASE_URL);
assert(url.pathname.endsWith('_test') && ['localhost', '127.0.0.1'].includes(url.hostname));
const db = new PrismaClient();
const port = 41837;
const origin = 'http://127.0.0.1:' + port;
let server;
async function start() {
    server = fork('dist/server.js', [], {env: {...process.env, NODE_ENV: 'production', PORT: String(port)}});
    for (let i = 0; i < 100; ++i) {
        if (server.exitCode !== null) throw new Error('Server startup failed');
        if (await fetch(origin + '/health/ready').then(r => r.ok).catch(() => false)) return;
        await delay(100);
    }
    throw new Error('Server readiness timeout');
}
async function stop() {
    if (server && server.exitCode === null && !server.signalCode) {
        const ended = once(server, 'exit');
        server.kill();
        await ended;
    }
}
async function api(path, token, body, method = body ? 'POST' : 'GET', expected) {
    const headers = {'Content-Type':'application/json'};
    if (token) headers.Authorization = 'Bearer ' + token;
    const result = await fetch(origin + '/api/v1/' + path, {method, headers, body: JSON.stringify(body)});
    const text = await result.text();
    assert(expected ? result.status === expected : result.ok, path + ' ' + result.status + ' ' + text.slice(0,160));
    return result.headers.get('content-type')?.includes('json') ? JSON.parse(text) : text;
}
async function run() {
    const password = randomUUID();
    const email = randomUUID() + '@example.invalid';
    await db.adminUser.create({data:{email, passwordHash:await bcrypt.hash(password,12), role:'RESEARCHER'}});
    await start();
    const {token} = await api('auth/admin/login', null, {email,password});
    const baseline = await api('admin/dashboard',token);
    const activities = ['typing','scrolling'].map(activity=>({activity, durationSeconds:150, trials:1}));
    const {id,joinCode} = await api('experiments',token,{
        name:'Synthetic verification',description:'Synthetic only',instructions:'Test',category:'ADULT',
        randomized:false,practice:false,capacity:3,activities,
        startsAt:new Date(Date.now()-600000),deadline:new Date(Date.now()+600000),endsAt:new Date(Date.now()+700000)
    });
    await api('experiments/'+id+'/status', token, {status:'Active'}, 'PATCH');
    const startTime = Date.now()-300000;
    const clients = await Promise.all([1,2,3].map(async n=>{
        const deviceModel = 'Synthetic '+n;
        const session = await api('auth/participant/session/start',null,{
            ageYears:20+n,consentAccepted:true,consentVersion:'test-only',joinCode,deviceModel
        });
        assert.equal(session.experiment.id,id);
        const {sessionId,testId,token} = session;
        const challenge = randomBytes(32).toString('hex');
        const {proof} = await api('auth/participant/server-proof',null,{sessionId, challenge});
        const digest = createHash('sha256').update(session.refreshToken).digest();
        assert.equal(proof,createHmac('sha256',digest)
            .update(['adaptiq-v1',new URL(origin).host,sessionId,challenge].join('|')).digest('base64'));
        await api('sessions',token,{sessionId,testId,startTime:new Date(startTime),deviceModel,availableSensors:'accelerometer'});
        const batches = Array.from({length:6},(_, batchIndex)=>{
            const {activity}=activities[Math.floor(batchIndex/3)];
            const sensorSamples=Array.from({length:500},(_,i)=>{
                const elapsedMs=(batchIndex*500+i)*100;
                return {activity,protocolTrial:1,elapsedMs,timestamp:startTime+elapsedMs,accX:n,accY:0,accZ:0,accMagnitude:n};
            });
            const {timestamp,elapsedMs}=sensorSamples[0];
            const events=[{eventId:batchIndex+1,activity,elapsedMs,timestamp,expectedAction:'test',detectedAction:'test',result:'success',protocolTrial:1}];
            return {batchIndex,sensorSamples,events};
        });
        return {sessionId,testId,token,batches,path:'sessions/'+sessionId};
    }));
    assert.equal(new Set(clients.map(c=>c.testId)).size,3);
    const send = async (client,batch) => {
        const receipt=await api(client.path+'/upload',client.token,batch);
        assert.equal(receipt.sensorsProcessed,batch.sensorSamples.length);
        return receipt.sensorsProcessed;
    };
    await api(clients[0].path+'/upload',clients[1].token,clients[1].batches[0],'POST',403);
    const first = clients[0];
    await api(first.path+'/upload',first.token,{batchIndex:0,sensorSamples:[{activity:'unassigned',timestamp:startTime,elapsedMs:0}]},'POST',400);
    // Client three holds its queue offline while the others send half their records.
    const deliver = async (client,batches)=>{
        for (const batch of batches) await send(client,batch);
    };
    await Promise.all(clients.slice(0,2).map(c=>deliver(c,c.batches.slice(0,3))));
    assert.equal((await api('admin/dashboard',token)).samples-baseline.samples,3000);
    await api(first.path+'/upload',first.token,{...first.batches[0],events:[]},'POST',409);
    await api(first.path+'/finalize',first.token,{endTime:new Date(),sensorCount:3000,eventCount:6},'POST',409);
    await stop();
    await start();
    await Promise.all(clients.map((c,index)=>deliver(c,c.batches.slice(index===2?0:3))));
    await Promise.all(clients.map(c=>send(c,c.batches[0])));
    for (const c of clients) {
        await api(c.path+'/finalize',c.token,{endTime:new Date(),sensorCount:3000,eventCount:6});
        const session = await db.session.findUniqueOrThrow({where:{sessionId:c.sessionId},include:{_count:{select:{sensorSamples:true,events:true}}}});
        assert.equal(session._count.sensorSamples,3000);
        assert.equal(session._count.events,6);
        assert.equal(session.testId,c.testId);
    }
    const dashboard=await api('admin/dashboard',token);
    assert.equal(dashboard.samples-baseline.samples,9000);
    assert.equal(dashboard.events-baseline.events,18);
    assert.equal(dashboard.completed-baseline.completed,3);
    const preview = await api('admin/datasets/preview?experiment='+id+'&kind=sensor&activity=typing',token);
    assert.equal(preview.rows.length,20);
    assert(preview.hasMore);
    assert(preview.rows.every(row=>row[preview.columns.indexOf('activity')]==='typing'));
    const csv=await api('admin/datasets/export.csv?experiment='+id,token);
    const rows=csv.trimEnd().split('\r\n').slice(1);
    assert.equal(rows.length,9018);
    for (const c of clients) {
        const prefix = new RegExp('^"sensor","[^"]+","'+c.testId+'","'+c.sessionId+'","'+id+'"');
        assert.equal(rows.filter(row=>prefix.test(row)).length,3000);
    }
    console.log('PASS: three clients, 18 batches, three retries, restart, deferred queue, 9000 samples and 18 events reconciled.');
}
run().catch(e=>{console.error(e);process.exitCode=1;}).finally(async()=>{await stop();await db.$disconnect();});
