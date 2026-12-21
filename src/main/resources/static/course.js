import {root, session, api, post, h, icon, role, status, statusBadge, badge, btn, aBtn, title, card, empty, table, field, area, select, checkbox, fileLink, active, clock, week, day, moment, shanghai, go, modal, info, toast, error, onClick} from './ui.js';

const path = encodeURIComponent;
const back = (label,link) => `<a class="back" href="${h(link)}">${icon('back')}${h(label)}</a>`;
const button = (label,key,id='',kind='text') => btn(label,kind,'button',`data-cmd="${key}" data-id="${h(id)}"`);
const teacher = () => session.user.role==='teacher';
const student = () => session.user.role==='student';
const choice = (rows,label) => [['','请选择'],...rows.map(x=>[x.id,label(x)])];
const stack = html => `<div class="form">${html}</div>`;
const assignPath=(id)=>'/assignments/'+path(id);
const coursePath=(id)=>'/sections/'+path(id);
const classUrl=id=>'#class/'+id;
const tile=(symbol)=>`<span class="tile-icon">${icon(symbol)}</span>`;

const courseTabs=[['lessons','课次与课堂'],['materials','资料与公告'],['work','作业与成绩'],['questions','课程问答']];
const staffTabs=[['roster','学生名单'],['review','复习清单']];
const studyTabs=[['attendance','我的出勤']];
const stateOptions=[['present','已签到'],['late','迟到'],['absent','缺勤'],['excused','请假']];

/**
 * 教学运行概览展示
 * 将后端返回的统计数据整理成页面内容。
 */
function teachingSummaryView(summary) {
  if (!summary) {
    return card('教学运行概览', empty('暂无教学统计数据'));
  }

  const overview = table(
      ['统计指标', '数量'],
      [
        ['教学班学生人数', h(summary.students ?? 0)],
        ['已发布作业', h(summary.assignments ?? 0)],
        ['已提交作业', h(summary.submitted ?? 0)],
        ['待处理作业', h(summary.pending ?? 0)],
        ['已批改作业', h(summary.graded ?? 0)],
        ['课堂反馈数量', h(summary.feedbackCount ?? 0)],
        ['尚未回复的问题', h(summary.unansweredQuestions ?? 0)]
      ]
  );

  const attendanceRows = (summary.attendance || []).map(item => [
    h(status(item.state)),
    h(item.total ?? 0)
  ]);

  const topicRows = (summary.topics || []).map(item => [
    h(item.rating ?? '未评级'),
    h(item.total ?? 0)
  ]);

  const recentRows = (summary.recentAssignments || []).map(item => [
    `<b>${h(item.title)}</b>`,
    h(moment(item.deadline)),
    h(item.submitted ?? 0),
    h(item.graded ?? 0)
  ]);

  return `
    <div class="grid two">
      ${card('教学数据统计', overview)}
      ${card(
      '课堂考勤统计',
      attendanceRows.length
          ? table(['出勤状态', '人数'], attendanceRows)
          : empty('暂无考勤记录')
  )}
      ${card(
      '知识点反馈统计',
      topicRows.length
          ? table(['反馈评分', '数量'], topicRows)
          : empty('暂无知识点反馈')
  )}
      ${card(
      '近期作业情况',
      recentRows.length
          ? table(['作业名称', '截止时间', '已提交', '已批改'], recentRows)
          : empty('暂无作业记录')
  )}
    </div>
  `;
}

