import {aBtn, api, area, badge, btn, card, empty, go, h, moment, onForm, post, root, select, title} from '../ui.js';

const states = [
  ['explain','我的讲解'],
  ['revise','AI 追问与修正'],
  ['test','变式验证'],
  ['completed','学习反馈']
];
const stateLabel = state => states.find(item => item[0] === state)?.[1] || state;
const choiceLabel = index => String.fromCharCode(65+Number(index));
const path = value => encodeURIComponent(value);

function stepbar(state) {
  const current = states.findIndex(item => item[0] === state);
  return `<ol class="flip-steps" aria-label="翻转课堂进度">${states.map(([key,label],index) =>
    `<li class="${index < current ? 'flip-done' : ''}" ${key === state ? 'aria-current="step"' : ''}>
      <span>${index < current ? '✓' : index+1}</span>${h(label)}</li>`).join('')}</ol>`;
}

function statement(label,text) {
  return `<div class="flip-statement"><b>${h(label)}</b><p>${h(text)}</p></div>`;
}

function form(body,action,enabled=true) {
  return `<form data-flip-form class="form">${body}<p class="muted" data-form-error role="status"></p>
    ${btn(action,'primary','submit',enabled ? '' : 'disabled')}</form>`;
}

function choiceList(session,completed=false) {
  return `<div class="flip-options">${(session.options || []).map((option,index) => {
    const correct = completed && index === session.correct_index;
    const selected = completed && index === session.selected_index;
    return `<label class="flip-option ${correct?'flip-correct':''} ${selected&&!correct?'flip-wrong':''}">
      ${completed ? '' : `<input type="radio" name="selected" value="${index}" required>`}
      <span><b>${choiceLabel(index)}.</b> ${h(option)}</span>
      ${selected?badge('我的选择'):''}${correct?badge('参考答案','mint'):''}</label>`;
  }).join('')}</div>`;
}

function report(session,route) {
  const feedback = [
    ['讲得清',session.initial_feedback,session.initial_explanation],
    ['改得对',session.revision_feedback,session.revision],
    ['换题会做',session.correct?'本次变式题回答正确':'本次变式题回答有误',session.rationale]
  ];
  return `<div class="flip-report">${feedback.map(([label,summary,evidence]) =>
    card(label,`<p class="flip-feedback">${h(summary)}</p>${statement(label==='换题会做'?'题目解析':'学生原文',evidence)}`)).join('')}</div>`+
    card('知识点复盘',statement('关键适用条件',session.key_condition)+statement('容易遗漏或需要验证之处',session.misconception)+
      statement('AI 的追问',session.follow_up)+
      `<p class="muted">${session.material_based?'AI 教练参考了本课程检索到的资料。':'课程资料不足，AI 教练主要依据通用知识。'}</p>`)+
    card('变式题结果',statement('题目',session.variant_question)+choiceList(session,true)+
      `<div class="actions mt">${aBtn('继续练习',route,'primary')}${aBtn('返回课程 AI 问答',route.replace(/\/flip$/,''),'secondary')}</div>`);
}

function exerciseBody(session,configured,route) {
  const initial = session.initial_explanation ? statement('我的讲解',session.initial_explanation) : '';
  const follow = session.follow_up ? statement('AI 同学的追问',session.follow_up) : '';
  if (session.state === 'completed') return report(session,route);
  if (session.state === 'explain') {
    return card('轮到你当老师',`<p>请用自己的话向 AI 同学讲解「${h(session.topic_title)}」。可以说明概念、适用条件和一个例子。</p>`+
      form(area('我的讲解','explanation','',true,4000),'提交讲解',configured));
  }
  if (session.state === 'revise') {
    return card('同学有个疑问',initial+follow+
      form(area('回应追问并修正解释','revision','',true,4000),'提交修正',configured));
  }
  if (session.state === 'test') {
    return card('试试换一种情境',statement('我的修正',session.revision)+statement('变式题',session.variant_question)+
      form(choiceList(session),'提交答案'));
  }
  throw new Error('练习状态无效，请返回列表。');
}

export async function flipView(section,exerciseId,refresh) {
  const route = '#ai/'+path(section.id)+'/flip';
  const heading = title(section.title+' · 翻转课堂','',aBtn('AI 问答','#ai/'+path(section.id),'secondary')+aBtn('切换课程','#ai','secondary'));
  if (!exerciseId) {
    const [data,status] = await Promise.all([api('/ai/flip/sections/'+path(section.id)),api('/ai/status')]);
    const options = data.topics.map(topic=>[topic.id,topic.title+' · '+topic.lesson_title]);
    const history = data.sessions.map(session=>`<a class="list-item" href="${route}/${path(session.id)}">
      <span class="item-copy"><b>${h(session.topic_title)}</b><small>${h(moment(session.updated))}</small></span>
      ${badge(session.state==='completed'?'已完成':stateLabel(session.state),session.state==='completed'?'mint':'amber')}</a>`).join('');
    return {
      caption:'AI助学',
      html:heading+card('开始一次讲解',
        '<p>选择一个已开放的知识点，先给 AI 同学讲解，再回应追问并独立完成变式题。</p>'+
        (options.length ? form(select('选择知识点','topic',options),'开始翻转课堂',status.configured) :
          empty('暂无可练知识点','任课老师开放课次并维护知识点后即可练习。'))+
        (status.configured?'':'<p class="muted">AI 服务尚未配置，可以查看已有练习记录。</p>'))+
        card('我的练习记录',history||empty('暂无练习记录')),
      mount() {
        const start = root.querySelector('[data-flip-form]');
        if (start) onForm(start,async form => {
          const created = await post('/ai/flip/sessions',{section:section.id,topic:form.elements.topic.value});
          if (form.isConnected) go(route+'/'+path(created.id));
        });
      }
    };
  }

  const endpoint = '/ai/flip/sessions/'+path(exerciseId);
  const [session,status] = await Promise.all([api(endpoint),api('/ai/status')]);
  if (session.section_id!==section.id) throw new Error('此练习属于另一个教学班。');
  const statusNote = !status.configured && ['explain','revise'].includes(session.state) ?
    '<p class="muted">AI 服务尚未配置，请联系管理员后继续练习。</p>' : '';
  return {
    caption:'AI助学',
    html:heading+title(session.topic_title,'',aBtn('返回练习记录',route))+stepbar(session.state)+statusNote+
      exerciseBody(session,status.configured,route),
    mount() {
      const form = root.querySelector('[data-flip-form]');
      if (!form) return;
      onForm(form,async element => {
        const notice=element.querySelector('[data-form-error]');
        if (session.state==='explain') {
          notice.textContent='AI 同学正在理解你的讲解…';
          await post(endpoint+'/explanation',{explanation:element.elements.explanation.value});
        } else if (session.state==='revise') {
          notice.textContent='AI 正在验证修正并生成变式题…';
          await post(endpoint+'/revision',{revision:element.elements.revision.value});
        } else if (session.state==='test') {
          await post(endpoint+'/answer',{selected:element.elements.selected.value});
        }
        if (element.isConnected) refresh();
      });
    }
  };
}
