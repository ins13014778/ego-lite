import {readFileSync} from "node:fs";
import {test} from "node:test";
import assert from "node:assert/strict";
import vm from "node:vm";

function fixture(){
  const src=readFileSync(new URL('../assets/driver.js',import.meta.url),'utf8');
  class Input {
    constructor(id,type){
      Object.assign(this,{name:id,id,type,tagName:'INPUT',localName:'input',isConnected:true});
      this.events=[];
    }
    set value(v){this.v=v;}
    get value(){return this.v||'';}
    getAttribute(){return null;}
    getBoundingClientRect(){return {width:60,height:30};}
    matches(s){return s.includes('input[type=password]')?this.type==='password':s.split(',').includes('input');}
    closest(){return null;}
    dispatchEvent(e){this.events.push(e.type);return true;}
    scrollIntoView(){}
  }
  const window={getComputedStyle:()=>({visibility:'visible',opacity:'1'}),HTMLInputElement:Input,Event};
  const controls=[new Input('city','text'),new Input('password','password')];
  const document={defaultView:window,title:"Fixture",body:{innerText:"abcde"},readyState:'complete',
    createTreeWalker(){let i=0;return {nextNode(){return controls[i++]}};},
    querySelector(sel){return controls.find(e=>'#'+e.id===sel);}
  };
  for(const item of controls)item.ownerDocument=document;
  const execute=vm.runInNewContext('('+src+')',{window,document,location:new URL('https://site.invalid/path?token=dont-export')});
  return {controls,run:(op,params={})=>JSON.parse(JSON.stringify(execute({op,epoch:100,...params})))};
}
test('normal field can be filled and appended, private fields are manual',()=>{
  const {run,controls}=fixture();
  const page=run('snapshot');
  assert.equal(page.elements.length,2);
  const target=page.elements[0].ref;
  assert.equal(page.elements[1].ref,null);
  assert.equal(page.url,'https://site.invalid/path');
  assert.ok(run('fill',{target,value:'郑'}).ok);
  assert.ok(run('type',{target,value:'州'}).ok);
  assert.equal(controls[0].value,'郑州');
  assert.deepEqual(controls[0].events,['input','change','input','change']);
  assert.match(run('fill',{target:'#password',value:'abc'}).error,/HANDOFF/);
  assert.equal(controls[1].value,'');
});
test('removed or relabeled elements cannot reuse a stale ref',()=>{
  const {run,controls}=fixture();
  const target=run('snapshot').elements[0].ref;
  controls[0].name='other';
  assert.match(run('fill',{target,value:'X'}).error,/STALE_REF/);
  controls[0].isConnected=false;
  assert.match(run('click',{target}).error,/STALE_REF/);
});
test('bounded text, waits and invalid calls',()=>{
  const {run}=fixture();
  assert.equal(run('text',{offset:1,limit:2}).text,'bc');
  assert.equal(run('text',{offset:1,limit:2}).more,true);
  assert.equal(run('wait',{text:'abcd'}).ok,true);
  assert.equal(run('wait',{target:'#absent'}).ok,false);
  assert.match(run('fill',{target:'#absent',value:'X'}).error,/NOT_FOUND/);
});
