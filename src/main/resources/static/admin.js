import {root,h,icon,api,post,role,active,clock,week,day,moment,field,area,checkbox,select,badge,statusBadge,btn,aBtn,empty,title,card,table,modal,info,toast,onForm,onClick,error} from './ui.js';

const kinds=[['student','学生'],['teacher','教师']];
const fullDays=Array.from({length:7},(_,i)=>[i+1,week(i+1)]);
const action=(label,key,id,cls='text')=>btn(label,cls,'button',`data-action="${key}" data-id="${h(id)}"`);
const opts=(rows,label)=>[['','请选择'],...rows.map(x=>[x.id,label(x)])];
let entity='sections';
const pages={users:'账号与角色',people:'师生档案',sections:'课程与排课',import:'批量导入',ops:'通知与记录',settings:'教务基础资料'};
const entityNames={sections:'教学班',courses:'课程',terms:'学期',people:'档案'};
const pathId=encodeURIComponent;

function searchable(tableHtml,label='搜索姓名、邮箱或编号') {
  return `<div class="row" style="margin-bottom:11px"><input class="searchbar" type="search" placeholder="${h(label)}" aria-label="${h(label)}" data-search></div>`+tableHtml;
}

function search() {
  const box=root.querySelector('[data-search]');
  if(box)box.oninput=()=>root.querySelectorAll('tbody tr').forEach(row=>row.hidden=!row.textContent.toLowerCase().includes(box.value.trim().toLowerCase()));
}