export async function courseView(page,id,sub,extra,refresh) {
  if(page==='assignment')return assignmentView(id,refresh);
  if(page==='attendance')return attendanceView(id,refresh);
  if(page==='grades')return gradesView(id,sub,refresh);

  const data=await api(coursePath(id));
  const s=data.section;
  const canWrite=teacher()&&active(s);

  const tabs=[...courseTabs,...(student()?studyTabs:staffTabs)];
  const key=tabs.some(x=>x[0]===sub)?sub:'lessons';

  // 新增：教师进入学生名单页面时，获取教学运行概览
  let teachingSummary = null;

  if (key === 'roster' && teacher()) {
    try {
      teachingSummary = await api(coursePath(id) + '/teaching-summary');
    } catch (e) {
      console.error('获取教学运行概览失败：', e);
    }
  }

  let html=back('课程列表','#courses')+`<section class="course-banner"><div><span class="row">${badge(s.code,'mint')}${badge(active(s)?s.term:'已归档')}</span><h1>${h(s.title)}</h1><p>${h(s.description||s.title)}</p><small>${h(s.teacher+' · '+week(s.weekday)+' '+clock(s.starts)+'–'+clock(s.finishes)+' · '+s.room)}</small></div>
      <div class="actions">${data.peers?.length?select('当前教学班','peer',[[id,s.code],...data.peers.map(c=>[c.id,c.code+' · '+c.term])],id):''}${canWrite?button('创建课次','lesson','','primary')+(data.lessons.some(x=>x.state==='live')?aBtn('打开课堂',classUrl(data.lessons.find(x=>x.state==='live').id)):''):''}</div></section>
      <nav class="tabs" aria-label="课程导航">${tabs.map(([tab,label])=>`<a href="#course/${h(id)}/${tab}" ${tab===key?'aria-current="page"':''}>${label}</a>`).join('')}</nav>`;

  const headers = ['课次','日期','课件','课堂状态','操作'];

  if(key==='lessons'){
    html+=card('课次与课堂',data.lessons.length?table(headers,data.lessons.map(l=>[
      `<b>${h(l.title)}</b>${l.agenda?`<br><small>${h(l.agenda)}</small>`:''}${l.progress?`<br><small>${h('教学记录 · '+l.progress)}</small>`:''}`,
      h(day(l.held_on)),
      h(l.deck_name||'待选择'),
      statusBadge(l.state),
      `<div class="actions">
      ${canWrite&&l.state==='planned'?button('开始课堂','start',l.id,'primary'):''}
      ${l.state==='live'?aBtn(canWrite?'打开控制台':'进入课堂',classUrl(l.id),'primary'):''}
      ${l.state==='ended'&&l.deck_id?aBtn('回看课件',classUrl(l.id),'text'):''}
      ${canWrite?button('准备与记录','lesson',l.id)+aBtn('考勤','#attendance/'+l.id,'text'):''}
      ${!student()||l.state!=='planned'?aBtn('知识点反馈','#topics/'+l.id,'text')+aBtn('课堂练习','#ai-class/'+l.id,'text'):''}</div>`
    ])):empty('暂无课次',canWrite?'上传 PPTX 或 PDF 制作第一堂课。':'老师建好课次后会显示在这里。'),canWrite?button('上传课件','deck','','secondary'):'');
    if(student())html+=`<div class="actions mt">${aBtn('AI助学','#ai/'+id,'secondary')}${button('报告排课或名单问题','rosterRequest','','secondary')}</div>`;
    if(canWrite)html+=`<div class="actions mt">${aBtn('知识图谱管理','#ai-staff/'+id,'secondary')}</div>`;
    if((data.scheduleChanges||[]).length)html+=`<div class="mt">${card('近期排课变更',table(['原日期','调整后','说明'],data.scheduleChanges.map(c=>[h(day(c.original_on)),h(day(c.held_on)+' '+clock(c.starts)+' · '+c.room+' · '+c.teacher),h(c.reason)])))}</div>`;
    if(canWrite)html+=`<div class="mt">${card('课件库',table(['课件','页数'],data.decks.map(d=>[h(d.name),h(d.pages+' 页')])) )}</div>`;
  } else if(key==='materials'){

    const resources=data.resources.map(r=>`<div class="list-item">${tile('file')}<div class="item-copy"><b>${h(r.title)}</b><small>${h(r.chapter)}</small></div><div class="actions">
      ${r.link?aBtn('打开链接',r.link,'text','target="_blank" rel="noopener noreferrer"'):''}${fileLink(r.filename,r.media_id,id)}</div></div>`).join('');

    const notices=data.announcements.map(n=>`<div class="list-item">${tile('bell')}<div class="item-copy"><b>${h(n.title)}</b><small>${h(moment(n.created))}</small><p class="prose">${h(n.body)}</p></div></div>`).join('');

    html+=`<div class="grid two">${card('课程资料',resources||empty('暂无课程资料'),canWrite?button('添加资料','resource','','secondary'):'')}
      ${card('课程公告',notices||empty('暂无课程公告'),canWrite?button('发布公告','notice','','secondary'):'')}</div>`;

  } else if(key==='work'){

    html+=card('作业',table(['作业','截止时间',student()?'状态':'待批数','得分','操作'],data.assignments.map(a=>[
      `<a href="#assignment/${h(a.id)}"><b>${h(a.title)}</b></a>`,
      h(moment(a.deadline)),
      student()?statusBadge(a.my_state||'未提交'):h(a.pending),
      student()?h(a.score==null?'—':a.score+' / '+a.max_score):'—',
      aBtn(student()?'查看作业':'打开作业','#assignment/'+a.id,'text')
    ])),canWrite?button('布置作业','assignment','','primary'):'');

    if(canWrite)html+=`<div class="mt">${card('课程成绩','<p class="muted">录入或导入成绩草稿，核对后统一公布。</p>',aBtn('管理成绩','#grades/'+id))}</div>`;

    if(student())html+=`<div class="mt">${card('课程成绩',data.grade?`<p><b>${h(data.grade.score)} / 100</b></p>`:empty('课程成绩待公布'))}</div>`;

  } else if(key==='questions'){

    const rows=data.questions.map(q=>`<div class="list-item">${tile('chat')}<div class="item-copy"><b>${h(q.name)} ${q.personal?badge('私聊') :''}</b><small>${h([q.lesson_title,moment(q.created)].filter(Boolean).join(' · '))}</small>
      <p class="prose">${h(q.body)}</p>${q.answer?`<div class="callout mt"><p><b>教师回复</b> ${h(q.answer)}</p></div>`:''}</div>${canWrite?button(q.answer?'修改回复':'回复','answer',q.id):''}</div>`).join('');

    html+=card('课程问答',rows||empty('暂无提问'),student()&&active(s)?button('向老师提问','question','','primary'):'');

  } else if(key==='roster'){

    // 新增：教学运行概览，放在学生名单上方
    if(canWrite && teachingSummary) {
      html += `<div class="mt">${teachingSummaryView(teachingSummary)}</div>`;
    }

    html+=card('教学班学生 · '+data.roster.length+' 人','<input class="searchbar" type="search" placeholder="搜索姓名、学号或行政班" aria-label="搜索学生" data-roster-search>'+table(['学号','姓名','邮箱','行政班','学情'],data.roster.map(p=>[
      h(p.code),
      `<b>${h(p.name)}</b>`,
      h(p.email),
      h(p.cohort),
      teacher()?aBtn('查看学情','#grades/'+id+'/'+p.id,'text'):'—'
    ])));

    if(canWrite)html+=`<div class="mt">${card('请假 / 补签申请',table(['学生','课次','申请','状态','操作'],data.requests.map(r=>[
      h(r.name),
      h(r.lesson),
      `<b>${h(status(r.kind))}</b><p class="prose">${h(r.body)}</p>${r.answer?`<small>${h(r.answer)}</small>`:''}`,
      statusBadge(r.state),
      r.state==='pending'?button('处理','request',r.id):'—'
    ])))}</div>`;

  } else if(key==='review'){

    html+=card('课后复习安排',table(['原课次','原页码','安排复讲','状态','操作'],data.reviews.map(r=>[
      h(r.source_title),
      h('第 '+r.page_no+' 页'),
      h(r.target_title||'待安排下次课'),
      badge(r.resolved?'已复讲':'待复讲',r.resolved?'mint':'amber'),
      `<div class="actions">${aBtn('打开原页',classUrl(r.source_lesson)+'/'+r.page_no,'text')}${canWrite&&!r.resolved?button('标为已复讲','review',r.id):''}</div>`
    ])));

    html+=`<div class="mt">${card('知识点复习',table(['知识点','原课次','下次课','操作'],(data.topicReviews||[]).map(t=>[
      h(t.title),
      aBtn(t.source_title,'#topics/'+t.lesson_id,'text'),
      h(t.target_title||'待绑定下次课'),
      t.resolved?badge('已复讲','mint'):canWrite?button('标为已复讲','topicReview',t.id):badge('待复讲','amber')
    ])))}</div>`;

  } else if(key==='attendance'){

    html+=card('我的出勤',table(['课次','日期','出勤记录','操作'],data.lessons.map(l=>[
      h(l.title),
      h(day(l.held_on)),
      statusBadge(l.my_attendance),
      `<div class="actions">${active(s)?button('请假','leave',l.id)+button('补签','makeup',l.id):''}${l.state==='live'?aBtn('进入课堂',classUrl(l.id),'text'):''}</div>`
    ])));

  }

  const done=(msg='已保存')=>{toast(msg);refresh();};

  const handlers={

    deck:()=>modal('上传课堂课件',stack(field('PowerPoint / PDF','file','file','',{extra:'accept=".pptx,.pdf"'} )+'<p class="muted">支持 32 MB 以内、最多 100 页的 PPTX 或 PDF。上传后即可在课次中选用。</p>'),async(v,form)=>{
      const d=await post(coursePath(id)+'/decks',new FormData(form));
      done('课件已就绪，共 '+d.pages+' 页');
    },'上传并渲染'),

    lesson:(lessonId)=>{
      const lesson=data.lessons.find(l=>l.id===lessonId);

      modal(lesson?'课次准备与教学记录':'创建课次',stack(
              field('课次主题','title','text',lesson?.title||'')+
              field('上课日期','date','date',day(lesson?.held_on||shanghai()))+
              select('课件','deck',[['','稍后选课件'],...data.decks.map(d=>[d.id,d.name+' · '+d.pages+' 页'])],lesson?.deck_id||'',false)+
              area('知识点与教学计划','agenda',lesson?.agenda||'',false,3000)+
              (lesson?area('实际教学记录','progress',lesson.progress||'',false,3000):'')),
          async values=>{
            await post(lesson?'/live/'+path(lesson.id)+'/edit':coursePath(id)+'/lessons',values);
            done();
          });
    },

    start:async lesson=>{
      await post('/live/'+path(lesson)+'/status',{action:'start'});
      go('class/'+lesson);
    },

    resource:()=>modal('添加课程资料',stack(
        field('章节','chapter')+
        field('资料名称','title')+
        field('网页链接（可选）','link','url','',{required:false})+
        field('附件（可选）','file','file','',{required:false})
    ),async(v,form)=>{
      await post(coursePath(id)+'/resources',new FormData(form));
      done('资料已添加');
    }),

    notice:async()=>{
      const dash=await api('/dashboard');
      const others=dash.sections.filter(x=>x.id!==id&&active(x));

      modal('发布课程公告',stack(
          field('标题','title')+
          area('内容','body')+
          (others.length?`<fieldset><legend>同时发送到其他教学班</legend>${others.map(x=>checkbox(x.title+' · '+x.code,'sections',false,x.id)).join('')}</fieldset>`:'')
      ),async(v,form)=>{
        await post(coursePath(id)+'/announcement',{...v,sections:new FormData(form).getAll('sections')});
        done('公告已发布');
      },'发布');
    },

    assignment:async()=>{
      const dash=await api('/dashboard');
      const other=dash.sections.filter(x=>x.id!==id && active(x));

      modal('布置作业',stack(
          field('作业名称','title')+
          area('作业要求','body')+
          field('截止时间','deadline','datetime-local',shanghai())+
          field('满分','max_score','number',100,{extra:'min="1" max="1000" step="1"'})+
          checkbox('允许补交','allow_late')+
          checkbox('允许提交后更新','resubmit')+
          field('题目附件（可选）','file','file','',{required:false})+
          (other.length?`<fieldset><legend>同时发布到其他教学班</legend>${other.map(x=>checkbox(x.title+' · '+x.code,'sections',false,x.id)).join('')}</fieldset>`:'')
      ),async(v,form)=>{
        await post(coursePath(id)+'/assignments',new FormData(form));
        done('作业已发布');
      },'发布作业');
    },

    question:()=>modal('向老师提问',stack(
        select('关联课次','lesson',[['','整个课程'],...data.lessons.map(x=>[x.id,x.title])],'',false)+
        area('问题','body','',true,1200)+
        checkbox('仅自己和任课老师可见','personal')
    ),async v=>{
      await post(coursePath(id)+'/questions',v);
      done('问题已发送');
    },'提交'),

    answer:questionId=>modal('回复问题',stack(
        area('回复','answer',data.questions.find(q=>q.id===questionId)?.answer||'',true,2000)
    ),async v=>{
      await post('/questions/'+path(questionId)+'/answer',v);
      done('回复已保存');
    }),

    request:r=>modal('处理考勤申请',stack(
        select('处理结果','state',[['approved','通过'],['rejected','驳回']])+
        area('回复学生','answer','',true,700)
    ),async v=>{
      await post('/requests/'+path(r)+'/resolve',v);
      done('处理结果已发送');
    }),

    review:async review=>{
      await post('/review/'+path(review)+'/done');
      done('已标为复讲');
    },

    topicReview:async review=>{
      await post('/topic-review/'+path(review)+'/done');
      done('已标为复讲');
    },

    rosterRequest:()=>modal('报告排课或名单问题',area('问题描述','body','',true,1200),async v=>{
      await post('/requests',{kind:'roster',body:s.code+' · '+s.title+'：'+v.body});
      done('申请已提交');
    },'提交申请'),

    leave:lesson=>requestAttendance('leave',lesson,done),

    makeup:lesson=>requestAttendance('makeup',lesson,done)
  };

  return {
    caption:'课程详情',
    html,
    mount:()=>{
      bindCommands(handlers);

      const peer=root.querySelector('select[name=peer]');
      if(peer)peer.onchange=()=>go('course/'+peer.value+'/'+key);

      const search=root.querySelector('[data-roster-search]');
      if(search)search.oninput=()=>search.closest('section').querySelectorAll('tbody tr')
          .forEach(row=>row.hidden=!row.textContent.toLowerCase().includes(search.value.toLowerCase().trim()));
    }
  };
}

