import {aBtn, badge, btn, card, empty, go, h, moment, onClick, post, root} from '../ui.js';

export const encode = encodeURIComponent;
export const sectionRoute = section => '#ai/'+encode(section);
export const statusLabel = status => ({review:'建议复习',mastered:'已掌握',insufficient:'数据不足'})[status] || '数据不足';
export const statusBadge = status => badge(statusLabel(status),status==='mastered'?'mint':status==='review'?'amber':'neutral');
export const typeLabel = kind => ({classroom:'课堂答题',selftest:'AI 自测',flip:'翻转课堂',feedback:'课堂反馈',class_question:'课堂提问',ai_question:'AI 提问'})[kind]||kind;

export function topicActions(section,report) {
  const node=report.node;
  const topic=node.locations[0]?.topicId;
  return `<div class="actions">${aBtn('查看证据',sectionRoute(section)+'/graph/'+encode(node.id),'text')}
    ${btn(report.status==='insufficient'?'开始诊断':'针对性自测','secondary','button',`data-study-test="${h(node.id)}"`)}
    ${topic?btn('AI 讲解','text','button',`data-study-chat="${h(topic)}"`):''}
    ${topic?btn('翻转课堂','text','button',`data-study-flip="${h(topic)}"`):''}</div>`;
}

export function bindStudyActions(section) {
  const route=sectionRoute(section);
  root.querySelectorAll('[data-study-test]').forEach(el=>onClick(el,async()=>{
    const result=await post('/ai/self-tests',{section,node:el.dataset.studyTest});
    if(el.isConnected)go(route+'/test/'+encode(result.id));
  }));
  root.querySelectorAll('[data-study-chat]').forEach(el=>onClick(el,async()=>{
    const result=await post('/ai/conversations',{section,topic:el.dataset.studyChat});
    if(el.isConnected)go(route+'/'+encode(result.id));
  }));
  root.querySelectorAll('[data-study-flip]').forEach(el=>onClick(el,async()=>{
    const result=await post('/ai/flip/sessions',{section,topic:el.dataset.studyFlip});
    if(el.isConnected)go(route+'/flip/'+encode(result.id));
  }));
}

export function evidenceRows(report,section) {
  return report.evidence.length?report.evidence.map(e=>`<article class="study-evidence">
    <div class="row">${badge(typeLabel(e.kind))}${badge(e.correct?'答对':'答错',e.correct?'mint':'amber')}
      <small>${h(moment(e.created))}</small></div>
    <p><b>${h(e.question)}</b></p><p>我的答案：${h(e.selected)}</p><p>参考答案：${h(e.expected)}</p>
    <p class="muted">${h(e.rationale)}</p>
    ${e.kind==='selftest'?aBtn('查看自测',sectionRoute(section)+'/test/'+encode(e.id),'text'):
      e.kind==='flip'?aBtn('查看翻转课堂',sectionRoute(section)+'/flip/'+encode(e.id),'text'):''}
  </article>`).join(''):empty('暂无实际作答证据');
}

export function clueRows(report) {
  return report.clues.length?report.clues.map(c=>`<article class="study-evidence">
    <div class="row">${badge(typeLabel(c.kind))}<small>${h(moment(c.created))}</small></div><p>${h(c.text)}</p></article>`).join(''):
    empty('暂无关联提问和反馈');
}

export function locationLinks(node) {
  return node.locations.map(location=>`<div class="list-item"><span class="item-copy"><b>${h(location.chapter)}</b>
    <small>${location.page?'第 '+h(location.page)+' 页':'课次知识点'}</small></span>
    ${location.hasDeck&&location.page>0?aBtn('查看原页','/api/live/'+encode(location.lessonId)+'/slide/'+location.page,'text','target="_blank" rel="noopener noreferrer"'):''}
    ${aBtn('课次反馈','#topics/'+encode(location.lessonId),'text')}</div>`).join('');
}

export function reportCard(section,report,review=false) {
  const wrong=report.evidence.find(item=>!item.correct);
  return card(report.node.title,`<div class="row">${statusBadge(report.status)}
    ${review?badge(report.priority===1?'优先复习':report.priority===2?'建议诊断':'补充作答证据'):''}
    <small>最近 ${h(report.recentAnswers)} 次作答 · ${h(report.recentWrong)} 次错误</small></div>
    <p>${h(report.recommendation)}</p>${review?'<b>推荐回看</b>'+locationLinks(report.node)+
    (wrong?`<article class="study-evidence"><b>建议订正例题</b><p>${h(wrong.question)}</p><small>${h(wrong.rationale)}</small></article>`:'<p class="muted">可先生成一道诊断练习。</p>'):''}
    ${topicActions(section,report)}`);
}
