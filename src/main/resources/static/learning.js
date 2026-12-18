import {root,session,api,post,h,icon,btn,aBtn,badge,title,card,empty,field,area,select,checkbox,modal,info,toast,onClick} from './ui.js';

const rates=[['got_it','已掌握'],['unsure','还不熟'],['practice','想再练一次']];
const p=encodeURIComponent;
const row=(topic,body)=>`<div class="list-item"><span class="tile-icon">${icon('flag')}</span><div class="item-copy"><b>${h(topic.title)}</b>${body}</div>${topic.page_no>0?aBtn('查看原页','#class/'+topic.lesson_id+'/'+topic.page_no,'text'):''}</div>`;

export async function learningView(name,id,refresh) {
  if(name==='study'){
    const saved=await api('/study');
    return {caption:'我的复习单',html:title('我的复习单','回到知识点所在的课件页，或更新自己的反馈。')+
      card('已收藏的知识点',saved.length?saved.map(t=>row(t,`<small>${h(t.course+' · '+t.lesson_name)}</small>${t.note?`<p class="prose">${h(t.note)}</p>`:''}
      <div class="mt">${aBtn('查看反馈','#topics/'+t.lesson_id,'text')} ${btn('移出复习单','text','button',`data-remove="${h(t.id)}"`)}</div>`)).join(''):empty('复习单为空','提交知识点反馈时可勾选「加入我的复习单」。')),
      mount:()=>root.querySelectorAll('[data-remove]').forEach(el=>onClick(el,async()=>{
        const t=saved.find(x=>x.id===el.dataset.remove);
        await post('/topics/'+p(t.id)+'/vote',{rating:t.rating,note:t.note,pinned:false});
        toast('已移出复习单');refresh();
      }))};
  }
  const data=await api('/topics/'+p(id));
  const lesson=data.lesson, teacher=session.user.role==='teacher';
  const content=data.topics.map(t=>{
    if(teacher)return row(t,`<div class="row mt">${badge('已掌握 '+t.got_it,'mint')}${badge('还不熟 '+t.unsure,'amber')}${badge('想再练 '+t.practice)}${badge('参与 '+t.participation+' 人')}</div>
      <div class="actions mt">${btn('查看匿名留言','text','button',`data-notes="${h(t.id)}"`)}
      ${btn(t.queued?'已加入复习':'加入下次课','secondary','button',`data-plan="${h(t.id)}" ${t.queued?'disabled':''}`)}</div>`);
    const rating=rates.find(x=>x[0]===t.rating)?.[1];
    return row(t,`<div class="row mt">${badge(rating||'待反馈',rating?'mint':'amber')}${t.pinned?badge('已收藏'):''}</div>
      ${t.note?`<p class="prose">${h(t.note)}</p>`:''}<div class="actions mt">${btn(t.rating?'更新反馈':'一分钟反馈','primary','button',`data-vote="${h(t.id)}"`)}</div>`);
  }).join('');
  return {caption:'知识点反馈',html:`<a class="back" href="#course/${h(lesson.section_id)}">${icon('back')} 返回课程</a>`+
    title(lesson.title+' · 知识点反馈',teacher?`${data.participants} 人已反馈 / 班级 ${data.enrolled} 人`:'选择掌握程度，也可以补充疑问或收藏复习。',
      (teacher?btn('新增知识点','primary','button','data-add'):aBtn('我的复习单','#study'))+aBtn('课堂练习','#ai-class/'+id))+
    card('本节知识点',content||empty('还没有知识点',teacher?'添加知识点后，学生可以提交反馈。':'老师添加知识点后会出现在这里。')),
    mount:()=>{
      const done=m=>{toast(m);refresh();};
      onClick(root.querySelector('[data-add]'),()=>modal('新增知识点',`<div class="form">${field('知识点名称','title')}
        ${field('关联课件页（可选）','page','number','',{required:false,extra:`min="1" max="${h(lesson.pages||0)}"`})}</div>`,
        async v=>{await post('/topics/'+p(id),v);done('知识点已添加');}));
      root.querySelectorAll('[data-vote]').forEach(el=>onClick(el,()=>{
        const t=data.topics.find(x=>x.id===el.dataset.vote);
        modal(t.title,`<div class="form">${select('掌握程度','rating',rates,t.rating||'got_it')}${area('想问什么（可选）','note',t.note||'',false,360)}${checkbox('加入我的复习单','pinned',t.pinned)}</div>`,
          async v=>{await post('/topics/'+p(t.id)+'/vote',v);done('反馈已保存');},'提交反馈');
      }));
      root.querySelectorAll('[data-notes]').forEach(el=>onClick(el,async()=>{
        const notes=await api('/topics/'+p(el.dataset.notes)+'/notes');
        info('匿名留言',notes.length?notes.map(n=>`<div class="list-item"><div class="item-copy"><b>${h(rates.find(x=>x[0]===n.rating)?.[1])}</b><p class="prose">${h(n.note)}</p></div></div>`).join(''):empty('暂无留言'));
      }));
      root.querySelectorAll('[data-plan]').forEach(el=>onClick(el,async()=>{
        const plan=await post('/topics/'+p(el.dataset.plan)+'/review');done(plan.queued?'已加入复习清单':'已安排到下次课');
      }));
    }};
}
