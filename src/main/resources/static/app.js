import {root,dialog,session,sessionReplacedEvent,refreshSession,refreshCommunityUnread,api,post,h,icon,brand,role,badge,btn,aBtn,field,area,select,checkbox,title,card,empty,active,clock,labelDate,week,day,moment,shanghai,chars,go,statusBadge,formData,onForm,onClick,modal,toast,error} from './ui.js';
import {adminView} from './admin.js';
import {loginScreen,profileSecurity,platformScreen} from './accounts.js';
import {courseView} from './course.js';
import {classroom} from './classroom.js';
import {learningView} from './learning.js';
import {mountChat} from './chat.js';
import {communityView} from './community.js';
import {aiLearningView} from './ai/index.js';
import {classroomPracticeView} from './ai/practice.js';
import {graphView} from './ai/graph.js';
import {libraryView} from './library.js';

const navigation = {
  student:[['home','学习工作台','home'],['schedule','我的课表','calendar'],['courses','我的课程','course'],['questions','我的疑问','flag'],['study','我的复习单','check'],['ai','AI 助学','spark'],['library','图书','course'],['requests','我的申请','list'],['community','社区','community'],['messages','消息中心','bell']],
  teacher:[['home','教学工作台','home'],['schedule','我的课表','calendar'],['courses','任教课程','course'],['community','社区','community'],['messages','消息中心','bell']],
  admin:[['home','教务工作台','home'],['community','社区','community'],['admin/users','账号与角色','people'],['admin/people','师生档案','people'],['admin/sections','课程与排课','course'],['admin/import','数据导入','import'],['admin/settings','教务基础资料','settings'],['admin/ops','通知与记录','list']]
};
let generation=0, cleanup=()=>{};
const roleName=()=>role(session.user?.role);
const homeLabel=()=>navigation[session.user.role][0][1];
const currentPath=()=>location.hash.slice(1).replace(/^\/+|\/+$/g,'')||'home';
const knownHash = /^(home|schedule|courses|course|assignment|attendance|grades|admin|questions|requests|messages|notice|profile|class|projector|topics|study|community|library|ai|ai-class|ai-staff)(\/|$)/;
const tabsHighlight=path=>{
  const page=path.split('/')[0];
  if(['course','assignment','grades','attendance','ai-staff'].includes(page))return 'courses';
  if(page==='ai-class')return 'ai';
  return ['community','library','ai'].includes(page)?page:path;
};

const subtitle = (s) => `${week(s.weekday)} ${clock(s.starts)}–${clock(s.finishes)} · ${s.room}`;
const userAvatar=(large=false)=>`<span class="avatar ${large?'large':''}">${session.avatar?
  `<img src="/api/profile/avatar?v=${encodeURIComponent(session.avatar)}" alt="">`:chars(session.user.name)}</span>`;
const dateAt=(value,days=0)=>new Date(+new Date(day(value)+'T12:00:00+08:00')+days*86400000);
const iso=value=>value.toISOString().slice(0,10);
const dowFor=value=>(dateAt(value).getUTCDay()+6)%7+1;

function occurrences(data,value){
  const weekday=dowFor(value), changes=data.changes||[];
  const regular=data.sections.filter(s=>active(s)&&s.weekday===weekday&&day(s.begins)<=value&&day(s.ends)>=value
    &&!changes.some(c=>c.section_id===s.id&&day(c.original_on)===value));
  const changed=changes.filter(c=>day(c.held_on)===value&&(session.user.role!=='teacher'||c.teacher_id===data.profile?.id))
    .map(c=>({...c,id:c.section_id,weekday,changed:true,substitute:c.regular_teacher!==c.teacher_id}));
  return [...regular,...changed].sort((a,b)=>clock(a.starts).localeCompare(clock(b.starts)));
}
function courseLink(row){return (row.substitute&&session.user.role==='teacher'&&row.lesson_id)?'#class/'+row.lesson_id:'#course/'+row.id;}

