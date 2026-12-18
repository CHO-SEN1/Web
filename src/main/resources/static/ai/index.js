import {aBtn, api, card, empty, h, title} from '../ui.js';

const caption = 'AI助学';
export async function aiLearningView(sectionId) {
  if (sectionId) {
    const section = await api('/ai/sections/' + encodeURIComponent(sectionId));
    return {caption, html: title(section.title, [section.code, section.term].filter(Boolean).join(' · '),
      aBtn('切换教学班', '#ai')) + card('现有学习资料',
      `<div class="actions">${aBtn('课程资料', '#course/' + encodeURIComponent(section.id) + '/materials')}
      ${aBtn('我的复习单', '#study')}</div>`)};
  }
  const sections = await api('/ai/sections');
  const rows = sections.map(section => `<a class="list-item" href="#ai/${encodeURIComponent(section.id)}">
    <span class="item-copy"><b>${h(section.title)}</b>
    <small>${h([section.code, section.term].filter(Boolean).join(' · '))}</small></span>
  </a>`).join('');
  return {caption, html: title(caption) + card('选择教学班', rows || empty('暂无已选教学班'))};
}