export async function adminView(page,refresh) {
  page=pages[page]?page:'users';
  if(page==='import')return importing();
  const data=await api('/admin');
  const plans=['sections','people','settings'].includes(page)?await api('/admin/planning'):null;
  if(page==='settings')return settings(data,plans,refresh);
  data.plans=plans;
  const caption=pages[page];
  let html,handlers={};
  const finish=(message='已保存')=>{toast(message);refresh();};

  if(page==='users'){
    html=title(caption,'管理本校账号状态，核对申请人身份后为师生重置密码。')+card('账号列表',searchable(table(
      ['账号','身份','档案','状态','操作'],data.users.map(u=>[
        `<b>${h(u.profile_name||u.username||u.name)}</b><br><small>${u.email_bound?'邮箱已验证':'未绑定邮箱'}</small>`,
        badge(role(u.role),u.role==='teacher'?'mint':'neutral'),
        u.code?h(u.code+' · '+u.profile_name):u.role==='admin'?'系统账号':badge('待关联','amber'),
        u.active?badge('已启用','mint'):badge('已停用','amber'),
        u.role==='admin'?'由平台管理':`<div class="actions">${action('账号状态','role',u.id)}${u.code&&u.active?action('重置密码','reset',u.id):''}</div>`
      ]))));
    handlers.role=id=>{
      const u=data.users.find(a=>a.id===id);
      modal('账号状态',`<div class="form"><p>${h(u.profile_name||u.name)}</p>${checkbox('启用账号','active',u.active)}</div>`,
        async values=>{await post('/admin/users/'+pathId(id),values);finish('账号状态已更新');});
    };
    handlers.reset=id=>{
      const u=data.users.find(a=>a.id===id);
      modal('重置密码 · '+(u.profile_name||u.name),`<div class="form"><p>原密码将失效。请把临时密码单独发给本人。</p>
        ${checkbox('我已核对申请人身份','verified')}</div>`,
        async values=>{
          const account=await post('/admin/users/'+pathId(id)+'/reset',values);
          document.querySelector('#dialog').close();
          showCredentials([account]);
          return false;
        },'确认重置');
    };
  }
  if(page==='people'){
    html=title(caption,'师生档案按学号或教师号管理，新增档案时会自动开通登录。',
      action('新建档案','edit','', 'primary')+aBtn('批量导入','#admin/import'))+
      card('档案列表',searchable(table(['身份','编号与姓名','邮箱','年级班级 / 专业','账号','操作'],data.people.map(p=>[
        badge(role(p.kind)),`<b>${h(p.name)}</b><br><small>${h(p.code)}</small>`,h(p.email.endsWith('.invalid')?'—':p.email),h([p.cohort,p.program].filter(Boolean).join(' · ')),
        p.archived?badge('已归档'):p.linked_user?badge('已关联','mint'):badge('待关联','amber'),
        `<div class="actions">${action('编辑','edit',p.id)}${action(p.archived?'恢复':'归档','archive',p.id)}</div>`
      ]))));
    handlers.edit=id=>edit('people',data.people.find(x=>x.id===id),data,finish);
    handlers.archive=id=>archive('people',data.people.find(x=>x.id===id),finish);
  }
  if(page==='sections'){
    const tabs=`<div class="tabs" aria-label="教务目录">${['sections','courses','terms'].map(id=>`<a href="#admin/sections" data-action="switch" data-id="${id}" ${id===entity?'aria-current="page"':''}>${entityNames[id]}</a>`).join('')}</div>`;
    let rows,headers;
    if(entity==='sections'){
      headers=['教学班','学期与教师','上课安排','行政班','状态','操作'];
      rows=data.sections.map(s=>[`<b>${h(s.title)}</b><br><small>${h(s.code)}</small>`,h(s.term+' · '+s.teacher),
        h(week(s.weekday)+' '+clock(s.starts)+'–'+clock(s.finishes))+`<br><small>${h(s.room)}</small>`,h(s.cohort),s.archived?badge('已归档'):badge('开课中','mint'),
        `<div class="actions">${action('编辑','edit',s.id)}${action('名单','roster',s.id)}${s.archived?'':action('调课 / 代课','reschedule',s.id)}${action(s.archived?'恢复':'归档','archive',s.id)}</div>`]);
    }else if(entity==='terms'){
      headers=['学期','开始日期','结束日期','操作'];
      rows=data.terms.map(t=>[`<b>${h(t.name)}</b>${plans.currentTerm[0]?.setting_value===t.id?' '+badge('当前学期','mint'):''}`,h(day(t.begins)),h(day(t.ends)),action('编辑','edit',t.id)]);
    }else{
      headers=['课程号','名称','简介','状态','操作'];
      rows=data.courses.map(c=>[h(c.code),`<b>${h(c.title)}</b>`,h(c.description),c.archived?badge('已归档'):badge('在用','mint'),
        `<div class="actions">${action('编辑','edit',c.id)}${action(c.archived?'恢复':'归档','archive',c.id)}</div>`]);
    }
    html=title(caption,'按学期维护课程、开课和每个教学班的学生名单。',action('新建'+entityNames[entity],'edit','', 'primary')+aBtn('批量导入','#admin/import'))+
      tabs+card(entityNames[entity]+'列表',searchable(table(headers,rows),'搜索当前列表'));
    handlers.switch=id=>{entity=id;refresh();};
    handlers.edit=id=>edit(entity,data[entity].find(x=>x.id===id),data,finish);
    handlers.archive=id=>archive(entity,data[entity].find(x=>x.id===id),finish);
    handlers.roster=id=>roster(data.sections.find(x=>x.id===id),data,finish);
    if(entity==='sections'&&plans.changes.length)html+=`<div class="mt">${card('近期调课与代课',table(['教学班','原日期','实际安排','教师','原因','操作'],plans.changes.map(c=>[
      h(c.code),h(day(c.original_on)),h(day(c.held_on)+' '+clock(c.starts)+' · '+c.room),h(c.teacher),h(c.reason),
      action('编辑','reschedule',c.section_id+'|'+c.id)
    ])))}</div>`;
    handlers.reschedule=key=>{
      const [id,change]=key.split('|');
      reschedule(data.sections.find(x=>x.id===id),data,plans,finish,plans.changes.find(x=>x.id===change));
    };
  }
  if(page==='ops'){
    html=title(caption,'发布通知、处理名单纠错并查看教务操作历史。',action('发布通知','announce','', 'primary'))+
      card('名单纠错申请',table(['学生','问题','提交时间','状态','操作'],data.requests.map(r=>[h(r.name),`<p class="prose">${h(r.body)}</p>${r.answer?`<small>${h(r.answer)}</small>`:''}`,
        h(moment(r.created)),statusBadge(r.state),r.state==='pending'?action('处理','resolve',r.id):'—'])))+
      `<div class="mt">${card('操作记录',table(['时间','操作人','动作','详细'],data.audit.map(a=>[h(moment(a.created)),h(a.operator||'系统'),h(a.action),h(a.detail)])))}</div>`;
    handlers.announce=()=>modal('发布通知',`<div class="form">${field('标题','title')}${select('接收对象','audience',[['all','全校'],['student','全体学生'],['teacher','全体教师'],['cohort','指定行政班'],['year','指定年级']])}${field('行政班 / 年级（按接收对象填写）','cohort','text','',{required:false})}${area('正文','body')}</div>`,
      async values=>{await post('/admin/announcement',values);finish('通知已发布');},'发布通知');
    handlers.resolve=id=>modal('处理名单纠错',`<div class="form">${select('处理结果','state',[['approved','通过'],['rejected','驳回']])}${area('回复学生','answer','',true,700)}</div>`,
      async values=>{await post('/admin/request/'+pathId(id),values);finish('申请已处理');},'保存结果');
  }
  return {caption,html,mount:()=>{
    search();
    root.querySelectorAll('[data-action]').forEach(el=>el.addEventListener('click',async e=>{
      e.preventDefault();
      try{await handlers[el.dataset.action]?.(el.dataset.id);}catch(err){error(err);}
    }));
  }};
}

