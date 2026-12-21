/** Optional helpers for trusted local Node scripts. Fixed Android profiles are explicit. */
import {connect,useTaskSpace} from './orbit.mjs';
import {setTimeout as delay} from 'node:timers/promises';

export async function createTaskSpace(name, {profileId=2}={}) {
  const task=useTaskSpace(Number(profileId));
  const status=await task.status();
  if(status.paused) throw Error('USER_CONTROL: resume this profile on the phone');
  const pages=new Map();
  let next=1;
  async function newPage(url,focus=false){
    const page=await task.newPage(url,focus);
    const label='p'+next++;
    Object.assign(page, {
      label, openedBy:'agent', targetId:String(page.id),
      url:async()=> (await page.info()).url,
      title:async()=> (await page.info()).title,
      waitForTimeout:ms=>delay(Math.min(Math.max(ms,0),20000)),
    });
    const close=page.close;
    page.close=async()=>{const result=await close();pages.delete(label);return result;};
    pages.set(label,page);
    return page;
  }
  const first=await newPage();
  try { await first.waitForLoadState(20000); }
  catch(error){ await first.close().catch(()=>{}); throw error; }
  return {
    name,spaceId:task.id, newPage,
    page(label){if(!pages.has(label))throw Error("Unknown local page "+label);return pages.get(label);},
    pages:async()=>[...pages.values()],tabs:task.tabs,
    handOff:task.handOff,
    async waitForControl({timeout=30000}={}){
      const end=Date.now()+timeout;
      while(Date.now()<end){if(!(await task.status()).paused)return;await delay(600);}
      throw Error('Still under phone control');
    },
    async finish({keep=[]}={}){
      const retained=[].concat(keep).map(v=>typeof v==='string'?v:v.label);
      for(const [label,page] of pages) if(!retained.includes(label))await page.close();
      return [...pages.keys()];
    }
  };
}
await connect();
Object.assign(globalThis,{createTaskSpace,useTaskSpace,cliLog:console.log});
