import {api,h,icon,moment,session} from './ui.js';
import {bindChatWindow} from './chat-window.js';

const roles = {student:'学生',teacher:'教师',admin:'学校管理员',platform:'总管理员',assistant:'AI 助手'};
const groups = [['fixed','固定联系人'],['conversations','教务沟通'],['friends','好友']];
const resizeEdges = ['n','e','s','w','ne','sw','nw'];
const escapePath = encodeURIComponent;
function messageId() {
  const bytes=crypto.getRandomValues(new Uint8Array(16));
  bytes[6]=(bytes[6]&15)|64;
  bytes[8]=(bytes[8]&63)|128;
  const hex=Array.from(bytes,byte=>byte.toString(16).padStart(2,'0')).join('');
  return [hex.slice(0,8),hex.slice(8,12),hex.slice(12,16),hex.slice(16,20),hex.slice(20)].join('-');
}
const bubble = '<span class="campus-chat-symbol" aria-hidden="true"><i></i><i></i><i></i></span>';

function identity(contact) {
  const code = contact.code && (contact.role==='teacher'?'教师号 ':'学号 ') + contact.code;
  return [code,contact.grade,contact.cohort,contact.program].filter(Boolean).join(' · ');
}

function contactDetails(contact) {
  const role = roles[contact.role];
  return [role!==contact.name && role,identity(contact)].filter(Boolean).join(' · ');
}

function face(contact) {
  const mark = contact.role==='assistant'?icon('spark'):contact.role==='platform'||contact.role==='admin'?icon('people'):
    h(Array.from(contact.name||'?')[0]);
  return `<span class="campus-chat-face" data-role="${h(contact.role)}" aria-hidden="true">${mark}</span>`;
}

const time = value => moment(value).slice(5);
const totalUnread = data=>data.contacts.reduce((sum,c)=>sum+c.unread,0)+data.requests.filter(r=>r.direction==='incoming').length;
const count = value=>value>99?'99+':String(value);

