import {connect,useTaskSpace} from '../orbit.mjs';
import assert from 'node:assert/strict';
console.log(await connect());
const task=useTaskSpace(Number(process.env.TEST_SPACE||2));
const page=await task.newPage('https://orbit.invalid/demo');
try{
  await page.waitForSelector('#name',20000);
  const snap=await page.snapshot();
  const ref=snap.elements.find(e=>e.name==='旅行目的地').ref;
  await page.fill(ref,'洛阳');
  await page.selectOption('#days','3');
  await page.click('#make');
  await page.waitForText('洛阳 · 三天行程');
  assert.match((await page.text()).text,/洛阳 · 三天行程/);
  const img=await page.screenshot();
  assert.equal(img[0],255);assert.equal(img[1],216);
  console.log('Node page API, snapshot, actions, text and JPEG OK');
}finally{await page.close();}
