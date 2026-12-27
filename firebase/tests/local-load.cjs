'use strict';
// Synthetic CampusLinx co-op traffic. Refuse non-local targets and use only the demo project.
const fs = require('node:fs');
const http = require('node:http');
const assert = require('node:assert/strict');
const { initializeTestEnvironment } = require('@firebase/rules-unit-testing');
const { createMockUserToken } = require('@firebase/util');
const { doc, writeBatch, Timestamp } = require('firebase/firestore');
const projectId = 'demo-campuslinx', host = '127.0.0.1', port = 18087;
assert.equal(process.env.FIRESTORE_EMULATOR_HOST, host + ':' + port);
assert.equal(process.env.GCLOUD_PROJECT, projectId);
const base = 'projects/' + projectId + '/databases/(default)/documents';
const agent = new http.Agent({ keepAlive: true, maxSockets: 256, maxFreeSockets: 256 });
const uid = i => 'demoStudent' + i;
function code(i) {
  let suffix = '';
  for(let k=0;k<5;k++){suffix += 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'[i % 32]; i=Math.floor(i/32);}
  return 'LAB' + suffix;
}
function localRequest(path, bearer, write) {
  return new Promise(resolve => {
    const req = http.request({
      host, port, agent, method: write ? 'POST' : 'GET',
      path: '/v1/' + base + path,
      headers: {authorization: 'Bearer ' + bearer, 'content-type':'application/json'}
    }, res => {
      let data='';
      res.setEncoding('utf8');
      res.on('data', chunk => {data+=chunk;});
      res.on('error', () => resolve({status:'connection'}));
      res.on('end', () => {
        try {resolve({status:res.statusCode, data:JSON.parse(data)});}
        catch {resolve({status:'invalid-json'});}
      });
    });
    req.setTimeout(15000, () => req.destroy());
    req.on('error', e => resolve({status:e.code || 'timeout'}));
    req.end(write && JSON.stringify(write));
  });
}
const token = i => createMockUserToken({sub:uid(i),iat:Math.floor(Date.now()/1000)},projectId);
function write(i) {
  return {writes:[{update:{
    name:base + '/codes/' + code(i), fields:{
      uid:{stringValue:uid(i)}, nick:{stringValue:'Student '+i}, colour:{integerValue:String(i%4)}
    }},updateTransforms:[{fieldPath:'at',setToServerValue:'REQUEST_TIME'}]}]};
}
async function seed(env) {
  await env.withSecurityRulesDisabled(async ctx => {
    const db=ctx.firestore();
    const now=Date.now();
    for(let start=0;start<5000;start+=250){
      const batch=writeBatch(db);
      for(let n=start;n<start+250;n++){
        const players={};
        for(let k=0;k<4;k++)players[uid(n*4+k)]={nick:'Student '+(n*4+k),colour:k};
        batch.set(doc(db,'parties','room'+n),{players,creator:uid(n*4),createdAt:Timestamp.now(),skin:0,
            weekStart:new Date(now-259200000).toISOString().slice(0,10),
            weekEnd:new Date(now+259200000).toISOString().slice(0,10),weekEndsAt:Timestamp.fromMillis(now+345600000)});
        if(n<250)batch.set(doc(db,'codes',code(25000+n)),{uid:uid(25000+n),nick:'Friend',colour:0,at:Timestamp.now()});
      }
      await batch.commit();
    }
  });
}
function stats(series) {
  const sorted=series.sort((a,b)=>a-b);
  const at = p => Math.round(sorted[Math.ceil(p*sorted.length)-1]*10)/10;
  return {requests:series.length,p50ms:at(.50),p95ms:at(.95),p99ms:at(.99),maxMs:at(1)};
}
async function phase(users, concurrency, burst=false) {
  let next=0,completed=0,failedUsers=0;
  const queue = Array.from({length:users},(_,i)=>i);
  const errors={},latencies={partyRead:[],friendRead:[],codeWrite:[]},sessions=[];
  const finishedAt=[], started=performance.now();
  async function worker(){
    while(next<users){
      const i=queue[next++], bearer=token(i), start=performance.now();
      let failed=false;
      const room='room'+Math.floor(i/4);
      const peer=25000+(i%250);
      const steps=['partyRead',i%5===0?'codeWrite':'friendRead'];
      for(const step of steps){
        const t=performance.now();
        const r=step==='partyRead'?await localRequest('/parties/'+room,bearer):
          step==='friendRead'?await localRequest('/codes/'+code(peer),bearer):
          await localRequest(':commit',bearer,write(i));
        latencies[step].push(performance.now()-t);
        const ok=r.status===200 && (step==='partyRead'?r.data.fields?.players?.mapValue?.fields?.[uid(i)]:
          step==='friendRead'?r.data.fields?.uid?.stringValue===uid(peer):r.data.writeResults?.length===1);
        if(!ok){
          const reason=step+'_'+r.status;
          errors[reason]=(errors[reason]||0)+1;
          failed=true;
        }
      }
      sessions.push(performance.now()-start);
      finishedAt.push(performance.now()-started);
      if(failed)failedUsers++;
      completed++;
      if(completed%5000===0)console.log('finished',completed,'of',users);
    }
  }
  await Promise.all(Array.from({length:concurrency},worker));
  const seconds=(performance.now()-started)/1000;
  const all=Object.values(latencies).flat();
  const result={users,concurrency,burst,seconds:+seconds.toFixed(2),requestsPerSecond:+(all.length/seconds).toFixed(1),
      failedUsers,errors,overall:stats(all),sessions:stats(sessions)};
  for(const [key,v] of Object.entries(latencies))result[key]=stats(v);
  if(burst)result.completionsFromBarrier=stats(finishedAt);
  console.log(JSON.stringify(result));
  return result;
}
async function main(){
  const env=await initializeTestEnvironment({projectId,firestore:{host,port,rules:fs.readFileSync('firestore.rules','utf8')}});
  try{
    await seed(env);
    assert.equal((await localRequest('/parties/room0',token(0))).status,200);
    assert.equal((await localRequest('/parties/room0',token(5))).status,403);
    assert.equal((await localRequest(':commit',token(0),write(0))).status,200);
    console.log('Membership controls checked');
    // Burst phases place every user in the common queue at t=0. Capture queue-inclusive latency.
    const runs=[];
    const baseline=process.argv.includes('--baseline');
    const matrix=baseline ? [[200,8],[15000,32],[20000,128]] :
      [[200,8],[15000,256,true],[20000,256,true],[20000,64],[20000,64],[20000,64]];
    for(const params of matrix){
      const run=await phase(...params);
      runs.push(run);
      fs.writeFileSync(baseline ? '../artifacts/coop-baseline-run.json' : '../artifacts/coop-retest.json', JSON.stringify(runs,null,2));
      if(run.failedUsers>run.users*.01) throw new Error('Stopping at >1% failures');
    }
  } finally {agent.destroy();await env.cleanup();}
}
main().catch(e=>{console.error(e.message);process.exitCode=1;});