function edit(kind,row,data,finish){
  const record=row||{};
  const o=(name,key,type='text',attrs={})=>field(name,key,type,record[key]??'',attrs);
  let form;
  if(kind==='people')form=`${select('档案类型','kind',kinds,record.kind||'student',true,row?'disabled':'')}
    ${o('学号 / 教师号','code')}${o('姓名','name')}${row?'':field('姓名缩写（可选）','initials','text','',{required:false,extra:'maxlength="32"'})}
    <div class="grid two">${o('行政班','cohort','text',{required:false,extra:'list="cohorts-list"'})}${o('专业','program','text',{required:false})}</div>`;
  if(kind==='terms')form=`${o('学期名称','name')}<div class="grid two">${o('开始日期','begins','date')}${o('结束日期','ends','date')}</div>`;
  if(kind==='courses')form=`${o('课程编号','code')}${o('课程名称','title')}${area('简介','description',record.description||'',false,2000)}`;
  const rooms=(data.plans?.classrooms||[]).map(x=>x.name);
  const cohorts=(data.plans?.cohorts||[]).map(x=>x.name);
  if(kind==='sections')form=`
    <div class="grid two">${select('学期','term_id',opts(data.terms,x=>x.name),record.term_id)}${select('课程','course_id',opts(data.courses.filter(active),x=>x.code+' · '+x.title),record.course_id)}</div>
    <div class="grid two">${o('教学班号','code')}${select('任课教师','teacher_id',opts(data.people.filter(x=>x.kind==='teacher'&&active(x)),x=>x.code+' · '+x.name),record.teacher_id)}</div>
    <div class="grid two">${o('行政班','cohort','text',{required:false,extra:'list="cohorts-list"'})}${select('星期','weekday',fullDays,record.weekday||1)}</div>
    ${select('使用节次','period',[['','自定义时间'],...(data.plans?.periods||[]).map(x=>[x.id,x.name+' · '+clock(x.starts)+'–'+clock(x.finishes)])],'',false)}
    <div class="grid two">${field('开始时间','starts','time',clock(record.starts))}${field('结束时间','finishes','time',clock(record.finishes))}</div>${o('教室','room','text',{extra:'list="rooms-list"'})}`;
  form+=`<datalist id="rooms-list">${rooms.map(x=>`<option value="${h(x)}">`).join('')}</datalist>
    <datalist id="cohorts-list">${cohorts.map(x=>`<option value="${h(x)}">`).join('')}</datalist>`;
  modal((row?'编辑':'新建')+entityNames[kind],`<div class="form">${form}</div>`,async values=>{
    if(row){values.id=row.id;if(kind==='people')values.kind=row.kind;}
    const result=await post('/admin/catalog/'+kind,values);
    finish();
    if(result.account){
      document.querySelector('#dialog').close();
      showCredentials([result.account]);
      return false;
    }
  });
  if(kind==='sections'){
    const fields=document.querySelector('#dialog form').elements;
    fields.period.onchange=()=>{
      const p=data.plans.periods.find(x=>x.id===fields.period.value);
      if(p){fields.starts.value=clock(p.starts);fields.finishes.value=clock(p.finishes);}
    };
  }
}

function archive(kind,row,finish) {
  const label=row.archived?'恢复':'归档';
  modal(label+entityNames[kind],`<p>${label}「${h(row.title||row.name||row.code)}」？</p>`,async()=>{
    await post('/admin/catalog/'+kind+'/'+pathId(row.id)+'/archive',{archived:!row.archived});finish('已'+label);
  },label);
}

