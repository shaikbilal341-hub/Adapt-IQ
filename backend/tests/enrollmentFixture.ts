import { randomUUID } from 'crypto';
import prisma from '../src/config/database';

export async function registration() {
    const joinCode = randomUUID();
    await prisma.experiment.create({data:{
        joinCode, name:'Integration study', instructions:'', description:'', category:'ADULT',
        capacity:1, randomized:false, practice:false, status:'Active',
        startsAt:new Date(Date.now()-60000),deadline:new Date(Date.now()+60000),endsAt:new Date(Date.now()+120000),
        activities:['typing','portrait_runner','landscape_driving'].map(activity=>({activity,durationSeconds:30,trials:1}))
    }});
    return {joinCode,ageYears:22,consentVersion:'integration-v1',consentAccepted:true};
}