function shell(content,path,caption,noticeCount=0) {
  const curr=tabsHighlight(path);
  const items=navigation[session.user.role];
  const crumb=caption||items.find(([id])=>id===curr)?.[1]||'CampusFlow';
  return `<div class="app-shell"><aside id="sidebar" class="sidebar">${brand()}
   <nav aria-label="主导航">${items.map(([id,label,ico])=>{const count=id==='community'?(session.communityUnread?.count||0):0;return `<a href="#${id}" class="nav-item" ${curr===id?'aria-current="page"':''}>${icon(ico)}<span class="nav-text">${label}</span>${count>0?`<span class="nav-count" aria-label="${count} 条未读">${count>99?'99+':count}</span>`:''}</a>`;}).join('')}</nav>
   <div class="nav-footer"><a class="account-link" href="#profile">${userAvatar()}<span><b>${h(session.user.name)}</b><small>${h(session.schools.find(s=>s.id===session.school)?.name||'')} · ${roleName()}</small></span></a></div></aside>
   <div class="view"><header class="topbar"><div class="crumb">${btn('☰','icon-button mobile-menu','button','data-nav aria-label="打开导航"')}${icon('home')} <span aria-hidden="true">/</span> ${h(crumb)}</div><div class="bar-actions">
   <a href="#messages" class="icon-button" aria-label="消息中心" data-new="${noticeCount>0}">${icon('bell')}</a>
   <a href="#profile" aria-label="个人主页">${userAvatar()}</a></div></header>
   <main class="content" id="main" tabindex="-1">${content}</main></div></div>`;
}

const tile=(symbol,tone='')=>`<span class="tile-icon ${tone}">${icon(symbol)}</span>`;
const metric=(label,value,symbol,tone='')=>`<div class="metric">${tile(symbol,tone)}<div><b>${h(value)}</b><small>${h(label)}</small></div></div>`;
const item=(heading,desc,href,symbol='file',right='')=>`<${href?'a':'div'} class="list-item" ${href?'href="'+h(href)+'"':''}>${tile(symbol)}
 <span class="item-copy"><b>${h(heading)}</b>${desc?`<small>${h(desc)}</small>`:''}</span>${right|| (href?icon('arrow'):'')}</${href?'a':'div'}>`;