async function roster(section,data,finish){
  const members=await api('/admin/roster/'+pathId(section.id));
  const membersIds=new Set(members.map(x=>x.id));
  const candidates=data.people.filter(p=>p.kind==='student'&&active(p)&&!membersIds.has(p.id));
  const allStudents=data.people.filter(p=>p.kind==='student'&&active(p));
  const classes=data.sections.filter(s=>s.id!==section.id&&active(s));
  const name=x=>x.code+' · '+x.name;
  const cohorts=[...new Set(allStudents.map(x=>x.cohort).filter(Boolean))];
  modal(section.code+' · 学生名单',`<div class="form">${table(['学号','姓名','行政班'],members.map(p=>[h(p.code),h(p.name),h(p.cohort)]))}
    ${select('名单操作','action',[['add','加入学生'],['cohort','加入整个行政班'],['remove','退课'],['transfer','调班']])}
    <div data-roster-fields></div></div>`,async values=>{
    const response=await post('/admin/roster/'+pathId(section.id),values);
    finish('已处理 '+response.changed+' 条选课记录');
  },'执行操作');
  const form=document.querySelector('#dialog form');
  const fields=form.querySelector('[data-roster-fields]');
  function update(){
    const action=form.elements.action.value;
    fields.innerHTML=action==='cohort'?select('行政班','cohort',[['','请选择'],...cohorts.map(x=>[x,x])]):
      `<div class="form">${select('学生','student_id',opts(action==='add'?candidates:members,name))}
      ${action==='transfer'?select('调入教学班','target',opts(classes,s=>s.code+' · '+s.title)):''}</div>`;
  }
  form.elements.action.onchange=update;update();
}

function showCredentials(accounts){
  const rows=accounts.map(a=>[h(role(a.role)),h(a.code),h(a.name),`<code>${h(a.password)}</code>`]);
  info('本次发放的初始密码',`<p>请把密码单独发给本人。师生使用初始密码登录后，可在个人中心修改密码。</p>${table(['身份','编号','姓名','初始密码'],rows)}
    <div class="actions mt">${btn('下载初始密码清单','primary','button','data-download-credentials')}</div>`);
  onClick(document.querySelector('[data-download-credentials]'),()=>{
    const lines=['身份\t编号\t姓名\t初始密码',...accounts.map(a=>[role(a.role),a.code,a.name,a.password]
      .join('\t'))];
    const url=URL.createObjectURL(new Blob(['\uFEFF'+lines.join('\r\n')],{type:'text/plain;charset=utf-8'}));
    const link=document.createElement('a');link.href=url;link.download='CampusFlow-初始密码.txt';link.click();
    setTimeout(()=>URL.revokeObjectURL(url),1000);
  });
}

async function importing(){
  const previous=await api('/admin/import/alerts');
  return {caption:'数据导入',html:title('批量导入','按模板填写 Excel，确认后自动为新导入的师生开通账号。',aBtn('下载空白模板','/api/admin/import/template')+aBtn('导出现有数据','/api/admin/import/export'))+
    `<div class="grid cols">${card('选择工作簿',`<form class="form" data-import>${field('Excel 文件','file','file','',{extra:'accept=".xlsx"'})}<p class="muted">填写学期、教师、学生、课程、教学班和选课。单个文件最多 8 MB。</p><p class="form-error" data-form-error role="alert"></p>${btn('检查并预览','primary','submit')}</form>`)}
    ${card('文件填写说明','<div class="stack"><p>师生填写姓名和编号即可。姓名有特殊读音可填写拼音缩写。邮箱可留空，恢复邮箱由本人验证绑定。</p><p>教学班用课程号、教师工号和学期名称关联。星期填 1–7，时间填 09:00 格式。</p><p>选课表按教学班号与学号关联。保留表头，可将无须处理的工作表留空。</p></div>')}</div><div class="mt" data-preview>${previous.length?card('上次导入待核对',table(['工作表','行号','问题'],previous.map(x=>[h(x.sheet),h(x.line),h(x.message)]))):''}</div>`,
    mount:()=>{
      const form=root.querySelector('[data-import]');
      const target=root.querySelector('[data-preview]');
      onForm(form,async()=>{
        target.innerHTML='';
        const result=await post('/admin/import/preview',new FormData(form));
        const counts=result.counts;
        target.innerHTML=card('导入预览',`<div class="row">${badge('共 '+result.rows+' 行')}${badge('可新增 '+counts.created+' 条','mint')}${badge('可更新 '+counts.updated+' 条')+badge('无变化 '+counts.skipped+' 条')}
          ${counts.errors.length?badge('发现 '+counts.errors.length+' 条问题','amber'):''}</div>`+
          (counts.errors.length?table(['工作表','行号','问题'],counts.errors.map(x=>[h(x.sheet),h(x.line),h(x.message)])):
          `<div class="mt">${btn('确认导入','primary','button','data-confirm')}</div>`));
        onClick(target.querySelector('[data-confirm]'),async()=>{
          const done=await post('/admin/import/'+pathId(result.plan)+'/confirm');
          target.innerHTML=card('导入完成',`<p>新增 ${done.created} 条，更新 ${done.updated} 条，无变化 ${done.skipped} 条。</p><div class="actions mt">${aBtn('查看师生档案','#admin/people')}${aBtn('查看教学班','#admin/sections')}</div>`); if(done.accounts.length)showCredentials(done.accounts);
          form.reset();toast('数据已导入');
        });
      });
    }};
}


