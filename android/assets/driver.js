function (a) {
  'use strict';
  try {
    const op = a.op, cut = (v,n=160)=>String(v||'').replace(/\s+/g,' ').trim().slice(0,n);
    const key = Symbol.for('orbit.refs.v1');
    let state = window[key];
    if (!state || !state.map || state.doc!==document) {
      state=window[key]={map:new Map(),ids:new WeakMap(),next:1,doc:document};
    }
    const visible=e=>{
      const r=e.getBoundingClientRect(), s=e.ownerDocument.defaultView.getComputedStyle(e);
      return r.width>0 && r.height>0 && s.visibility!=='hidden' && s.display!=='none' && s.opacity!=='0';
    };
    const sensitive=e=> !!e && (e.matches('input[type=password],input[type=file],input[type=hidden]') ||
      /pass(word|code)?|pin\b|otp\b|one-time-code|cc-|cardnumber|cvv|secret|token|验证码|密码|银行卡|口令|密钥/i.test(
        [e.type,e.name,e.id,e.autocomplete,e.placeholder,e.getAttribute('aria-label')].join(' ')));
    const role=e=>e.getAttribute('role')||({A:'link',INPUT:e.type||'text',SELECT:'combobox',TEXTAREA:'textbox',BUTTON:'button'}[e.tagName]||e.localName);
    const label=e=>cut(e.getAttribute('aria-label')||e.labels?.[0]?.innerText||e.placeholder||e.title||e.alt||
      (e.matches('input[type=submit],input[type=button]')?e.value:e.innerText)||e.name);
    const id=e=>{
      let n=state.ids.get(e);
      if(!n){n='@'+a.epoch+'-'+(state.next++);state.ids.set(e,n);}
      state.map.set(n,{e,role:role(e),label:label(e)}); return n;
    };
    const target=t=>{
      t=String(t||'').trim();
      if(t.startsWith('@')){
        const item=state.map.get(t);
        if(!item || !item.e.isConnected || item.e.ownerDocument.defaultView==null ||
            item.role!==role(item.e) || item.label!==label(item.e))throw Error('STALE_REF: refresh snapshot');
        return item.e;
      }
      if(t.startsWith('xpath='))return document.evaluate(t.slice(6),document,null,XPathResult.FIRST_ORDERED_NODE_TYPE,null).singleNodeValue;
      if(t.startsWith('text='))return Array.from(document.querySelectorAll('a,button,label,[role],input,summary')).find(e=>visible(e)&&label(e)===t.slice(5));
      if(!t)return null;
      return document.querySelector(t.replace(/^(loc=)?css:/,''));
    };
    if(op==='snapshot'||op==='text'){
      const elements=[], skipped=[], fragments=[];
      let visited=0;
      if(op==='snapshot')state.map.clear();
      function walk(root,depth) {
        if(depth>8 || visited>5000)return;
        if(root.body)fragments.push(root.body.innerText.slice(0,20000));
        const walker=document.createTreeWalker(root,1);
        for(let e=walker.nextNode();e && ++visited<=5000;e=walker.nextNode()){
          if(e.shadowRoot)walk(e.shadowRoot,depth+1);
          if(e.localName==='iframe'){
            try{ if(e.contentDocument)walk(e.contentDocument,depth+1);else skipped.push('cross-origin frame'); }catch{skipped.push('restricted frame');}
          }
          if(op==='text'||elements.length>=180 || !e.matches('button,input,select,textarea,a[href],summary,[role=button],[role=link],[role=checkbox],[role=menuitem],[role=tab],[role=option],[tabindex],[contenteditable=true]')||!visible(e))continue;
          const locked=sensitive(e);
          const el={ref:locked?null:id(e),role:role(e),name:locked?'需手动输入':label(e)};
          if(e.disabled)el.disabled=true;
          if(e.matches('input[type=checkbox],input[type=radio]'))el.checked=e.checked;
          if(e.tagName==='SELECT')el.options=Array.from(e.options).slice(0,40).map(o=>[cut(o.value),cut(o.text)]);
          if(e.tagName==='A' && /^https:/.test(e.href))el.href=cut(e.origin+e.pathname,250);
          elements.push(el);
        }
      }
      walk(document,0);
      const all=fragments.join('\n'),offset=Math.max(0,Number(a.offset)||0),limit=Math.max(1,Math.min(16000,Number(a.limit)||4500));
      return {title:cut(document.title),url:location.origin+location.pathname,text:all.slice(offset,offset+limit),
        more:all.length>offset+limit, elements:op==='snapshot'?elements:undefined, limited:visited>5000||elements.length>=180,framesSkipped:skipped.length};
    }
    if(op==='scroll'){
      let e=a.target?target(a.target):window;
      if(!e)throw Error('NOT_FOUND');
      e.scrollBy({top:Math.max(-9000,Math.min(9000,Number(a.dy)||0)),left:Math.max(-9000,Math.min(9000,Number(a.dx)||0)),behavior:'instant'});
      return {ok:true,y:e===window?scrollY:e.scrollTop};
    }
    if(op==='wait')return {ok:(!a.text || document.body?.innerText.includes(a.text))&&(!a.target || !!target(a.target))&&document.readyState!=='loading'};
    let e=op==='tap'?document.elementFromPoint(Number(a.x),Number(a.y)):target(a.target);
    if(!e)throw Error('NOT_FOUND: refresh snapshot');
    if(!visible(e)||e.disabled||e.getAttribute('aria-disabled')==='true')throw Error('NOT_ACTIONABLE');
    if(sensitive(e)||e.closest('label')?.control&&sensitive(e.closest('label').control))throw Error('HANDOFF: private field');
    if(/支付|付款|下单|删除|确认购买|转账|授权登录|发送消息|\b(pay|purchase|delete|transfer|place order|authorize)\b/i.test(label(e)) && !['hover','focus'].includes(op))throw Error('HANDOFF: confirm manually on device');
    const w=e.ownerDocument.defaultView;
    e.scrollIntoView({block:'center',inline:'nearest',behavior:'instant'});
    const fire=kind=>e.dispatchEvent(new w.Event(kind,{bubbles:true,composed:true}));
    function mouse(kind,el=e){el.dispatchEvent(new w.MouseEvent(kind,{bubbles:true,cancelable:true,view:w}));}
    if(op==='click'||op==='tap'||op==='double_click'){
      e.click();
      if(op==='double_click'&&e.isConnected){e.click();mouse('dblclick');}
    }else if(op==='focus'){ e.focus(); }
    else if(op==='hover'){mouse('mouseover');mouse('mouseenter');mouse('mousemove');}
    else if(op==='drag'){
      const end=target(a.to);if(!end||sensitive(end)||!visible(end))throw Error('NO_DESTINATION');
      const dataTransfer=new w.DataTransfer();
      for(const [el,kind] of [[e,'dragstart'],[end,'dragenter'],[end,'dragover'],[end,'drop'],[e,'dragend']])
        el.dispatchEvent(new w.DragEvent(kind,{bubbles:true,cancelable:true,dataTransfer}));
    }else if(op==='press'){
      const k=String(a.key||'');
      if(!['Enter','Tab','Escape','ArrowDown','ArrowUp','ArrowLeft','ArrowRight','Backspace',' '].includes(k))throw Error('Bad key');
      e.focus();
      const press=kind=>e.dispatchEvent(new w.KeyboardEvent(kind,{key:k,bubbles:true,cancelable:true}));
      if(press('keydown')&&k==='Enter'&&e.form&&e.tagName==='INPUT')e.form.requestSubmit();
      press('keyup');
    }else if(op==='fill'||op==='type'||op==='select'){
      if(e.readOnly||typeof a.value!=='string')throw Error('Value required');
      const val=String(a.value).slice(0,6000);
      if(op==='select'&&e.tagName==='SELECT'){
        const option=[...e.options].find(o=>o.value===val||o.text===val);
        if(!option||option.disabled)throw Error('No matching option');
        e.value=option.value;
      }else if(e.isContentEditable){
        e.textContent=(op==='type'?e.textContent:'')+val;
      }else if(e.matches('input,textarea')){
        const proto=e.tagName==='INPUT'?w.HTMLInputElement.prototype:w.HTMLTextAreaElement.prototype;
        Object.getOwnPropertyDescriptor(proto,'value').set.call(e,(op==='type'?e.value:'')+val);
      }else throw Error('Not editable');
      fire('input');fire('change');
    }else throw Error('Unknown action');
    return {ok:true};
  }catch(err){return {error:String(err.message||err).slice(0,220)}}
}