function requestAttendance(kind,lesson,done) {
  modal(kind==='leave'?'请假申请':'补签申请',area('说明原因','body','',true,1200),async v=>{
    await post('/requests',{...v,kind,lesson});
    done('申请已提交');
  },'提交申请');
}

async function assignmentView(id,refresh) {
  const data=await api(assignPath(id));
  const a=data.assignment;
  const mine=data.mine;

  let html=back('返回课程','#course/'+a.section_id+'/work')+
      title(a.title,'截止 '+moment(a.deadline)+' · 满分 '+a.max_score)+
      (card('作业要求',`<p class="prose">${h(a.body)}</p>${fileLink(a.filename,a.media_id,a.section_id)}
    <div class="mt">${badge(a.allow_late?'允许补交':'截止后停止提交')}</div>`));

  const handlers={};
  const done=(message)=>{toast(message);refresh();};

  if(student()){
    const controls=mine?.state==='graded'||(mine?.state==='submitted'&&!a.resubmit)?'':button(mine?.state==='submitted'?'更新提交':'填写作业','submit','','primary');

    html+=`<div class="mt">${card('我的提交',mine?`<div class="stack"><div>${statusBadge(mine.state)} ${h(moment(mine.submitted))}</div>
      <p class="prose">${h(mine.body)}</p>${fileLink(mine.filename,mine.media_id,a.section_id)}${mine.score!=null?`<b>得分 ${h(mine.score)} / ${h(a.max_score)}</b>`:''}
      ${mine.comment_text?`<p class="callout">${h(mine.comment_text)}</p>`:''}${fileLink(mine.note_file,mine.note_media,a.section_id)}</div>`:empty('还没有提交'),controls)}</div>`;

    handlers.submit=()=>{
      modal('填写作业',stack(
          area('提交内容','body',mine?.body||'',false)+
          field('附件','file','file','',{required:false})+
          select('提交方式','mode',mine?.state==='submitted'?[['submitted','更新提交']]:[['submitted','提交给老师'],['draft','保存草稿']],'submitted')
      ),async(v,form)=>{
        const result=await post(assignPath(id)+'/submit',new FormData(form));
        done(result.receipt?'已提交 · '+moment(result.receipt):'草稿已保存');
      },'保存');
    };

  }else{

    const missing=data.submissions.filter(s=>!s.state||['draft','returned'].includes(s.state));

    html+=`<div class="mt">${card('作业提交情况',table(['学生','状态','提交时间','分数','操作'],data.submissions.map(s=>[
      `<b>${h(s.name)}</b><br><small>${h(s.code)}</small>`,
      statusBadge(s.state||'未交'),
      h(moment(s.submitted)||'—'),
      h(s.score??'—'),
      ['submitted','graded'].includes(s.state)&&teacher()?button('查看与批改','grade',s.id):'—'
    ])),teacher()?button(missing.length+' 人未交','missing','','secondary')+button('提醒未交同学','remind','','secondary'):'')}</div>`;

    handlers.missing=()=>info('尚未交作业',table(['学号','学生','状态'],missing.map(x=>[
      h(x.code),h(x.name),statusBadge(x.state||'未交')
    ])));

    handlers.grade=person=>{
      const s=data.submissions.find(x=>x.id===person);

      modal('批改 · '+s.name,stack(
          `<div class="prose">${h(s.body)}</div>${fileLink(s.filename,s.media_id,a.section_id)}`+
          select('处理方式','mode',[['graded','评分并反馈'],['returned','退回订正']],'graded')+
          field('分数','score','number',s.score??'',{required:false,extra:`min="0" max="${h(a.max_score)}" step="0.01"`})+
          area('评语或订正要求','comment',s.comment_text||'',false,2000)+
          field('上传批注附件（可选）','file','file','',{required:false})+
          fileLink(s.note_file,s.note_media,a.section_id)
      ),async(v,form)=>{
        await post(assignPath(id)+'/grade/'+path(person),new FormData(form));
        done('批改结果已保存');
      });
    };

    handlers.remind=()=>modal('提醒未交同学','<p>向尚未提交作业的同学发送站内消息。</p>',async()=>{
      const res=await post(assignPath(id)+'/remind');
      done('已提醒 '+res.sent+' 人');
    },'发送提醒');
  }

  return {caption:'作业详情',html,mount:()=>bindCommands(handlers)};
}