async function dashboard() {
  const data=await api('/dashboard');
  const user=session.user;
  const admin=user.role==='admin',teacher=user.role==='teacher';
  const scoped=data.sections.filter(active);
  const today=occurrences(data,data.date);
  const now=shanghai().slice(11,16);
  const upcoming=Array.from({length:42},(_,i)=>iso(dateAt(data.date,i)))
    .map(value=>occurrences(data,value).filter(s=>value!==data.date||clock(s.finishes)>=now).map(s=>({...s,date:value})))
    .flat()[0];
  const live=data.live?.[0];
  const greeting=(Number(now.slice(0,2))<12?'上午好':Number(now.slice(0,2))<18?'下午好':'晚上好')+'，'+user.name;
  const intro=admin?'维护师生账号、教学安排和本学期名单。':teacher?'安排今天的教学，跟进学生的课堂反馈。':'查看今天的课程和待办，继续你的学习。';
  const heroTitle=admin?'管理本学期教学':
    live?live.title:upcoming?upcoming.title:(teacher?'准备下一次课堂':'课程与课堂');
  const heroDesc=admin?'上传 Excel 名单，安排教学班和师生账号。':
    live?live.course+' · '+(teacher?'打开教师控制台，继续讲课':'进入课堂，跟随老师正在讲的课件'):
    upcoming?labelDate(upcoming.date)+' · '+clock(upcoming.starts)+' · '+upcoming.room+' · '+upcoming.teacher:(teacher?'在任教课程中建立课次，上传并放映课件。':'课程导入后，课表和资料会显示在这里。');
  const heroTag=admin?'教务管理':live?'课堂进行中':upcoming?'下一堂课':'课程安排';
  const heroAction=admin?aBtn('导入数据','#admin/import','light'):
    live?aBtn(teacher?'打开课堂控制台':'进入课堂','#class/'+live.id,'light'):
    upcoming?aBtn('打开课程',courseLink(upcoming),'light'):aBtn('查看课程','#courses','light');
  const hero=`<section class="hero">${badge(heroTag,'dark'+(live?' live':''))}<div><h2>${h(heroTitle)}</h2><p>${h(heroDesc)}</p></div><div class="actions">${heroAction}${!admin?aBtn('查看课表','#schedule','outline-light'):aBtn('查看教学班','#admin/sections','outline-light')}</div></section>`;
  const quick=admin?card('待核对事项',
    item('名单纠错',data.pending+' 条待处理','#admin/ops','list')+
    item('待关联档案',data.counts.unbound+' 份师生档案','#admin/people','people')+
    item('导入待核对',data.importProblems+' 条数据问题','#admin/import','import')+
    item('课程与教学班',scoped.length+' 个教学班','#admin/sections','course')):
    card('今日课表',today.length?`<div class="schedule-list">${today.map(s=>`<a class="slot" href="${h(courseLink(s))}"><span class="slot-time">${h(clock(s.starts))}</span><span><b>${h(s.title)}</b><small>${h(s.room+' · '+s.teacher)} ${s.changed?badge('已调整','amber'):''}</small></span>${icon('arrow')}</a>`).join('')}</div>`:empty('今天没有排课','可以在课表中查看本周安排。'),aBtn('完整课表','#schedule','text'));
  const metrics=admin?metric('学生档案',data.counts.students,'people')+metric('教师档案',data.counts.teachers,'people','blue')+metric('在用课程',data.counts.courses,'course','ochre')+metric('待绑定档案',data.counts.unbound,'flag','rose'):
    metric(teacher?'任教班级':'我的课程',scoped.length,'course')+metric('今日课次',today.length,'calendar','ochre')+metric(teacher?'待批作业':'待交作业',data.work.length,'list','blue')+metric('未读消息',data.notices.filter(x=>!x.seen).length,'bell','rose');
  const list=admin?card('最近操作',data.recent.length?data.recent.map(x=>item(x.action,moment(x.created)+' · '+x.detail,null,'list')).join(''):empty('暂无操作记录')):
    card(teacher?'待批作业':'学习待办',data.work.length?data.work.slice(0,4).map(x=>item(x.title,teacher?x.course+' · '+x.total+' 份待批':x.course+' · 截止 '+moment(x.deadline),'#assignment/'+x.id,'file')).join(''):empty(teacher?'暂无待批作业':'暂无待交作业'));
  const topicInsightEntries=teacher?(data.topicInsights||[]).slice(0,3).map(x=>
    item(x.title,x.lesson_name+' · '+x.total+' 人待巩固','#topics/'+x.id,'flag')):[];
  const slideInsightEntries=(data.insights||[]).slice(0,3).map(x=>
    item(x.title+' · 第 '+x.page_no+' 页',teacher?x.total+' 人反馈没听懂':x.note||'标记为没听懂','#class/'+x.id+'/'+x.page_no,'flag'));
  const insight=admin?card('最新消息',data.notices.length?data.notices.slice(0,4).map(x=>item(x.title,moment(x.created),x.link,'bell')).join(''):empty('暂无消息')):
    card(teacher?'课堂反馈':'最近标记的疑问',[...topicInsightEntries,...slideInsightEntries].join('')||empty('暂无课堂反馈'),
      teacher?'':aBtn('全部疑问','#questions','text'));
  const needsProfile=!admin&&!data.profile?`<div class="callout" style="margin-bottom:14px">${icon('help')}<div><b>账号已开通，待关联教务档案</b><p>请联系学校管理员核对你的学号或教师号和课表。</p></div>${teacher?'':aBtn('申请纠错','#requests','secondary')}</div>`:'';
  const pendingItems=(data.pendingItems||[]).map(x=>teacher?
    item('考勤申请 · '+x.name,x.title||'', '#course/'+x.section_id+'/roster','list'):
    item('课后反馈 · '+x.title,x.total+' 个知识点待反馈','#topics/'+x.id,'flag')).join('');
  const pendingQuestions=teacher?(data.pendingQuestions||[]).map(x=>item('待答疑 · '+x.name,x.body,'#course/'+x.section_id+'/questions','chat')).join(''):'';
  const news=admin?'':`<div class="grid cols mt">${card(teacher?'待处理申请与答疑':'待填反馈',(pendingItems+pendingQuestions)||empty('暂无待处理事项'))}
    ${card('最新通知',data.notices.length?data.notices.slice(0,4).map(x=>item(x.title,moment(x.created),x.link,'bell')).join(''):empty('暂无通知'),aBtn('全部消息','#messages','text'))}</div>`;
  return {caption:homeLabel(),notices:data.notices.filter(x=>!x.seen).length, html:title(greeting,intro,`<span class="date-pill">${icon('calendar')}${h(labelDate(data.date))}</span>`)+needsProfile+
    `<div class="grid cols">${hero}${quick}</div><div class="metric-row">${metrics}</div><div class="grid cols">${list}${insight}</div>${news}`};
}

