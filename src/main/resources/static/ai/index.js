import {aBtn, api, card, empty, h, title} from '../ui.js';
import {chatView} from './chat.js';
import {flipView} from './flip.js';

const caption = 'AI助学';

export async function aiLearningView(sectionId, subroute, refresh, exerciseId) {
  if (sectionId) {
    const section = sectionId === 'general' ? null : await api('/ai/sections/' + encodeURIComponent(sectionId));
    if (section && subroute === 'flip') return flipView(section,exerciseId,refresh);
    return chatView(section, subroute, refresh);
  }

  const sections = await api('/ai/sections');
  const rows = sections.map(section => `<div class="list-item">
    <span class="item-copy"><b>${h(section.title)}</b>
    <small>${h([section.code, section.term].filter(Boolean).join(' · '))}</small></span>
    <div class="actions">${aBtn('AI 问答','#ai/'+encodeURIComponent(section.id),'text')}
    ${aBtn('翻转课堂','#ai/'+encodeURIComponent(section.id)+'/flip','secondary')}</div>
  </div>`).join('');
  return {caption, html: title(caption, '选择通用问答，或进入课程并结合教学资料学习。') +
    card('AI 问答', '<div class="actions">' + aBtn('直接提问', '#ai/general', 'primary') + '</div>') +
    card('选择教学班', rows || empty('暂无已选教学班'))};
}