async function attendanceView(id,refresh) {
  const data=await api('/attendance/'+path(id));
  const lesson=data.lesson;
  const windowOpen=lesson.attendance_until>Date.now();

  const html=back('返回课程','#course/'+lesson.section_id+'/roster')+
      title('考勤 · '+lesson.title,day(lesson.held_on),
          lesson.state==='live'?button(windowOpen?'结束签到':'开放签到',windowOpen?'close':'open','','primary'):'')+
      card('出勤名单',table(['学号','姓名','状态','原因','操作'],data.roster.map(p=>[
        h(p.code),
        h(p.name),
        statusBadge(p.state),
        h(p.reason),
        button('修正','correct',p.id)
      ])),badge(windowOpen?'签到中':'未开放',windowOpen?'mint':'neutral'));

  const done=m=>{toast(m);refresh();};

  return {
    caption:'课堂考勤',
    html,
    mount:()=>bindCommands({

      open:()=>modal('开放签到',field('签到时长（分钟）','minutes','number',5,{extra:'min="1" max="30"'}),
          async v=>{
            await post('/attendance/'+path(id)+'/window',{...v,action:'open'});
            done('签到已开放');
          },'开始签到'),

      close:()=>modal('结束签到','<p>结束后将未签到同学标为缺勤，可手工修正。</p>',async()=>{
        await post('/attendance/'+path(id)+'/window',{action:'close'});
        done('签到已结束');
      },'结束签到'),

      correct:studentId=>{
        const p=data.roster.find(r=>r.id===studentId);

        modal('修正 · '+p.name,stack(
            select('出勤状态','state',stateOptions,p.state||'present')+
            area('修正原因','reason','',true,500)
        ),async v=>{
          await post('/attendance/'+path(id)+'/person/'+path(studentId),v);
          done('考勤已修正');
        });
      }
    })
  };
}