async function courses() {
  const data=await api('/dashboard');
  const groups=data.sections;
  const teacher=session.user.role==='teacher';
  const terms=[...new Set(groups.map(x=>x.term))];
  const content=groups.map((s,i)=>`<a class="course-tile" href="#course/${h(s.id)}" data-term="${h(s.term)}" data-words="${h([s.title,s.code,s.teacher,s.cohort].join(' '))}">
   <div class="row">${tile('course',['','ochre','blue'][i%3])}<div class="right">${badge(active(s)?s.term:'已归档')}</div></div>
   <div><small>${h(s.code)}</small><h2>${h(s.title)}</h2></div><p>${h(s.description||s.teacher)}</p><small>${h(subtitle(s))}</small></a>`).join('');
  return {caption:teacher?'任教课程':'我的课程',html:title(teacher?'任教课程':'我的课程','按教学班查看课次、课件、作业和课堂反馈。')+
    `<div class="row" style="margin-bottom:13px"><input class="searchbar" type="search" aria-label="搜索课程" placeholder="搜索课程、班号或教师" data-search><select style="width:auto" aria-label="按学期筛选" data-term><option value="">全部学期</option>${terms.map(t=>`<option>${h(t)}</option>`).join('')}</select></div>
    <div class="grid three course-cards">${content}</div><div data-none ${groups.length?'hidden':''}>${empty('暂无符合条件的课程')}</div>`,
    mount:()=>{
      const search=root.querySelector('[data-search]'),select=root.querySelector('select[data-term]');
      const filter=()=>{
        let total=0;
        root.querySelectorAll('.course-tile').forEach(el=>{el.hidden=!(el.dataset.words.toLowerCase().includes(search.value.toLowerCase())&&(!select.value||el.dataset.term===select.value));if(!el.hidden)total++;});
        root.querySelector('[data-none]').hidden=total!==0;
      };
      search.oninput=filter;select.onchange=filter;
    }};
}

