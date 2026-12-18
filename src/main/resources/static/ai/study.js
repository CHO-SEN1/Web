import {aBtn, api, card, empty, h, title} from '../ui.js';
import {bindStudyActions, reportCard, sectionRoute} from './study-shared.js';

export async function studyView(section,review=false) {
  const route=sectionRoute(section.id);
  const reports=await api('/ai/'+(review?'review/':'analysis/')+encodeURIComponent(section.id));
  const counts={mastered:0,review:0,insufficient:0};
  for(const item of reports)counts[item.status]++;
  const summary=review?'':'<div class="study-summary">'+
    [['mastered','已掌握'],['review','建议复习'],['insufficient','数据不足']].map(([key,label])=>
      `<div class="panel"><small>${label}</small><strong>${h(counts[key])}</strong></div>`).join('')+'</div>';
  return {caption:'AI助学',html:title(section.title+(review?' · 个性化复习':' · 个人学情'),
    review?'按复习优先级完成资料回看、错题订正和自测。':'基于最近五次实际作答判断，提问与课堂反馈用于提供诊断线索。',
    aBtn('知识图谱',route+'/graph')+aBtn(review?'学情报告':'复习清单',route+(review?'/analysis':'/review'))+
    aBtn('自测历史',route+'/test'))+summary+
    (reports.length?`<div class="study-cards">${reports.map(item=>reportCard(section.id,item,review)).join('')}</div>`:
      card('知识点',empty(review?'暂无待复习知识点':'暂无已开放知识点'))),
    mount:()=>bindStudyActions(section.id)};
}
