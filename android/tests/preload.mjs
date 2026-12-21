import assert from "node:assert/strict";
const task=await createTaskSpace('demo',{profileId:1});
try{
  const page=task.page('p1');
  await page.goto('https://orbit.invalid/demo');
  await page.waitForSelector('#name',20000);
  await page.fill('#name','洛阳');
  await page.click('#make');
  await page.waitForText('洛阳 · 一天行程');
  assert.equal((await task.pages()).length,1);
  cliLog('TaskSpace helper verified');
}finally{await task.finish();}