async function schedule() {
  const data=await api('/dashboard');
  const today=day(data.date);
  let shift=0,dayView=matchMedia('(max-width: 650px)').matches,picked=dowFor(today)-1;
  const render=()=>{
    const first=dateAt(today,1-dowFor(today)+shift*7);
    const last=dateAt(iso(first),6);
    const display=t=>iso(t).slice(5).replace('-',' 月 ')+' 日';
    const sectionDay=i=>{
      const date=iso(dateAt(iso(first),i));
      const rows=occurrences(data,date);
      return `<section class="weekday ${date===today?'today':''}"><header>${week(i+1)} · ${date.slice(5)}</header>${rows.map(x=>`<a class="week-course" href="${h(courseLink(x))}"><small>${h(clock(x.starts)+'–'+clock(x.finishes))}</small><b>${h(x.title)}</b>
        <small>${h(x.room+' · '+x.teacher)}</small>${x.changed?badge('调课 / 代课','amber'):''}</a>`).join('')}${dayView&&!rows.length?empty('当天暂无课程'):''}</section>`;
    };
    const teachingWeek=data.term?1+Math.floor((+first-+dateAt(data.term.begins,1-dowFor(data.term.begins)))/604800000):0;
    const heading=(teachingWeek>0&&day(data.term.ends)>=iso(first)?'第 '+teachingWeek+' 教学周 · ':'')+display(first)+' 至 '+display(last);
    const dayChoices=Array.from({length:7},(_,i)=>btn(week(i+1),i===picked?'primary':'secondary','button',`data-day="${i}"`)).join('');
    root.querySelector('[data-week]').innerHTML=card(heading,dayView?
      `<div class="actions day-picker">${dayChoices}</div>${sectionDay(picked)}`:
      `<div class="wide-week"><div class="week-grid">${Array.from({length:7},(_,i)=>sectionDay(i)).join('')}</div></div>`,
      `<div class="actions">${btn(dayView?'周视图':'日视图','secondary','button','data-view')}${btn('上一周','secondary','button','data-shift="-1"')}${btn('本周','secondary','button','data-shift="0"')}${btn('下一周','secondary','button','data-shift="1"')}</div>`);
    root.querySelectorAll('[data-shift]').forEach(b=>b.onclick=()=>{const amount=Number(b.dataset.shift);shift=amount===0?0:shift+amount;render();});
    root.querySelectorAll('[data-day]').forEach(b=>b.onclick=()=>{picked=Number(b.dataset.day);render();});
    root.querySelector('[data-view]').onclick=()=>{dayView=!dayView;render();};
  };
  return {caption:'我的课表',html:title('我的课表','选择一节课，查看教室、课次及课程资料。')+'<div data-week></div>',mount:render};
}

async function messages() {
  const rows=await api('/notifications');
  return {caption:'消息中心',html:title('消息中心','查看课程变更、作业提醒与申请结果。',rows.some(x=>!x.seen)?btn('全部标为已读','secondary','button','data-read'):'')+card('消息',rows.length?rows.map(x=>item(x.title,moment(x.created),x.link,'bell',x.seen?badge('已读'):badge('未读','mint'))).join(''):empty('暂无消息')),
    mount:()=>onClick(root.querySelector('[data-read]'),async()=>{await post('/notifications/read');route();})};
}
async function notice(id) {
  const n=await api('/notices/'+encodeURIComponent(id));
  return {caption:'通知详情',html:`<a class="back" href="#messages">${icon('back')}消息中心</a>`+title(n.title,moment(n.created))+card('通知内容',`<p class="prose">${h(n.body)}</p>`)};
}
async function questions() {
  const data=await api('/questions/mine');
  return {caption:'我的疑问',html:title('我的疑问','回看课堂上标记的问题和原始课件位置。')+
    card('课堂标记',data.length?data.map(x=>item(x.title+' · 第 '+x.page_no+' 页',x.course+' · '+(x.note||'标记为没听懂'),'#class/'+x.lesson+'/'+x.page_no,'flag')).join(''):empty('还没有课堂标记','课堂上点「这里没听懂」即可留下记录。'))};
}
async function requests() {
  const rows=await api('/requests');
  const kinds={roster:'名单纠错',leave:'请假',makeup:'补签'};
  return {caption:'我的申请',html:title('我的申请','查看课表纠错、请假与补签的处理进度。',btn('报告名单问题','primary','button','data-roster'))+
    card('申请记录',rows.length?rows.map(x=>`<div class="list-item">${tile('list')}<div class="item-copy"><b>${h(kinds[x.kind])} ${h(x.lesson||'')}</b><small>${h(moment(x.created))}</small><p class="prose">${h(x.body)}</p>${x.answer?`<p class="callout">${h(x.answer)}</p>`:''}</div>${statusBadge(x.state)}</div>`).join(''):empty('暂无申请')),
    mount:()=>onClick(root.querySelector('[data-roster]'),()=>modal('名单纠错',area('说明缺少或错误的课程、班级','body','',true,1200),async v=>{await post('/requests',{...v,kind:'roster'});toast('申请已提交');route();},'提交申请'))};
}

