// Node.js 22+ adapter. Trusted caller scripts run on the host, never inside the Android app.
import { request } from 'node:http';
const token = process.env.ORBIT_TOKEN ?? '';
const port = Number(process.env.ORBIT_PORT || 17890);
let seq=0;
async function rpc(method,params,notification=false) {
  if(!/^[A-Za-z0-9_-]{43}$/.test(token)|| !Number.isInteger(port)||port<1024||port>65535)
    throw Error("Check ORBIT_TOKEN and ORBIT_PORT");
  const id=notification?undefined:++seq;
  const data=Buffer.from(JSON.stringify({jsonrpc:'2.0',id,method,params}));
  if(data.length>32768) throw Error("Request exceeds 32 KiB");
  const headers={'Content-Type':'application/json',Accept:'application/json, text/event-stream',
    Authorization:'Bearer '+token,'Content-Length':data.length};
  if(method!=='initialize')headers['MCP-Protocol-Version']='2025-11-25';
  return new Promise((resolve,reject)=>{
    const req=request({host:'127.0.0.1',port,path:'/mcp',method:'POST',headers,agent:false,
      signal:AbortSignal.timeout(65000)},res=>{
      let text='';res.setEncoding('utf8');res.on('error',reject);
      res.on('data',chunk=>{text+=chunk;if(text.length>1200000)req.destroy(Error("Large response"));});
      res.on('end',()=>{
        try{
          if(res.statusCode===202&&notification)return resolve();
          if(res.statusCode!==200)throw Error("Orbit HTTP "+res.statusCode);
          const reply=JSON.parse(text);
          if(reply.id!==id||reply.error)throw Error(reply.error?.message||"Unexpected response ID");
          resolve(reply.result);
        }catch(e){reject(e);}
      });
    });
    req.on('error',reject);req.end(data);
  });
}
export async function connect(){
  const result=await rpc("initialize",{protocolVersion:"2025-11-25",capabilities:{},
    clientInfo:{name:"orbit-node",version:"0.1.0"}});
  if(result.serverInfo.name!=="orbit-android")throw Error("Unexpected MCP server");
  await rpc("notifications/initialized",{},true);
  return result.serverInfo;
}
export async function call(name,args={}){
  const r=await rpc("tools/call",{name,arguments:args});
  const item=r.content[0];
  if(item.type==="image")return Buffer.from(item.data,"base64");
  const value=JSON.parse(item.text);
  if(r.isError)throw Error(value.error||"Action failed");
  return value;
}
export function useTaskSpace(space=1){
  if(![1,2,3].includes(space))throw Error('Space must be 1, 2 or 3');
  const send=(op,args)=>call(op,{...args,space});
  const page=tab=>{
    if(!Number.isInteger(tab)||tab<1)throw Error("Pass a numeric tab id");
    const run=(op,args)=>send(op,{...args,tab});
    return {
      id:tab, spaceId:space, info:()=>run("info"), activate:()=>run("activate"),
      goto:url=>run("navigate",{url}), reload:()=>run("reload"), back:()=>run("back"), forward:()=>run("forward"),
      waitForLoadState:(timeout=15000)=>run('wait',{timeout}),
      waitForSelector:(target,timeout=15000)=>run('wait',{target,timeout}),
      waitForText:(text,timeout=15000)=>run("wait",{text,timeout}),
      snapshot:(opts={})=>run("snapshot",opts), text:(opts={})=>run("text",opts),
      screenshot:()=>run("screenshot"), click:target=>run("click",{target}),
      dblclick:target=>run('double_click',{target}),hover:target=>run('hover',{target}),
      dragAndDrop:(target,to)=>run('drag',{target,to}), focus:target=>run('focus',{target}),
      fill:(target,value)=>run("fill",{target,value}), type:(target,value)=>run("type",{target,value}),
      selectOption:(target,value)=>run("select",{target,value}),press:(target,key)=>run("press",{target,key}),
      tap:(x,y)=>run("tap",{x,y}),scroll:(dy,dx=0,target)=>run("scroll",{dy,dx,target}),
      close:()=>run("close")
    };
  };
  return {id:space, page, status:()=>send("status"),events:()=>send("events"),
    tabs:async()=> (await send("tabs")).tabs, pages:async()=> (await send("tabs")).tabs.map(t=>page(t.tab)),
    newPage:async (url="https://orbit.invalid/",focus=false)=>page((await send("new_tab",{url,focus})).tab),
    handOff:()=>send("handoff"),finish:()=>send("finish")};
}
