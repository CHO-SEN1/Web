import {aBtn, api, area, badge, btn, card, empty, field, h, moment, onForm, post, root, select, title} from '../ui.js';
import {encode, sectionRoute} from './study-shared.js';

const letters=['A','B','C','D'];
export function quizCard(quiz,teacher=false) {
  const answered=!!quiz.attempt;
  const reveal=teacher||answered;
  const options=quiz.options.map((text,index)=>{
    const selected=answered&&quiz.attempt.selected_index===index;
    const correct=reveal&&quiz.correct_index===index;
    return `<label class="flip-option ${correct?'flip-correct':''} ${selected&&!correct?'flip-wrong':''}">
      ${reveal?'':`<input type="radio" name="selected" value="${index}" required>`}
      <span><b>${letters[index]}.</b> ${h(text)}</span>${selected?badge('我的选择'):''}${correct?badge('参考答案','mint'):''}</label>`;
  }).join('');
  const heading=`<p class="study-question">${h(quiz.question)}</p><div class="flip-options">${options}</div>`;
  const feedback=reveal?`<div class="study-evidence">${answered?badge(quiz.attempt.correct?'本题答对':'本题答错',quiz.attempt.correct?'mint':'amber'):''}
    ${teacher?badge('已答 '+quiz.responses+' 人 · 答对 '+quiz.correct_count+' 人'):''}<p>${h(quiz.rationale)}</p></div>`:'';
  return card(quiz.topic_title,reveal?heading+feedback:`<form class="form" data-quiz-id="${h(quiz.id)}">${heading}
      <p data-form-error role="status"></p>${btn('提交答案','primary','submit')}</form>`);
}

function bindQuizForms(refresh) {
  root.querySelectorAll('[data-quiz-id]').forEach(form=>onForm(form,async element=>{
    await post('/ai/quizzes/'+encode(element.dataset.quizId)+'/answer',{selected:element.elements.selected.value});
    if(element.isConnected)refresh();
  }));
}

function teacherForm(data) {
  if(!data.teacher||data.lesson.state==='planned')return '';
  if(!data.topics.length)return card('发布题目',empty('请先添加本节课的知识点'));
  return card('发布课堂单选题',`<form class="form" data-publish-quiz>
    ${select('关联知识点','topic',data.topics.map(t=>[t.id,t.title]))}
    ${area('题目','question','',true,1600)}
    ${letters.map((letter,index)=>field('选项 '+letter,'option'+index,'text','',{extra:'maxlength="800"'})).join('')}
    ${select('正确选项','correctIndex',letters.map((letter,index)=>[index,letter]))}
    ${area('答案解析','rationale','',true,2500)}<p data-form-error role="status"></p>${btn('发布题目','primary','submit')}</form>`);
}

export async function classroomPracticeView(lesson,refresh) {
  const data=await api('/ai/classroom/'+encode(lesson));
  return {caption:'课堂练习',html:title(data.lesson.title+' · 课堂练习','',aBtn('返回课堂','#class/'+encode(lesson))+
    aBtn('知识点反馈','#topics/'+encode(lesson))+btn('刷新题目','secondary','button','data-quiz-refresh'))+
    teacherForm(data)+(data.quizzes.length?data.quizzes.map(q=>quizCard(q,data.teacher)).join(''):
      card('课堂题目',empty('暂无题目','教师发布后可在此作答。'))),
    mount(){
      root.querySelector('[data-quiz-refresh]').onclick=refresh;
      const editor=root.querySelector('[data-publish-quiz]');
      if(editor)onForm(editor,async element=>{
        const values=Object.fromEntries(new FormData(element));
        await post('/ai/classroom/'+encode(lesson)+'/questions',{topic:values.topic,question:values.question,
          options:letters.map((_,i)=>values['option'+i]),correctIndex:values.correctIndex,rationale:values.rationale});
        if(element.isConnected)refresh();
      });
      bindQuizForms(refresh);
    }};
}

export async function selfTestView(section,id,refresh) {
  const route=sectionRoute(section.id);
  if(id){
    const quiz=await api('/ai/quizzes/'+encode(id));
    if(quiz.section_id!==section.id||quiz.kind!=='selftest')throw new Error('该自测不属于当前课程。');
    return {caption:'AI助学',html:title(section.title+' · 针对性自测','',aBtn('自测历史',route+'/test')+aBtn('学情分析',route+'/analysis'))+
      quizCard(quiz)+(quiz.attempt?card('复习建议','<p>本次作答已计入个人学情，可查看更新后的复习建议。</p>',aBtn('查看学情',route+'/analysis','primary')):''),
      mount:()=>bindQuizForms(refresh)};
  }
  const quizzes=await api('/ai/self-tests?section='+encode(section.id));
  const rows=quizzes.map(q=>`<a class="list-item" href="${route}/test/${encode(q.id)}"><span class="item-copy"><b>${h(q.topic_title)}</b>
    <small>${h(moment(q.created))} · ${h(q.question)}</small></span>${badge(q.attempt?(q.attempt.correct?'答对':'答错'):'待作答',q.attempt?.correct?'mint':'amber')}</a>`).join('');
  return {caption:'AI助学',html:title(section.title+' · 自测历史','',aBtn('复习清单',route+'/review','primary'))+
    card('我的自测记录',rows||empty('暂无自测','可从学情报告或复习清单生成练习。'))};
}