function profile() {
  const p=session.profile,user=session.user;
  const security=profileSecurity();
  const school=session.schools.find(item=>item.id===session.school);
  const accessLinks=user.role==='admin'?
    [['教务工作台','#home','home'],['师生档案','#admin/people','people'],['数据导入','#admin/import','import']]:
    [['我的课表','#schedule','calendar'],[user.role==='teacher'?'任教课程':'我的课程','#courses','course'],
      ['消息中心','#messages','bell']];
  const facts=[
    ['学校',school?.name],['身份',roleName()],
    [user.role==='teacher'?'教师号':'学号',p?.code],['年级',p?.grade],['行政班',p?.cohort],['专业',p?.program]
  ].filter(([,value])=>value);
  const archive=card('教务档案',`<dl class="profile-points">${facts.map(([key,value])=>`<div><dt>${h(key)}</dt><dd>${h(value)}</dd></div>`).join('')}</dl>`
    +(!p&&user.role!=='admin'?'<p class="muted mt">请联系学校管理员关联教务档案。</p>':''));
  const shortcuts=card('常用入口',`<div class="profile-links">${accessLinks.map(([label,href,marker])=>
    `<a class="profile-link" href="${href}"><span>${icon(marker)}</span><b>${h(label)}</b>${icon('arrow')}</a>`).join('')}</div>`);
  const hero=`<section class="profile-cover"><div class="profile-person">${userAvatar(true)}<div><h1>${h(user.name)}</h1>
    <p class="profile-affiliation">${h([school?.name,roleName(),p?.code].filter(Boolean).join(' · '))}</p></div></div>
    <div class="actions profile-actions">${btn('更换头像','secondary','button','data-avatar')}
    ${btn('退出登录','secondary','button','data-logout')}</div></section>`;
  return {caption:'个人主页',html:`<div class="profile-page">${hero}<div class="profile-grid">
    ${archive}${security.html}</div><div class="profile-shortcuts">${shortcuts}</div>
    <div data-chat-host></div></div>`,
    mount:()=>{
      onClick(root.querySelector('[data-logout]'),async()=>{Object.assign(session,await post('/auth/logout'));go('login');route();});
      onClick(root.querySelector('[data-avatar]'),()=>modal('修改头像',field('头像图片','file','file','',{extra:'accept="image/png,image/jpeg,image/gif"'}),
        async(v,form)=>{Object.assign(session,await post('/profile/avatar',new FormData(form)));toast('头像已更新');route();}));
      security.mount(route);
      return mountChat(root.querySelector('[data-chat-host]'));
    }};
}

