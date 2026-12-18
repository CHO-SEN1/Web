import {aBtn, api, card, empty, h, title} from '../ui.js';
import {chatView} from './chat.js';

const caption = 'AI助学';

export async function aiLearningView(sectionId, subroute, refresh) {
  if (sectionId) {
    const section = sectionId === 'general' ? null : await api('/ai/sections/' + encodeURIComponent(sectionId));
    return chatView(section, subroute, refresh);
  }

  const sections = await api('/ai/sections');
  const rows = sections.map(section => `<div class="list-item">
    <span class="item-copy"><b>${h(section.title)}</b>
    <small>${h([section.code, section.term].filter(Boolean).join(' · '))}</small></span>
    <div class="actions">${aBtn('AI 问答','#ai/'+encodeURIComponent(section.id),'primary')}</div>
  </div>`).join('');
  return {caption, html: title(caption, '选择通用问答，或进入课程并结合教学资料学习。') +
    card('AI 问答', '<div class="actions">' + aBtn('直接提问', '#ai/general', 'primary') + '</div>') +
    card('选择教学班', rows || empty('暂无已选教学班'))};
}