async function gradesView(id,person,refresh) {
  if(person){
    const data=await api('/grades/'+path(id)+'/person/'+path(person));

    return {
      caption:'学生学情',
      html:back('返回学生名单','#course/'+id+'/roster')+
          title(data.person.name,data.person.code+' · '+data.person.cohort,button('发送跟进消息','remind','','primary'))+
          `<div class="grid two">${card('出勤',table(['课次','日期','状态'],data.attendance.map(a=>[
            h(a.title),h(day(a.held_on)),statusBadge(a.state)
          ])))}
       ${card('作业',table(['作业','提交状态','分数'],data.work.map(x=>[
            h(x.title),statusBadge(x.state),h(x.score??'—')
          ])))}</div>
       <div class="mt">${card('课堂反馈',table(['课次','页码','反馈'],data.feedback.map(x=>[
            h(x.title),h(x.page_no),h(x.note||'此页需要复讲')
          ])))}</div>`,

      mount:()=>bindCommands({
        remind:()=>modal('发送跟进消息',stack(field('主题','title')+area('留言','body')),async v=>{
          await post(coursePath(id)+'/remind/'+path(person),v);
          toast('站内消息已发送');
        },'发送')
      })
    };
  }

  const rows=await api('/grades/'+path(id));

  const html=back('返回课程','#course/'+id+'/work')+
      title('课程成绩','支持单独录入或使用 Excel 批量保存为草稿。',
          aBtn('下载成绩表','/api/grades/'+path(id)+'/export')+
          button('修改记录','history','','secondary')+
          button('导入 Excel','import','','secondary')+
          button('公布成绩','publish','','primary'))+
      card('学生成绩',table(['学号','姓名','成绩','状态','操作'],rows.map(p=>[
        h(p.code),
        h(p.name),
        h(p.score??'—'),
        badge(p.score==null?'待录入':p.published?'已公布':'草稿',p.published?'mint':'amber'),
        button('录入草稿','grade',p.id)
      ])));

  const done=m=>{toast(m);refresh();};

  return {
    caption:'成绩管理',
    html,
    mount:()=>bindCommands({

      grade:person=>{
        const p=rows.find(row=>row.id===person);

        modal('录入 · '+p.name,field('成绩（满分 100）','score','number',p.score??'',{extra:'min="0" max="100" step="0.01"'}),
            async v=>{
              await post('/grades/'+path(id)+'/person/'+path(person),v);
              done('成绩草稿已保存');
            });
      },

      history:async()=>{
        const rows=await api('/grades/'+path(id)+'/history');
        info('成绩修改记录',table(['学生','原成绩','新成绩','操作人','时间'],rows.map(g=>[
          h(g.name),h(g.score_before??'—'),h(g.score_after),h(g.grader),h(moment(g.created))
        ])))
      },

      import:()=>modal('导入成绩表',stack(
          field('成绩工作簿','file','file','',{extra:'accept=".xlsx"'})+
          '<p class="muted">下载模板，填写「成绩」表中的学号与分数。</p>'
      ),async(v,form)=>{
        await post('/grades/'+path(id)+'/import',new FormData(form));
        done('成绩草稿已保存');
      },'导入成绩'),

      publish:()=>modal('公布课程成绩','<p>向本教学班公布当前已录入的成绩，并发送站内消息。</p>',
          async()=>{
            const d=await post('/grades/'+path(id)+'/publish');
            done('已公布 '+d.published+' 条成绩');
          },'确认公布')
    })
  };
}

function bindCommands(handlers){
  root.querySelectorAll('[data-cmd]').forEach(el=>
      onClick(el,()=>handlers[el.dataset.cmd]?.(el.dataset.id))
  );
}