async function route(options) {
  cleanup();cleanup=()=>{};
  const turn=++generation;
  let path=currentPath();
  if(location.pathname==='/platform'){
    try{
      const dispose=await platformScreen(route,()=>turn===generation);
      if(typeof dispose==='function'){
        if(turn===generation)cleanup=dispose;
        else dispose();
      }
    }catch(err){if(turn===generation)root.innerHTML='<main class="initial">'+empty(err.message)+'</main>';}
    return;
  }
  if(!session.user){loginScreen(path==='reset'||path==='reset-email',location.pathname==='/school-admin',route,path==='reset-email');return;}
  if(!knownHash.test(path))path='home';
  const [page,id,sub]=path.split('/');
  if(page==='class'||page==='projector'){
    root.innerHTML='<main class="initial">正在打开课堂…</main>';
    try{const result=await classroom(id,sub,page==='projector',()=>turn===generation);if(turn===generation)cleanup=result||(()=>{});}
    catch(err){if(turn===generation)root.innerHTML=shell(empty(err.message,'',aBtn('返回课程','#courses')),path,'课堂');}
    return;
  }
  const unread=refreshCommunityUnread();
  root.innerHTML=shell('<div class="loading"><span class="loader"></span> 正在加载</div>',path);
  try{
    let view;
    switch(page){
      case 'home':view=await dashboard();break;
      case 'courses':view=await courses();break;
      case 'library':view=await libraryView(id,sub,route);break;
      case 'schedule':view=await schedule();break;
      case 'messages':view=await messages();break;
      case 'notice':view=await notice(id);break;
      case 'questions':view=await questions();break;
      case 'topics':case 'study':view=await learningView(page,id,route);break;
      case 'ai':view=await aiLearningView(id,sub,route,path.split('/')[3]);break;
      case 'ai-class':view=await classroomPracticeView(id,route);break;
      case 'ai-staff':view=await graphView({id},null,route,true);break;
      case 'requests':view=await requests();break;
      case 'profile':view=profile();break;
      case 'community':view=await communityView(path,route);break;
      case 'admin':view=await adminView(id,route);break;
      default:view=await courseView(page,id,sub,path.split('/')[3],route);
    }
    await unread;
    if(turn!==generation)return;
    root.innerHTML=shell(view.html,path,view.caption,view.notices);
    root.querySelector('[data-nav]').onclick=()=>root.querySelector('#sidebar').classList.toggle('open');
    const dispose=view.mount?.();
    if(typeof dispose==='function')cleanup=dispose;
    window.scrollTo(0,typeof options?.keepScroll==='number'?options.keepScroll:0);
  }catch(err){
    await unread;
    if(turn!==generation)return;
    if(err.status===401){await refreshSession();if(!session.user){go('login');loginScreen(false,location.pathname==='/school-admin',route);return;}}
    root.innerHTML=shell(empty(err.message,'',aBtn('返回工作台','#home')),path,'CampusFlow');
  }
}

document.querySelector('.skip').addEventListener('click', event => {
  event.preventDefault();
  document.querySelector('#main')?.focus();
});
window.addEventListener('hashchange',route);

const showReplacedMessage=()=>toast('该账号已在其他设备登录，当前设备已退出。','error');
function leaveReplacedSession() {
  if(!session.user&&!session.platform)return;
  Object.assign(session,{user:null,platform:false,profile:null,communityUnread:{count:0,messages:0},sessionReplaced:true});
  if(dialog.open)dialog.close();
  history.replaceState(null,'','#login');
  route();
  showReplacedMessage();
}

let checkingSession=false;
async function checkSession() {
  if(document.hidden||checkingSession||(!session.user&&!session.platform))return;
  const csrf=session.csrf;
  checkingSession=true;
  try {
    const state=await api('/auth/status');
    if(state.sessionReplaced&&csrf===session.csrf)leaveReplacedSession();
  } catch {} finally {checkingSession=false;}
}

window.addEventListener(sessionReplacedEvent,leaveReplacedSession);
document.addEventListener('visibilitychange',checkSession);
setInterval(checkSession,5000);
refreshSession().then(()=>{
  route();
  if(session.sessionReplaced)showReplacedMessage();
}).catch(err=>{root.innerHTML=`<main class="initial">${empty('CampusFlow 暂时无法连接',err.message)}</main>`;});
