import {aBtn, api, card, empty, h, title} from '../ui.js';
import {chatView} from './chat.js';
import {flipView} from './flip.js';
import {studyView} from './study.js';
import {graphView} from './graph.js';
import {selfTestView} from './practice.js';

const caption = 'AI助学';

export async function aiLearningView(sectionId, subroute, refresh, exerciseId) {
  if (sectionId) {
    const section = sectionId === 'general' ? null : await api('/ai/sections/' + encodeURIComponent(sectionId));
    if (section && subroute === 'flip') return flipView(section,exerciseId,refresh);
    if (section && subroute === 'analysis') return studyView(section,false,refresh);
    if (section && subroute === 'review') return studyView(section,true,refresh);
    if (section && subroute === 'graph') return graphView(section,exerciseId,refresh);
    if (section && subroute === 'test') return selfTestView(section,exerciseId,refresh);
    return chatView(section, subroute, refresh);
  }

  const sections = await api('/ai/sections');
  const rows = sections.map(section => `<div class="list-item">
    <span class="item-copy"><b>${h(section.title)}</b>
    <small>${h([section.code, section.term].filter(Boolean).join(' · '))}</small></span>
    <div class="actions">${aBtn('AI 问答','#ai/'+encodeURIComponent(section.id),'text')}
    ${aBtn('个人学情','#ai/'+encodeURIComponent(section.id)+'/analysis','text')}
    ${aBtn('知识图谱','#ai/'+encodeURIComponent(section.id)+'/graph','text')}
    ${aBtn('复习自测','#ai/'+encodeURIComponent(section.id)+'/review','text')}
    ${aBtn('翻转课堂','#ai/'+encodeURIComponent(section.id)+'/flip','secondary')}</div>
  </div>`).join('');
  return {caption, html: title(caption, '选择通用问答，或进入课程并结合教学资料学习。') +
    card('AI 问答', '<div class="actions">' + aBtn('直接提问', '#ai/general', 'primary') + '</div>') +
    card('选择教学班', rows || empty('暂无已选教学班'))};
}
