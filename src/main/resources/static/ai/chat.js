import {aBtn, api, post, btn, card, empty, go, h, moment, onClick, root, select, title, session} from '../ui.js';
import {formatAnswer} from './format.js';

const modes = [
  ['explain','完整讲解'],
  ['hint','只给提示'],
  ['steps','分步解答'],
  ['mistake','分析错因'],
  ['similar','生成同类题']
];

function references(turn) {
  const sources = turn.sources || [];
  const note = turn.source_status === 'general' ? '回答依据：通用知识' :
    turn.source_status === 'insufficient' ? '课程资料依据不足，请结合通用知识判断。' : '';
  if (!sources.length) return `<small class="ai-source-note">${h(note)}</small>`;
  return `<div class="ai-sources"><b>课程资料引用</b>${sources.map(({number, source}) => {
    const description = [source.title, source.chapter, source.page ? '第 '+source.page+' 页' : ''].filter(Boolean).join(' · ');
    const allowed = typeof source.href === 'string' && (/^\/api\/(live\/|files\/)/).test(source.href);
    return `<div>${allowed ? `<a href="${h(source.href)}" target="_blank" rel="noopener noreferrer">[S${h(number)}] ${h(description)} ↗</a>` :
      `[S${h(number)}] ${h(description)}`}</div>`;
  }).join('')}</div>`;
}

function transcript(turns) {
  if (!turns.length) return empty('有什么学习问题？','可以描述你的疑问、解题过程，或选择只给提示。');
  return turns.map(turn => `<article class="ai-message ai-message-user"><b>我</b><div>${h(turn.question)}</div>
    <small>${h(modes.find(mode => mode[0] === turn.mode)?.[1] || '问答')}</small></article>
    <article class="ai-message ai-message-assistant"><b>AI 学习助手</b><div class="ai-rich-answer">${formatAnswer(turn.answer)}</div>${references(turn)}</article>`).join('');
}

async function streamMessage(path,body,delta) {
  const response=await fetch('/api'+path,{method:'POST',credentials:'same-origin',
    headers:{'Content-Type':'application/json','X-CSRF-Token':session.csrf},body:JSON.stringify(body)});
  if(!response.ok) {
    const err=await response.json().catch(()=>({}));
    throw new Error(err.error||'发送失败，请重试');
  }
  const reader=response.body.getReader(),decoder=new TextDecoder();
  let buffer='',result=null;
  while(true) {
    const {value,done}=await reader.read();
    buffer+=decoder.decode(value||new Uint8Array(),{stream:!done});
    const lines=buffer.split('\n');buffer=lines.pop();
    if(done&&buffer)lines.push(buffer);
    for(const line of lines) {
      if(!line.trim())continue;
      const event=JSON.parse(line);
      if(event.type==='delta')delta(event.text);
      if(event.type==='error')throw new Error(event.message);
      if(event.type==='done')result=event.result;
    }
    if(done)break;
  }
  if(!result)throw new Error('AI 响应中断，请刷新确认是否已保存');
  return result;
}