function settings(data,plans,refresh){
  const current=data.terms.find(x=>x.id===plans.currentTerm[0]?.setting_value);
  const currentCard=card('当前学期',current?`<p><b>${h(current.name)}</b></p><small>${h(day(current.begins)+' 至 '+day(current.ends))}</small>`:empty('尚未指定当前学期'),
    action('选择学期','current','', 'secondary'));
  const specs=[
    ['cohorts','行政班',['名称','年级'],x=>[h(x.name),h(x.year_label)]],
    ['classrooms','教室',['名称','地点说明'],x=>[h(x.name),h(x.location)]],
    ['periods','节次',['名称','开始时间','结束时间'],x=>[h(x.name),h(clock(x.starts)),h(clock(x.finishes))]]
  ];
  const cards=specs.map(([entity,label,headers,columns])=>card(label,table([...headers,'操作'],plans[entity].map(x=>[
    ...columns(x),action('编辑',entity,x.id)
  ])),action('新建'+label,entity,'','secondary'))).join('');
  const html=title('教务基础资料','设置学期、节次、教室和行政班，供排课与通知使用。',aBtn('管理学期','#admin/sections'))+
    `<div class="grid two">${currentCard}${cards}</div>`;
  return {caption:'教务基础资料',html,mount:()=>{
    const done=()=>{toast('基础资料已保存');refresh();};
    root.querySelectorAll('[data-action]').forEach(el=>onClick(el,()=>{
      const kind=el.dataset.action;
      if(kind==='current'){
        modal('设置当前学期',select('学期','term',opts(data.terms,x=>x.name),current?.id),async v=>{await post('/admin/planning/current',v);done();});
        return;
      }
      const entry=plans[kind].find(x=>x.id===el.dataset.id);
      const label=specs.find(x=>x[0]===kind)[1];
      const examples=kind==='cohorts'?plans.observedCohorts.map(x=>x.cohort):kind==='classrooms'?plans.observedRooms.map(x=>x.room):[];
      let form=field(label+'名称','name','text',entry?.name||'',{extra:'list="base-names"'})+
        `<datalist id="base-names">${examples.map(x=>`<option value="${h(x)}">`).join('')}</datalist>`;
      if(kind==='cohorts')form+=field('年级','year','text',entry?.year_label||'',{placeholder:'例如 2026级',required:false});
      if(kind==='classrooms')form+=field('地点说明','location','text',entry?.location||'',{required:false});
      if(kind==='periods')form+=field('开始时间','starts','time',clock(entry?.starts))+field('结束时间','finishes','time',clock(entry?.finishes));
      modal((entry?'编辑':'新建')+label,`<div class="form">${form}</div>`,async v=>{
        await post('/admin/planning/base/'+kind,{...v,id:entry?.id||''});done();
      });
    }));
  }};
}

function reschedule(section,data,plans,finish,change){
  const teachers=data.people.filter(x=>x.kind==='teacher'&&active(x));
  modal(section.code+' · 调课 / 代课',`<div class="form"><p>${h(section.title+' · '+section.term+' · 固定排课 '+week(section.weekday))}</p>
    <div class="grid two">${field('原上课日期','original_on','date',day(change?.original_on),{extra:change?'readonly':''})}
    ${field('调整后日期','held_on','date',day(change?.held_on))}</div>
    <div class="grid two">${field('开始时间','starts','time',clock(change?.starts||section.starts))}
    ${field('结束时间','finishes','time',clock(change?.finishes||section.finishes))}</div>
    ${field('教室','room','text',change?.room||section.room,{extra:'list="reschedule-rooms"'})}
    <datalist id="reschedule-rooms">${plans.classrooms.map(x=>`<option value="${h(x.name)}">`).join('')}</datalist>
    ${select('本次授课教师','teacher_id',teachers.map(x=>[x.id,x.name+' · '+x.code]),change?.teacher_id||section.teacher_id)}
    ${area('调整原因','reason',change?.reason||'',true,500)}</div>`,async v=>{
    await post('/admin/planning/changes',{...v,section:section.id});finish('调课已发布');
  },'保存调整');
}
