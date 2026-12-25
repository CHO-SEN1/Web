import {aBtn, api, post, btn, empty, go, h, onClick, root, session} from '../ui.js';
import {formatAnswer} from './format.js';
import {historyRows,mountHistory} from './chat-history.js';
import {imageControls,mountImages,savedImages} from './chat-images.js';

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
  if (!turns.length) return `<div data-ai-empty>${empty('有什么学习问题？','可以直接提问，也可以让 AI 先给提示、逐步讲解或分析错因。')}</div>`;
  return turns.map(turn => `<article class="ai-message ai-message-user"><b>我</b><div>${h(turn.question)}</div>${savedImages(turn.images)}</article>
    <article class="ai-message ai-message-assistant"><b>AI 学习助手</b><div class="ai-rich-answer">${formatAnswer(turn.answer)}</div>${references(turn)}</article>`).join('');
}

async function streamMessage(path,body,delta) {
  const multipart=body instanceof FormData;
  let response;
  try {
    response=await fetch('/api'+path,{method:'POST',credentials:'same-origin',
      headers:{...(multipart?{}:{'Content-Type':'application/json'}),'X-CSRF-Token':session.csrf},body:multipart?body:JSON.stringify(body)});
  } catch {throw new Error('网络连接失败，请检查网络并重试');}
  if(!response.ok) {
    if(response.status===413)throw new Error('图片上传超过服务限制，请缩小图片后重试');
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
  const [conversations, status, chat] = await Promise.all([api('/ai/conversations'+query),api('/ai/status'),
    conversationId ? api('/ai/conversations/'+encodeURIComponent(conversationId)) : Promise.resolve(null)]);
  if (chat && chat.section !== sectionId) throw new Error('该会话属于另一学习范围，请切换会话。');
  const compose = `<form class="ai-compose" data-ai-form>
    <label class="field ai-question"><textarea name="question" aria-label="你的学习问题" maxlength="4000" rows="2"
      placeholder="${status.visionConfigured?'输入学习问题，或上传题目截图':'输入学习问题或解题过程'}">${chat?.topicTitle&&!chat.turns.length?h('请讲解'+chat.topicTitle+'，并给出典型例题。'):''}</textarea></label>
    ${imageControls(status.visionConfigured)}
    <div class="ai-compose-actions">
      ${btn('发送','primary','submit',status.configured ? '' : 'disabled')}</div>
    <p data-ai-status role="status" class="muted">${status.configured ? '' : 'AI 服务尚未配置，请联系管理员。'}</p>
  </form>`;
  const heading = section ? section.title + ' · AI 问答' : '通用 AI 问答';
  const actions = section ? aBtn('课程资料','#course/'+encodeURIComponent(section.id)+'/materials','secondary')+
      aBtn('翻转课堂',route+'/flip','secondary')+aBtn('个人学情',route+'/analysis','secondary')+
      aBtn('知识图谱',route+'/graph','secondary')+aBtn('复习自测',route+'/review','secondary') : '';
  return {
    caption:'AI助学',
    html:`<div class="ai-chat-heading"><h1>${h(heading)}</h1>${actions ? `<div class="actions ai-course-actions">${actions}</div>` : ''}</div>
      <div class="ai-chat-layout">
        <aside class="panel ai-history" aria-label="历史会话">
          <header class="ai-history-head"><h2>历史会话</h2>${btn('新建会话','primary','button','data-ai-new')}
            <button class="button secondary ai-history-toggle" type="button" data-ai-history-toggle aria-expanded="false" aria-controls="ai-history-list">展开</button></header>
          <div id="ai-history-list" class="ai-history-list">${historyRows(conversations,route,conversationId)}</div>
        </aside>
        <section class="panel ai-chat-panel" aria-label="AI 对话">
          <header class="ai-chat-header"><h2 data-ai-title>${h(chat?.title || '新对话')}</h2>${aBtn('切换课程','#ai','secondary')}</header>
          <div class="ai-transcript" data-ai-transcript aria-live="polite">${transcript(chat?.turns || [])}</div>${compose}
        </section>
      </div>`,
    mount() {
      onClick(root.querySelector('[data-ai-new]'),async () => {
        const created = await post('/ai/conversations',{section:sectionId});
        go(route+'/'+encodeURIComponent(created.id));
      });
      const form = root.querySelector('[data-ai-form]');
      const toggle = root.querySelector('[data-ai-history-toggle]');
      const historyPanel = root.querySelector('.ai-history');
      const history = mountHistory(historyPanel.querySelector('.ai-history-list'),conversations,route,conversationId,query,
        title=>{root.querySelector('[data-ai-title]').textContent=title;});
      toggle.onclick = () => {
        const expanded = historyPanel.classList.toggle('ai-history-open');
        toggle.setAttribute('aria-expanded',String(expanded));
        toggle.textContent = expanded ? '收起' : '展开';
      };
      const notice = form.querySelector('[data-ai-status]');
      const imagePicker=mountImages(form,status.visionConfigured,notice);
      const button = form.querySelector('button[type=submit]');
      const messages = root.querySelector('[data-ai-transcript]');
      messages.scrollTop = messages.scrollHeight;
      let activeId = conversationId;
      form.onsubmit = async event => {
        event.preventDefault();
        if (button.disabled) return;
        const question=form.elements.question.value.trim();
        const files=imagePicker.files();
        if (!question&&!files.length){notice.textContent='请输入学习问题或添加图片';return;}
        button.disabled = true;
        history.setBusy(true);
        imagePicker.setBusy(true);
        form.elements.question.readOnly = true;
        notice.textContent = 'AI 正在查找资料并思考…';
        let pendingQuestion=null,pendingReply=null;
        let delivered=false;
        try {
          if (!activeId) activeId = (await post('/ai/conversations',{section:sectionId})).id;
          const emptyState=messages.querySelector('[data-ai-empty]');
          if(emptyState)emptyState.hidden=true;
          messages.insertAdjacentHTML('beforeend',`<article class="ai-message ai-message-user"><b>我</b><div>${h(question||'请阅读图片中的学习问题，并给出解答。')}</div>${imagePicker.markup()}</article>
            <article class="ai-message ai-message-assistant"><b>AI 学习助手</b><div data-stream-text>正在思考…</div></article>`);
          pendingReply=messages.lastElementChild;
          pendingQuestion=pendingReply.previousElementSibling;
          const preview=pendingReply.querySelector('[data-stream-text]');
          messages.scrollTop=messages.scrollHeight;
          let answer='';
          let payload={question};
          if(files.length){payload=new FormData();payload.append('question',question);files.forEach(file=>payload.append('images',file,file.name||'screenshot.png'));}
          await streamMessage('/ai/conversations/'+encodeURIComponent(activeId)+'/messages/stream',payload,text=>{
            answer+=text;
            if(preview.isConnected){
              const atBottom=messages.scrollHeight-messages.scrollTop-messages.clientHeight<80;
              preview.textContent=answer;
              if(atBottom)messages.scrollTop=messages.scrollHeight;
            }
          });
          delivered=true;
          if (!form.isConnected) return;
          if (activeId !== conversationId) go(route+'/'+encodeURIComponent(activeId));
          else await refresh();
        } catch (error) {
          if(delivered) {
            if(form.isConnected)notice.textContent='回答已保存，请刷新页面查看最新记录';
            return;
          }
          pendingQuestion?.remove();
          pendingReply?.remove();
          const emptyState=messages.querySelector('[data-ai-empty]');
          if(emptyState)emptyState.hidden=false;
          if (form.isConnected) notice.textContent = error.message || '发送失败，请重试';
        } finally {
          if (form.isConnected&&!delivered) {
            button.disabled = !status.configured;
            history.setBusy(false);
            imagePicker.setBusy(false);
            form.elements.question.readOnly = false;
          }
        }
      };
    }
  };
}
