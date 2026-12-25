import {api, empty, error, field, go, h, modal, moment, post, toast} from '../ui.js';

export function historyRows(conversations,route,current) {
  return conversations.map(item => {
    const id=encodeURIComponent(item.id);
    return `<div class="ai-history-row" data-ai-conversation="${h(item.id)}">
      <a class="list-item ai-history-item" href="${route}/${id}" ${item.id===current?'aria-current="page"':''}>
        <span class="item-copy"><b title="${h(item.title)}">${h(item.title)}</b>
          <small>${item.pinned?'<span class="ai-pin-indicator">置顶</span> ':''}${h(moment(item.updated))}</small></span>
      </a>
      <button type="button" class="ai-history-menu-toggle" data-ai-menu-toggle aria-label="${h(item.title)} 的会话操作"
        aria-expanded="false" aria-controls="ai-menu-${id}">⋯</button>
      <div class="ai-history-menu" id="ai-menu-${id}" hidden>
        <button type="button" data-ai-action="rename">重命名</button>
        <button type="button" data-ai-action="pin">${item.pinned?'取消置顶':'置顶'}</button>
        <button type="button" class="ai-history-delete" data-ai-action="delete">删除</button>
      </div>
    </div>`;
  }).join('') || empty('暂无会话');
}

export function mountHistory(list,conversations,route,current,query,onTitleChange) {
  let items=conversations, busy=false, managing=false;
  function closeMenus() {
    list.querySelectorAll('[data-ai-menu-toggle][aria-expanded="true"]').forEach(toggle=>{
      toggle.setAttribute('aria-expanded','false');
      toggle.nextElementSibling.hidden=true;
    });
  }
  function setBusy(value) {
    busy=value;
    if(value)closeMenus();
    list.querySelectorAll('[data-ai-menu-toggle]').forEach(button=>button.disabled=value);
  }
  async function updateHistory() {
    const updated=await api('/ai/conversations'+query);
    if(!list.isConnected)return;
    items=updated;
    const scroll=list.scrollTop;
    list.innerHTML=historyRows(items,route,current);
    list.scrollTop=scroll;
    setBusy(busy);
    const selected=items.find(item=>item.id===current);
    if(selected)onTitleChange(selected.title);
  }
  async function mutate(item,action,body) {
    if(busy||managing)return false;
    managing=true;
    try {
      await post('/ai/conversations/'+encodeURIComponent(item.id)+'/'+action,body);
      if(!list.isConnected)return;
      if(action==='delete'&&item.id===current)go(route);
      else await updateHistory();
      toast(action==='rename'?'已重命名':action==='delete'?'已删除会话':body.pinned?'已置顶':'已取消置顶');
    } finally {managing=false;}
  }
  list.addEventListener('keydown',event=>{
    if(event.key!=='Escape')return;
    const row=event.target.closest('[data-ai-conversation]');
    const toggle=row?.querySelector('[data-ai-menu-toggle][aria-expanded="true"]');
    if(toggle){closeMenus();toggle.focus();}
  });
  list.addEventListener('focusout',event=>{
    if(!list.contains(event.relatedTarget))closeMenus();
  });
  list.addEventListener('click',async event=>{
    if(busy||managing)return;
    const toggle=event.target.closest('[data-ai-menu-toggle]');
    if(toggle) {
      const expanded=toggle.getAttribute('aria-expanded')==='true';
      closeMenus();
      if(!expanded){
        toggle.setAttribute('aria-expanded','true');
        toggle.nextElementSibling.hidden=false;
        toggle.nextElementSibling.scrollIntoView({block:'nearest'});
      }
      return;
    }
    const action=event.target.closest('[data-ai-action]');
    const row=action?.closest('[data-ai-conversation]');
    const item=items.find(entry=>entry.id===row?.dataset.aiConversation);
    closeMenus();
    if(!item)return;
    if(action.dataset.aiAction==='rename') {
      modal('重命名会话',field('会话名称','title','text',item.title,{extra:'maxlength="140"'}),values=>mutate(item,'rename',{title:values.title}));
    } else if(action.dataset.aiAction==='delete') {
      modal('删除会话',`<p>确定删除「${h(item.title)}」及其中的全部聊天记录？此操作无法撤销。</p>`,()=>mutate(item,'delete',{}),'确认删除');
    } else {
      try {await mutate(item,'pin',{pinned:!item.pinned});}catch(err){error(err);}
    }
  });
  return {setBusy};
}
