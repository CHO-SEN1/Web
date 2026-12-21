
import {root,session,api,post,h,icon,badge,statusBadge,btn,aBtn,empty,field,area,modal,toast,error,go,onClick} from './ui.js';
import {mountClassroomTools} from './classroom-tools.js';

const vertex=value=>Math.max(0,Math.min(1,Number(value)||0));
const safeInt=value=>Math.max(1,Math.trunc(Number(value)||1));

export async function classroom(id,requested,projector,isCurrent) {
  if(!id)throw new Error('请从课程进入课堂');
  const address='/live/'+encodeURIComponent(id);
  const teacher=session.user.role==='teacher'&&!projector;
  const learner=session.user.role==='student'&&!projector;
  const query=projector?'?projector=true':'';
  let state=await api(address+query);
  if(!isCurrent())return;

  let page=Number(state.lesson.page_no);
  let viewPage=requested?safeInt(requested):page;
  let detailPage=requested?safeInt(requested):page;
  let follow=!requested||projector||teacher;

  let marking=false,displayed=0,requestedImage=0;
  let rev=Number(state.lesson.revision);
  let stopped=false,pollID=0,fetching=false,turning=false;

  const ownStyle='solo';
  const roleLabel=teacher?'教师控制台':projector?'教室投影':learner?'学生课堂':'课堂回顾';
  const heading=state.lesson.title;

  const left=`<div class="inline">${projector?'':aBtn('返回','#course/'+state.lesson.section_id,'outline-light')}<div><h1>${h(heading)}</h1><small>${h(state.lesson.course_title+' · '+roleLabel)}</small></div></div>`;

  root.innerHTML=`<main id="main" class="class-shell ${projector?'projector':''}">
    <header class="class-header">${left}<div class="actions"><span data-room-status></span>${teacher?aBtn('打开投影','#projector/'+id,'outline-light','target="_blank" rel="noopener"')+aBtn('考勤','#attendance/'+id,'outline-light')+aBtn('知识点反馈','#topics/'+id,'outline-light')+btn('开始课堂','light','button','data-start')+btn('结束课堂','outline-light','button','data-end'):''}</div></header>
    <div class="class-layout ${teacher?'':ownStyle}"><section class="slide-stage" aria-label="课件页面">
      <div class="slide-frame" hidden><img data-slide alt=""><div data-pins></div></div><p data-stage class="muted"></p>
      <div class="panel mt" data-current-stage hidden></div>
    </section>${teacher?`<aside class="class-side"><div class="panel-head"><h2>教学环节</h2>${btn('新增环节','outline-light','button','data-add-stage')}</div><div data-stage-list></div><hr><div class="panel-head"><h2>课堂反馈</h2><span data-activity></span></div><div data-feedback-summary></div><div class="mt" data-feedback-detail></div></aside>`:''}</div>
    ${projector?'':`<footer class="class-footer"><div class="actions">${btn('上一页','outline-light','button','data-prev')}<output data-page></output>${btn('下一页','outline-light','button','data-next')}</div>
       <div class="class-feedback">${learner?btn('跟上老师','outline-light','button','data-follow')+btn('这里没听懂','light','button','data-feedback')+
         btn('标记位置','outline-light','button','data-mark')+btn('签到','light','button','data-sign')+aBtn('知识点反馈','#topics/'+id,'outline-light'):''}</div>
       ${teacher||learner?aBtn('课堂练习','#ai-class/'+id,'outline-light'):''}<span data-sync aria-live="polite"></span></footer>`}
  </main>`;

  const stopClassroomTools=teacher||learner
    ?mountClassroomTools(id,teacher,learner,()=>state.lesson.state,isCurrent)
    :null;

  const el=sel=>root.querySelector(sel);
  const stage=el('.slide-stage');
  const frame=el('.slide-frame');
  const image=el('[data-slide]');

  const max=()=>Number(state.lesson.pages)||0;
  const live=()=>state.lesson.state==='live';

  const markEls=(marks,own)=>marks
      .filter(m=>m.x!=null&&m.y!=null)
      .map(m=>`<span class="pin ${own?'own':''}" style="left:${vertex(m.x)*100}%;top:${vertex(m.y)*100}%"></span>`)
      .join('');

  const marks=()=>teacher?(state.marks||[]):learner?(state.mine||[]):[];

  let detailSignature='';

  function paintMarks(){
    el('[data-pins]').innerHTML=projector?'':markEls(
        marks().filter(m=>m.page_no===displayed),
        learner
    );
  }

  function loadSlide(target){
    const bounded=Math.max(1,Math.min(max()||1,target));

    if(!max()){
      frame.hidden=true;
      el('[data-stage]').textContent='本次课尚未选择课件';
      return;
    }

    if(bounded===requestedImage)return;

    requestedImage=bounded;
    frame.hidden=true;
    el('[data-stage]').hidden=false;
    el('[data-stage]').textContent='正在加载课件';

    const preload=new Image();

    preload.onload=()=>{
      if(stopped||requestedImage!==bounded)return;

      image.alt='课件第 '+bounded+' 页';
      image.src=preload.src;
      frame.hidden=false;
      el('[data-stage]').hidden=true;
      displayed=bounded;

      paintMarks();
      controls();
    };

    preload.onerror=()=>{
      if(!stopped&&requestedImage===bounded){
        el('[data-stage]').textContent='课件页面暂时读取失败';
        requestedImage=0;
      }
    };

    preload.src='/api'+address+'/slide/'+bounded;
  }

  function controls(){
    const target=follow?page:viewPage;

    if(el('[data-page]')){
      el('[data-page]').textContent=(max()?target:0)+' / '+max();
    }

    if(el('[data-prev]')){
      el('[data-prev]').disabled=target<=1||turning;
    }

    if(el('[data-next]')){
      el('[data-next]').disabled=
          target>=max()||turning||
          (teacher&&state.lesson.state==='planned');
    }

    if(el('[data-end]'))el('[data-end]').hidden=!live();
    if(el('[data-start]'))el('[data-start]').hidden=state.lesson.state!=='planned';

    if(learner){
      el('[data-follow]').hidden=!live();
      el('[data-follow]').textContent=follow?'正在跟随':'跟上老师';

      el('[data-feedback]').hidden=!live();
      el('[data-mark]').hidden=!live();

      el('[data-feedback]').disabled=!displayed||displayed!==requestedImage;
      el('[data-mark]').disabled=!displayed||displayed!==requestedImage;

      const signed=state.attendance?.[0]?.state;

      el('[data-sign]').hidden=!(state.lesson.attendance_until>Date.now())&&!signed;
      el('[data-sign]').textContent=signed&&signed!=='absent'?statusBadgeText(signed):'签到';
      el('[data-sign]').disabled=!!signed&&signed!=='absent';
    }
  }

  function panel(){
    if(!teacher)return;

    const counts=state.counts||[];
    const all=marks();
    const visible=all.filter(m=>m.page_no===detailPage);

    const result=JSON.stringify([counts,visible,state.review,detailPage]);

    if(result===detailSignature)return;
    detailSignature=result;

    el('[data-activity]').innerHTML=counts.length
        ?badge(counts.reduce((n,v)=>n+Number(v.total),0)+' 条反馈','mint')
        :'';

    el('[data-feedback-summary]').innerHTML=counts.length
        ?`<div class="actions">${counts.map(r=>btn(
            '第 '+r.page_no+' 页 · '+r.total+' 人',
        r.page_no===detailPage?'secondary is-current':'outline-light',
        'button',
        `data-detail="${r.page_no}"`
    )).join('')}</div>`
  :`<p class="muted">学生反馈会按课件页显示。</p>`;

    el('[data-feedback-summary]')
        .querySelectorAll('[data-detail]')
        .forEach(button=>{
          button.onclick=()=>{
            detailPage=Number(button.dataset.detail);
            panel();
          };
        });

    const reviewed=(state.review||[]).find(r=>r.page_no===detailPage);

    el('[data-feedback-detail]').innerHTML=
        `<h3>第 ${detailPage} 页</h3>${
            visible.length
                ?`<div class="actions mt">${btn(
                    live()?'讲解这一页':'查看这一页',
                    'secondary',
                    'button',
                    'data-goto'
                )}
            ${btn(
                    reviewed?'已加入复习':'加入下节课复习',
                    'outline-light',
                    'button',
                    'data-review'
                )}</div>${
                    visible.map(m=>`<div class="list-item"><div class="item-copy"><b>${h(m.note||'这个位置没听懂')}</b><small>${m.x==null?'整页反馈':'已标记具体位置'}</small></div></div>`).join('')
                }`
                :empty('该页暂无反馈')
        }`;

    onClick(el('[data-review]'),async()=>{
      const queued=await post(address+'/review',{page:detailPage});
      toast(queued.queued?'已放入待安排复习清单':'已加入下节课的复习安排');
      await poll();
    });

    onClick(el('[data-goto]'),()=>change(detailPage,true));
  }

  // 教学环节管理
  function renderStages(){
    const stages=state.stages||[];
    const active=stages.find(item=>item.state==='active');
    const current=el('[data-current-stage]');

    if(current){
      current.hidden=!active;
      current.innerHTML=active
          ?`<b>当前教学环节：${h(active.title)}</b>
          <p>${h(active.objective||active.description||'教师暂未填写环节目标')}</p>
          <small>计划 ${Number(active.duration_minutes)} 分钟 · 已进行 ${Math.max(0,Math.floor(Number(active.elapsed_seconds||0)/60))} 分钟</small>`
          :'';
    }

    if(!teacher)return;

    const host=el('[data-stage-list]');
    const isLive=state.lesson.state==='live';
    const isEnded=state.lesson.state==='ended';
    el('[data-add-stage]').hidden=isEnded||stages.length>=20;
    if(!stages.length){
      host.innerHTML=empty(
          '尚未设置教学环节',
          '可以按课程导入、知识讲解、案例分析、随堂练习和总结答疑等阶段创建。'
      );
      return;
    }

    host.innerHTML=stages.map(item=>{
      const stateLabel=
          item.state==='active'?'进行中':
              item.state==='completed'?'已完成':'待开始';

      const actions=isLive&&item.state==='pending'
          ?btn('开始环节','secondary','button',`data-stage-start="${h(item.id)}"`)
          :item.state==='active'
              ?btn('完成环节','primary','button',`data-stage-complete="${h(item.id)}"`)
              :'';

      const edit=!isEnded&&item.state==='pending'?btn('编辑','text','button',`data-stage-edit="${h(item.id)}"`):'';

      return `<article class="list-item">
        <div class="item-copy">
          <b>${Number(item.stage_order)}. ${h(item.title)}</b>
          <small>${h(item.objective||item.description||'未填写教学目标')} · ${Number(item.duration_minutes)} 分钟</small>
          <small>${stateLabel}${item.elapsed_seconds?` · 实际 ${Math.max(1,Math.floor(Number(item.elapsed_seconds)/60))} 分钟`:''}</small>
          <div class="actions mt">${actions}${edit}</div>
        </div>
      </article>`;
    }).join('');

    host.querySelectorAll('[data-stage-start]').forEach(button=>onClick(button,async()=>{
      await post(
          address+'/stages/'+encodeURIComponent(button.dataset.stageStart)+'/status',
          {action:'start'}
      );
      toast('已开始该教学环节');
      await poll();
    }));

    host.querySelectorAll('[data-stage-complete]').forEach(button=>onClick(button,async()=>{
      await post(
          address+'/stages/'+encodeURIComponent(button.dataset.stageComplete)+'/status',
          {action:'complete'}
      );
      toast('该教学环节已完成');
      await poll();
    }));

    host.querySelectorAll('[data-stage-edit]').forEach(button=>button.addEventListener('click',()=>{
      const item=stages.find(value=>value.id===button.dataset.stageEdit);
      if(!item)return;

      modal(
          '编辑教学环节',
          field('环节名称','title','text',item.title)+
          area('教学内容说明','description',item.description||'',false,1200)+
          area('教学目标','objective',item.objective||'',false,1000)+
          field('计划时长（分钟）','duration','number',item.duration_minutes,{extra:'min="1" max="180"'})+
          field('环节顺序','order','number',item.stage_order,{extra:'min="1" max="20"'}),
          async value=>{
            await api(address+'/stages/'+encodeURIComponent(item.id),{
              method:'PUT',
              body:value
            });
            toast('教学环节已更新');
            await poll();
          }
      );
    }));
  }

  onClick(el('[data-add-stage]'),()=>{
    const occupied=new Set((state.stages||[]).map(stage=>Number(stage.stage_order)));
    const nextOrder=Array.from({length:20},(_,index)=>index+1).find(order=>!occupied.has(order));
    if(!nextOrder||state.lesson.state==='ended')return;

    modal(
        '新增教学环节',
        field('环节名称','title','text','')+
        area('教学内容说明','description','',false,1200)+
        area('教学目标','objective','',false,1000)+
        field('计划时长（分钟）','duration','number','10',{extra:'min="1" max="180"'})+
        field('环节顺序','order','number',String(nextOrder),{extra:'min="1" max="20"'}),
        async value=>{
          await post(address+'/stages',value);
          toast('教学环节已创建');
          await poll();
        },
        '创建环节'
    );
  });

  function render(){
    if(stopped)return;

    el('[data-room-status]').innerHTML=statusBadge(state.lesson.state);

    const observed=Number(state.lesson.page_no);

    if(observed!==page&&teacher&&detailPage===page){
      detailPage=observed;
    }

    page=observed;
    rev=Number(state.lesson.revision);

    if(follow)viewPage=page;

    loadSlide((projector||follow)?page:viewPage);

    paintMarks();
    controls();
    panel();
    renderStages();
  }

  async function poll(){
    if(stopped||fetching)return;

    fetching=true;

    try{
      const next=await api(address+query);

      if(stopped)return;

      if(Number(next.lesson.revision)>=rev){
        state=next;
      }

      if(el('[data-sync]')){
        el('[data-sync]').textContent='';
      }

      render();

    }catch(e){
      if(!stopped&&el('[data-sync]')){
        el('[data-sync]').textContent='正在重连…';
        el('[data-sync]').className='class-error';
      }

    }finally{
      fetching=false;
    }
  }

  async function tick(){
    await poll();
    if(!stopped){
      pollID=window.setTimeout(tick,1100);
    }
  }

  async function change(target,force=false){
    const next=Math.max(1,Math.min(max(),target));

    if(!max()||turning)return;

    if(teacher&&live()){
      if(next===page&&!force)return;

      turning=true;
      controls();

      try{
        const update=await post(address+'/turn',{
          page:next,
          revision:rev
        });

        state.lesson.page_no=update.page;
        state.lesson.revision=update.revision;
        detailPage=next;

      }finally{
        turning=false;
        render();
      }

    }else{
      follow=false;
      viewPage=next;
      render();
    }
  }

  async function sendFeedback(target,more={}){
    await post(address+'/feedback',{
      page:target,
      ...more
    });

    toast('已反馈第 '+target+' 页');
    await poll();
  }

  onClick(el('[data-prev]'),()=>change((follow?page:viewPage)-1));
  onClick(el('[data-next]'),()=>change((follow?page:viewPage)+1));

  onClick(el('[data-follow]'),()=>{
    follow=true;
    marking=false;
    stage.classList.remove('marking');
    el('[data-mark]').textContent='标记位置';
    render();
  });

  onClick(el('[data-feedback]'),()=>sendFeedback(displayed));

  onClick(el('[data-mark]'),()=>{
    marking=!marking;
    stage.classList.toggle('marking',marking);
    el('[data-mark]').textContent=marking?'取消标记':'标记位置';

    if(marking)toast('点击课件上没听懂的位置');
  });

  image.addEventListener('click',e=>{
    if(!learner||!marking||!displayed||!live())return;

    const box=image.getBoundingClientRect();
    const x=vertex((e.clientX-box.left)/box.width);
    const y=vertex((e.clientY-box.top)/box.height);
    const target=displayed;

    marking=false;
    stage.classList.remove('marking');
    el('[data-mark]').textContent='标记位置';

    modal(
        '标记第 '+target+' 页',
        area('想问什么（可选）','note','',false,360),
        v=>sendFeedback(target,{x,y,note:v.note}),
        '提交反馈'
    );
  });

  onClick(el('[data-sign]'),async()=>{
    await post('/attendance/'+encodeURIComponent(id)+'/sign');
    toast('签到已记录');
    await poll();
  });

  onClick(el('[data-start]'),async()=>{
    await post(address+'/status',{action:'start'});
    toast('课堂已开始');
    await poll();
  });

  onClick(el('[data-end]'),()=>modal(
      '结束课堂',
      '<p>课堂结束后，学生可以回看课件与自己的反馈。</p>',
      async()=>{
        await post(address+'/status',{action:'end'});
        toast('课堂已结束');
        await poll();
      },
      '结束课堂'
  ));

  const keys=e=>{
    if(
        projector||
        document.querySelector('dialog[open]')||
        e.altKey||
        e.ctrlKey||
        /INPUT|SELECT|TEXTAREA/.test(e.target.tagName)
    )return;

    if(['ArrowLeft','ArrowRight'].includes(e.key)){
      e.preventDefault();
      change(
          (follow?page:viewPage)+(e.key==='ArrowLeft'?-1:1)
      ).catch(error);
    }
  };

  window.addEventListener('keydown',keys);

  render();
  pollID=window.setTimeout(tick,1100);

  return ()=>{
    stopped=true;
    window.clearTimeout(pollID);
    window.removeEventListener('keydown',keys);
    stopClassroomTools?.();
  };
}

function statusBadgeText(value){
  return {
    present:'已签到',
    excused:'请假已通过',
    late:'已记录迟到'
  }[value]||'签到';
}