export async function chatView(section, conversationId, refresh) {
  const sectionId = section?.id || '';
  const route = '#ai/' + encodeURIComponent(sectionId || 'general');
  const query = '?section=' + encodeURIComponent(sectionId);
  const [conversations, status, usage] = await Promise.all([api('/ai/conversations'+query),api('/ai/status'),api('/ai/usage')]);
  const chat = conversationId ? await api('/ai/conversations/'+encodeURIComponent(conversationId)) : null;
  if (chat && chat.section !== sectionId) throw new Error('该会话属于另一学习范围，请切换会话。');
  const history = conversations.map(item => `<a class="list-item ai-history-item" href="${route}/${encodeURIComponent(item.id)}"
    ${item.id === conversationId ? 'aria-current="page"' : ''}><span class="item-copy"><b>${h(item.title)}</b>
    <small>${h(moment(item.updated))}</small></span></a>`).join('');
  const compose = `<form class="ai-compose" data-ai-form>
    <label class="field"><span>你的问题</span><textarea name="question" required maxlength="4000" rows="4"
      placeholder="输入问题或你的解题过程">${chat?.topicTitle&&!chat.turns.length?h('请讲解'+chat.topicTitle+'，并给出典型例题。'):''}</textarea></label>
    <div class="ai-compose-actions">${select('回答方式','mode',modes,'explain')}
      ${btn('发送','primary','submit',status.configured ? '' : 'disabled')}</div>
    <p data-ai-status role="status" class="muted">${status.configured ? '' : 'AI 服务尚未配置，请联系管理员。'}</p>
  </form>`;
  const heading = section ? section.title + ' · AI 问答' : '通用 AI 问答';
  const actions = aBtn('切换课程','#ai','secondary') +
    (section ? aBtn('课程资料','#course/'+encodeURIComponent(section.id)+'/materials','secondary')+
      aBtn('翻转课堂',route+'/flip','secondary')+aBtn('个人学情',route+'/analysis','secondary')+
      aBtn('知识图谱',route+'/graph','secondary')+aBtn('复习自测',route+'/review','secondary') : '');
  return {
    caption:'AI助学',
    html:title(heading,section ? [section.code,section.term].filter(Boolean).join(' · ') : '跨课程学习与概念解释',actions)+
      `<div class="ai-chat-layout">
        ${card('历史会话',`<p class="muted">今日调用 ${h(usage.requests)}/${h(usage.requestLimit)} · Token ${h(usage.totalTokens)}/${h(usage.tokenLimit)}<br>预计费用 ¥${h(Number(usage.estimatedCost).toFixed(4))}${usage.unknownUsage?' · 部分用量未知':''}</p>`+
          (history || empty('暂无会话')),btn('新建会话','primary','button','data-ai-new'),'ai-history')}
        ${card(chat?.title || '新对话',`<div class="ai-transcript" data-ai-transcript aria-live="polite">${transcript(chat?.turns || [])}</div>${compose}`,'','ai-chat-panel')}
      </div>`,
    mount() {
      onClick(root.querySelector('[data-ai-new]'),async () => {
        const created = await post('/ai/conversations',{section:sectionId});
        go(route+'/'+encodeURIComponent(created.id));
      });
      const form = root.querySelector('[data-ai-form]');
      const notice = form.querySelector('[data-ai-status]');
      const button = form.querySelector('button[type=submit]');
      const messages = root.querySelector('[data-ai-transcript]');
      messages.scrollTop = messages.scrollHeight;
      let activeId = conversationId;
      form.onsubmit = async event => {
        event.preventDefault();
        if (button.disabled) return;
        if (!String(form.elements.question.value).trim()) return;
        button.disabled = true;
        notice.textContent = 'AI 正在查找资料并思考…';
        let pendingQuestion=null,pendingReply=null;
        try {
          if (!activeId) activeId = (await post('/ai/conversations',{section:sectionId})).id;
          const question=form.elements.question.value;
          messages.insertAdjacentHTML('beforeend',`<article class="ai-message ai-message-user"><b>我</b><div>${h(question)}</div></article>
            <article class="ai-message ai-message-assistant"><b>AI 学习助手</b><div data-stream-text>正在思考…</div></article>`);
          pendingReply=messages.lastElementChild;
          pendingQuestion=pendingReply.previousElementSibling;
          const preview=pendingReply.querySelector('[data-stream-text]');
          let answer='';
          await streamMessage('/ai/conversations/'+encodeURIComponent(activeId)+'/messages/stream',{
            question,mode:form.elements.mode.value
          },text=>{
            answer+=text;
            if(preview.isConnected){preview.textContent=answer;messages.scrollTop=messages.scrollHeight;}
          });
          if (!form.isConnected) return;
          if (activeId !== conversationId) go(route+'/'+encodeURIComponent(activeId));
          else refresh();
        } catch (error) {
          pendingQuestion?.remove();
          pendingReply?.remove();
          if (form.isConnected) notice.textContent = error.message || '发送失败，请重试';
        } finally {
          if (form.isConnected) button.disabled = !status.configured;
        }
      };
    }
  };
}