export function mountChat(host,{platform=false}={}) {
  if(!host)return ()=>{};
  const base=platform?'/platform/chat':'/chat';
  const abort=new AbortController();
  const request=(path='',body)=>api(base+path,{body,signal:abort.signal});
  const drafts=new Map();
  const sending=new Set();
  const readPositions=new Map();
  let inbox={contacts:[],requests:[]}, loaded=false, thread=null, tab='contacts', query='', results=[];
  let visibleList='';
  let searchTimer, searchRequest, searching=false, searchFailed=false, composing=false;
  let inboxEpoch=0, lastBackgroundCheck=0, active=true;

  host.innerHTML=`<button class="campus-chat-launch" type="button" aria-label="打开校园聊天" aria-haspopup="dialog"
    aria-controls="campus-chat-dialog" data-chat-launch>${bubble}<span class="campus-chat-count" data-chat-count hidden></span></button>
    <dialog id="campus-chat-dialog" class="campus-chat" aria-labelledby="campus-chat-title">
      <header class="campus-chat-top"><div class="campus-chat-brand">${bubble}<h2 id="campus-chat-title">校园聊天</h2></div>
        <div class="campus-chat-tools"><button type="button" aria-label="最大化聊天窗口" title="最大化聊天窗口" aria-pressed="false" data-chat-expand>□</button>
          <button type="button" aria-label="关闭聊天" title="关闭聊天" data-chat-close>×</button></div></header>
      <div class="campus-chat-workspace">
        <aside class="campus-chat-sidebar" aria-label="联系人">
          <div class="campus-chat-search" role="search">${icon('search')}<input type="search" maxlength="80" autocomplete="off" enterkeyhint="search"
            aria-label="${platform?'搜索学校':'搜索同校联系人'}" aria-controls="campus-chat-contacts"
            placeholder="${platform?'搜索学校':'搜索姓名或编号'}" data-chat-search>
            <button type="button" aria-label="清空搜索" title="清空搜索" data-chat-clear hidden>×</button></div>
          <nav class="campus-chat-tabs" aria-label="聊天列表">
            <button type="button" data-chat-tab="contacts" aria-pressed="true">联系人</button>
            ${platform?'':'<button type="button" data-chat-tab="requests" aria-pressed="false">好友申请<span data-request-count hidden></span></button>'}
          </nav>
          <div id="campus-chat-contacts" class="campus-chat-list" data-chat-list></div>
        </aside>
        <section class="campus-chat-room" aria-label="会话" data-chat-room>
          <div class="campus-chat-placeholder"><span>${bubble}</span><p>选择一个联系人，开始聊天</p></div>
        </section>
      </div>
      <p class="campus-chat-status" role="status" data-chat-status hidden></p>
      ${resizeEdges.map(edge=>`<span class="campus-chat-resize" data-chat-resize="${edge}" aria-hidden="true"></span>`).join('')}
      <button type="button" class="campus-chat-resize" data-chat-resize="se" title="拖动调整窗口大小" aria-label="用方向键调整聊天窗口大小"></button>
    </dialog>`;

  const panel=host.querySelector('dialog');
  const launcher=host.querySelector('[data-chat-launch]');
  const badge=host.querySelector('[data-chat-count]');
  const list=host.querySelector('[data-chat-list]');
  const room=host.querySelector('[data-chat-room]');
  const search=host.querySelector('[data-chat-search]');
  const clear=host.querySelector('[data-chat-clear]');
  const status=host.querySelector('[data-chat-status]');
  const compact=matchMedia('(max-width: 680px)');
  const messageUrl=peer=>'/messages/'+escapePath(peer);
  bindChatWindow(panel,compact,abort.signal);

  function notice(message='',failure=false) {
    status.hidden=!message;
    status.textContent=message;
    status.dataset.failure=String(failure);
  }

  function paintBadge() {
    const total=totalUnread(inbox);
    badge.hidden=!total;
    badge.textContent=count(total);
    launcher.setAttribute('aria-label',total?'打开校园聊天，'+total+' 条新消息':'打开校园聊天');
    const pending=panel.querySelector('[data-request-count]');
    if(pending){
      const incoming=inbox.requests.filter(r=>r.direction==='incoming').length;
      pending.hidden=!incoming;
      pending.textContent=count(incoming);
    }
  }

  function contactRow(contact) {
    const activeThread=thread?.peer===contact.id;
    const label=contact.preview || contactDetails(contact);
    return `<button class="campus-chat-contact" type="button" data-chat-peer="${h(contact.id)}" aria-current="${activeThread}">
      ${face(contact)}<span class="campus-chat-contact-content"><b>${h(contact.name)}</b>${label?`<small>${h(label)}</small>`:''}</span>
      <span class="campus-chat-contact-meta">${contact.updated?`<small>${h(time(contact.updated))}</small>`:''}
      ${contact.unread?`<span class="campus-chat-unread">${count(contact.unread)}</span>`:''}</span></button>`;
  }

  function action(peer,kind,label,css='') {
    return `<button class="campus-chat-action ${css}" type="button" data-chat-action="${kind}" data-person="${h(peer)}">${h(label)}</button>`;
  }

  function personRow(person,buttons) {
    const details=identity(person);
    return `<article class="campus-chat-person">${face(person)}<div>
      <b>${h(person.name)}</b> <span class="campus-chat-role" data-role="${h(person.role)}">${h(roles[person.role])}</span>
      ${details?`<small>${h(details)}</small>`:''}<div class="campus-chat-person-actions">${buttons}</div></div></article>`;
  }

  function displayList(html) {
    if(html===visibleList)return;
    list.innerHTML=html;
    visibleList=html;
  }

  function paintList() {
    panel.querySelectorAll('[data-chat-tab]').forEach(button=>button.setAttribute('aria-pressed',String(button.dataset.chatTab===tab)));
    const waiting=tab==='contacts'&&searching;
    list.inert=waiting;
    list.setAttribute('aria-busy',String(waiting));
    if(waiting)return;
    if(tab==='requests'){
      displayList(inbox.requests.map(person=>personRow(person,person.direction==='incoming'
        ? action(person.id,'accept','接受','primary')+action(person.id,'decline','拒绝')
        : '<small>等待对方接受</small>'+action(person.id,'cancel','撤回'))).join('')||
        '<p class="campus-chat-empty">暂无好友申请</p>');
      return;
    }
    if(query && !platform){
      displayList(searchFailed?'<p class="campus-chat-empty" role="status">搜索失败，按回车重试</p>':
        results.map(person=>{
          let buttons=action(person.id,'request','加好友','primary');
          if(person.relationship==='outgoing')buttons='<small>申请已发送</small>';
          if(person.relationship==='incoming')buttons=action(person.id,'accept','接受申请','primary');
          if(person.relationship==='accepted')buttons=action(person.id,'open','发消息','primary');
          return personRow(person,buttons);
        }).join('')||'<p class="campus-chat-empty">未找到匹配的同校师生</p>');
      return;
    }
    const matched=inbox.contacts.filter(c=>!query||c.name.toLowerCase().includes(query.toLowerCase()));
    displayList(groups.map(([key,title])=>{
      const rows=matched.filter(c=>c.group===key);
      const heading=platform&&key==='conversations'?'各校管理员':title;
      return rows.length?`<section class="campus-chat-contact-group"><h3>${heading}</h3>${rows.map(contactRow).join('')}</section>`:'';
    }).join('') || `<p class="campus-chat-empty">${query?'未找到匹配的学校':loaded?'暂无联系人':'正在加载联系人…'}</p>`);
  }

  async function refreshInbox(showError=false) {
    const epoch=++inboxEpoch;
    try {
      const fresh=await request();
      if(!active||epoch!==inboxEpoch)return;
      inbox=fresh;
      loaded=true;
      paintBadge();
      if(panel.open)paintList();
      return fresh;
    } catch(err) {
      if(active&&showError)notice(err.message,true);
    }
  }

  function cancelSearch() {
    clearTimeout(searchTimer);
    searchRequest?.abort();
    searchRequest=null;
  }

  async function findPeople() {
    cancelSearch();
    if(platform||!query||composing)return;
    const current=new AbortController();
    searchRequest=current;
    searching=true;
    paintList();
    try {
      const people=await api(base+'/directory?q='+encodeURIComponent(query),{signal:current.signal});
      if(searchRequest!==current)return;
      results=people;
      searchFailed=false;
    } catch {
      if(searchRequest===current)searchFailed=true;
    } finally {
      if(searchRequest===current){
        searchRequest=null;
        searching=false;
        paintList();
        if(tab==='contacts')list.scrollTop=0;
      }
    }
  }

  function updateSearch(restart=false) {
    clear.hidden=!search.value;
    const value=search.value.trim();
    if(!restart&&tab==='contacts'&&value===query)return;
    cancelSearch();
    query=value;
    tab='contacts';
    searching=Boolean(query&&!platform);
    searchFailed=false;
    paintList();
    if(searching)searchTimer=setTimeout(findPeople,160);
    else list.scrollTop=0;
  }

  function clearSearch() {
    search.value='';
    composing=false;
    updateSearch();
    search.focus({preventScroll:true});
  }

  function drawRoom(contact) {
    const details=contactDetails(contact);
    room.innerHTML=`<header class="campus-chat-room-head">
      <button class="campus-chat-back" type="button" aria-label="返回联系人" data-chat-back>${icon('back')}</button>
      ${face(contact)}<div><h3>${h(contact.name)}</h3>${details?`<small>${h(details)}</small>`:''}</div></header>
      <div class="campus-chat-messages" data-chat-messages aria-label="消息记录" role="log" aria-live="polite">
        <button class="campus-chat-older" type="button" data-chat-older hidden>查看更早消息</button>
        <div data-chat-bubbles></div></div>
      <form class="campus-chat-compose" data-chat-compose>
        <textarea name="body" aria-label="输入消息" placeholder="输入消息" maxlength="2000" rows="2" required></textarea>
        <div><small>Enter 发送 · Shift + Enter 换行</small>
          <button class="button primary" type="submit">发送</button></div></form>`;
    const composer=room.querySelector('[data-chat-compose]');
    const input=composer.elements.body;
    input.value=drafts.get(contact.id)?.body||'';
    composer.querySelector('[type=submit]').disabled=sending.has(contact.id);
    input.addEventListener('input',()=>{
      drafts.set(contact.id,{body:input.value,nonce:messageId()});
      notice();
    });
    input.addEventListener('keydown',event=>{
      if(event.key==='Enter' && !event.shiftKey && !event.isComposing && event.keyCode!==229){
        event.preventDefault();
        if(!sending.has(contact.id))composer.requestSubmit();
      }
    });
    composer.addEventListener('submit',event=>{
      event.preventDefault();
      sendMessage(contact.id,input.value);
    });
  }

  function drawMessages(current,position) {
    if(thread!==current||!panel.open)return;
    const log=room.querySelector('[data-chat-messages]');
    const nearEnd=log.scrollHeight-log.scrollTop-log.clientHeight<85;
    const previous=log.scrollHeight;
    const scroll=log.scrollTop;
    room.querySelector('[data-chat-older]').hidden=!current.older;
    const target=room.querySelector('[data-chat-bubbles]');
    const msgs=[...current.messages.values()].sort((a,b)=>a.id-b.id);
    target.innerHTML=msgs.map(message=>`<article class="campus-chat-message" data-mine="${message.mine}">
      <small>${h(message.mine?'我':current.contact.name)} · ${h(time(message.created))}</small>
      <p>${h(message.body)}</p></article>`).join('');
    if(!msgs.length){
      const suggestions=session.user?.role==='teacher'?['有哪些待批作业','下节课在哪里上']:['有哪些待交作业','下节课什么时候上'];
      target.innerHTML=current.peer==='assistant'
        ? `<div class="campus-chat-empty-thread"><b>有什么想问我？</b><div>${suggestions.map(s=>`<button type="button" class="campus-chat-action" data-chat-prompt="${h(s)}">${h(s)}</button>`).join('')}</div></div>`
        : `<p class="campus-chat-empty">给 ${h(current.contact.name)} 发一条消息</p>`;
    }
    if(position==='older')log.scrollTop=scroll+log.scrollHeight-previous;
    else if(position==='end'||nearEnd)log.scrollTop=log.scrollHeight;
  }

  async function readLatest(current) {
    const last=current.last;
    if(!last||document.hidden||thread!==current||!panel.open||last<=(readPositions.get(current.peer)||0))return;
    readPositions.set(current.peer,last);
    try {
      await request(messageUrl(current.peer)+'/read',{through:last});
      if(!active||thread!==current)return;
      const contact=inbox.contacts.find(c=>c.id===current.peer);
      if(contact)contact.unread=0;
      paintBadge();
      paintList();
    } catch {
      if(readPositions.get(current.peer)===last)readPositions.delete(current.peer);
    }
  }

  async function loadMessages(current,mode='latest',showError=false) {
    if(!current||current.loading)return;
    current.loading=true;
    try {
      const ids=[...current.messages.keys()];
      const before=mode==='older'&&ids.length?Math.min(...ids):0;
      const queryString=before?'?before='+before:current.last?'?after='+current.last:'';
      let page=await request(messageUrl(current.peer)+queryString);
      if(!active||thread!==current||!panel.open)return;
      if(before||!current.last)current.older=page.more;
      let added=false;
      for(let i=0;i<4;i++){
        for(const message of page.messages){
          current.messages.set(message.id,message);
          current.last=Math.max(current.last,message.id);
          added=true;
        }
        if(before||!queryString.includes('after=')||!page.more||!page.messages.length)break;
        page=await request(messageUrl(current.peer)+'?after='+current.last);
        if(!active||thread!==current||!panel.open)return;
      }
      if(added||showError)drawMessages(current,before?'older':mode);
      await readLatest(current);
    } catch(err) {
      if(active&&thread===current&&showError)notice(err.message,true);
    } finally {current.loading=false;}
  }

  function openThread(peer,discovered) {
    const contact=inbox.contacts.find(c=>c.id===peer)||discovered;
    if(!contact)return;
    panel.dataset.thread='true';
    if(thread?.peer===peer){
      if(compact.matches)room.querySelector('[data-chat-back]').focus({preventScroll:true});
      return;
    }
    thread={peer,contact,messages:new Map(),last:0,older:false,loading:false};
    notice();
    paintList();
    drawRoom(contact);
    if(compact.matches)room.querySelector('[data-chat-back]').focus({preventScroll:true});
    loadMessages(thread,'end',true);
  }

  async function sendMessage(peer,value) {
    const body=value.trim();
    if(!body||sending.has(peer))return;
    const saved=drafts.get(peer);
    const draft=saved?.body.trim()===body?saved:{body:value,nonce:messageId()};
    drafts.set(peer,draft);
    sending.add(peer);
    const composer=room.querySelector('[data-chat-compose]');
    const send=composer?.querySelector('[type=submit]');
    if(send){send.disabled=true;send.textContent=peer==='assistant'?'回复中…':'发送中…';}
    notice();
    try {
      await request(messageUrl(peer),{body,nonce:draft.nonce});
      if(!active)return;
      if(drafts.get(peer)===draft){
        drafts.delete(peer);
        if(thread?.peer===peer)room.querySelector('textarea').value='';
      }
      if(thread?.peer===peer)await loadMessages(thread,'end',true);
      await refreshInbox();
    } catch(err) {
      if(active&&thread?.peer===peer)notice(err.message,true);
    } finally {
      sending.delete(peer);
      if(active&&thread?.peer===peer){
        const button=room.querySelector('[type=submit]');
        button.disabled=false;button.textContent='发送';
      }
    }
  }

  async function handleAction(button) {
    const peer=button.dataset.person, kind=button.dataset.chatAction;
    if(kind==='open'){
      const discovered=results.find(person=>person.id===peer&&person.relationship==='accepted');
      if(active)openThread(peer,discovered);
      return;
    }
    button.disabled=true;
    notice();
    try {
      const updated=await request('/requests/'+escapePath(peer),{action:kind});
      if(!active)return;
      const labels={request:'好友申请已发送',accept:'已成为好友',decline:'已拒绝申请',cancel:'已撤回申请'};
      notice(labels[kind]);
      const result=results.find(person=>person.id===peer);
      if(result){result.relationship=updated.relationship;paintList();}
      await refreshInbox(true);
    } catch(err) {if(active)notice(err.message,true);}
    finally {button.disabled=false;}
  }

  search.addEventListener('compositionstart',()=>{composing=true;cancelSearch();});
  search.addEventListener('compositionend',()=>{composing=false;updateSearch(searching);});
  search.addEventListener('input',event=>{
    clear.hidden=!search.value;
    if(!composing&&!event.isComposing)updateSearch();
  });
  search.addEventListener('keydown',event=>{
    if(composing||event.isComposing||event.keyCode===229)return;
    if(event.key==='Escape'&&search.value){event.preventDefault();clearSearch();}
    if(event.key==='Enter'&&(searching||searchFailed)){event.preventDefault();findPeople();}
  });
  clear.addEventListener('click',clearSearch);
  panel.addEventListener('click',event=>{
    const target=event.target.closest?.('button');
    if(!target)return;
    if(target.hasAttribute('data-chat-close'))panel.close();
    if(target.hasAttribute('data-chat-back')){
      panel.dataset.thread='false';
      panel.querySelector('[data-chat-tab="contacts"]').focus({preventScroll:true});
    }
    if(target.dataset.chatTab){tab=target.dataset.chatTab;paintList();}
    if(target.dataset.chatPeer)openThread(target.dataset.chatPeer);
    if(target.dataset.chatAction)handleAction(target);
    if(target.hasAttribute('data-chat-older'))loadMessages(thread,'older',true);
    if(target.dataset.chatPrompt){
      const input=room.querySelector('textarea');
      input.value=target.dataset.chatPrompt;
      sendMessage(thread.peer,input.value);
    }
  });
  launcher.addEventListener('click',async()=>{
    panel.showModal();
    paintList();
    if(thread)loadMessages(thread);
    else if(!compact.matches && inbox.contacts.length)openThread(inbox.contacts[0].id);
    const data=await refreshInbox(true);
    if(active&&panel.open&&!thread&&!compact.matches&&data?.contacts.length){
      openThread(data.contacts[0].id);
    }
  });
  panel.addEventListener('close',()=>{if(active){notice();launcher.focus();}});
  paintBadge();
  refreshInbox();
  const timer=setInterval(()=>{
    if(document.hidden)return;
    if(panel.open){
      refreshInbox();
      loadMessages(thread);
    }else if(Date.now()-lastBackgroundCheck>=15000){
      lastBackgroundCheck=Date.now();
      refreshInbox();
    }
  },3000);
  return ()=>{
    active=false;
    clearInterval(timer);
    cancelSearch();
    abort.abort();
    if(panel.open)panel.close();
  };
}
