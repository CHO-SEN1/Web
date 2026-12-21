import {root,dialog,session,api,post,h,brand,field,select,checkbox,btn,aBtn,empty,title,card,table,badge,onForm,onClick,modal,formData,toast,go} from './ui.js';

import {mountChat} from './chat.js';

let rememberedSchool='', rememberedRole='', rememberedNumber='', rememberedName='', rememberedAdmin='';
const passwordField=(label,key='password',current=false)=>field(label,key,'password','',{
  extra:current?'maxlength="128" autocomplete="current-password"':'minlength="8" maxlength="128" autocomplete="new-password"'
});
const errorLine='<p class="form-error" role="alert" data-form-error></p>';
const codeControls=()=>`<div class="form-row">${field('邮箱验证码','code','text','',{extra:'inputmode="numeric" autocomplete="one-time-code" maxlength="6" pattern="[0-9]{6}"'})}${btn('获取验证码','secondary','button','data-code')}</div><small role="status" data-code-info></small>`;
const campusLogin=admin=>admin?'/school-admin':'/';
const routeLink=(href,label)=>`<a href="${href}">${label}</a>`;

function authCard(heading,desc,body,links='') {
  root.innerHTML=`<div class="auth-shell">
    <section class="auth-visual">${brand('/')}<div class="auth-intro"><h1>把每一堂课<br>连在一起。</h1><p>课表、课件和课堂反馈，在知序校园随时打开。</p></div></section>
    <main class="auth-main" id="main"><section class="auth-card"><h1>${h(heading)}</h1><p>${h(desc)}</p>
    ${body}<div class="auth-links">${links}</div></section></main></div>`;
}

export function contactMessage(school,admin=false) {
  if(admin) return '请联系平台管理员重置学校管理员密码。';
  const details=[school?.phone,school?.contactEmail].filter(Boolean);
  return details.length?'请联系学校管理员重置密码 · '+details.join(' / '):'请联系本校教务管理员核对身份并重置密码。';
}

function attachCode(form,path,validatedFields,onResult) {
  const output=form.querySelector('[data-code-info]');
  onClick(form.querySelector('[data-code]'),async()=>{
    if(!validatedFields.every(key=>form.elements[key].reportValidity())) return;
    try {
      const values=formData(form);
      const result=await post(path,Object.fromEntries(validatedFields.map(key=>[key,values[key]])));
      output.textContent=result.demoCode?'演示验证码 '+result.demoCode:result.sent?'验证码已发送，请查收。':'';
      onResult?.(result);
    } catch(error) {
      output.textContent=error.message;
    }
  });
}

async function signIn(form,path,complete) {
  try {
    complete(await post(path,formData(form)));
  } catch(error) {
    if(error.code!=='LOGIN_IN_USE')throw error;
    let confirmation=error.confirmation;
    form.elements.password.value='';
    modal('账号已在其他设备登录','<p>继续登录会退出原设备。取消后，原设备可以继续使用。</p>',async()=>{
      try {
        complete(await post(path+'/confirm',{confirmation}));
      } catch(retry) {
        if(retry.code==='LOGIN_IN_USE')confirmation=retry.confirmation;
        throw retry;
      }
    },'退出原设备并登录');
  }
}

export function loginScreen(reset,admin,route,emailReset=false) {
  const selectedSchool=session.schools.find(s=>s.id===rememberedSchool)?.id || '';
  const schools=[['','请选择学校'],...session.schools.map(s=>[s.id,s.name+' · '+s.code])];
  const number=field(rememberedRole==='teacher'?'教师号':'学号','number','text',rememberedNumber,{extra:'maxlength="64" autocomplete="off"'});
  const identity=admin?`<input type="hidden" name="role" value="admin">`:
    select('身份','role',[['','请选择身份'],['student','学生'],['teacher','老师']],rememberedRole)+
    `<div data-number ${rememberedRole?'':'hidden'}>${number}</div>`;
  const name=field(admin?'学校管理员账号':'姓名','name','text',admin?rememberedAdmin:rememberedName,{extra:'maxlength="80" autocomplete="username"'});
  const loginFields=passwordField('密码','password',true)+checkbox('记住登录状态','remember')+errorLine+
    btn(admin?'登录学校管理后台':'登录 CampusFlow','primary','submit');
  const emailFields=`${btn('向绑定邮箱发送验证码','secondary','button','data-code')}
    <small role="status" data-code-info></small><div class="form" data-recovery-fields hidden>
    ${field('邮箱验证码','code','text','',{extra:'inputmode="numeric" autocomplete="one-time-code" maxlength="6" pattern="[0-9]{6}"'})}
    ${passwordField('新密码')}${passwordField('确认新密码','confirm')}
    ${errorLine}${btn('重置密码','primary','submit')}</div>`;
  const requestFields=`<p class="muted">${admin?'请联系平台管理员核对身份并重置密码。':'请联系本校教务管理员核对身份并重置密码。'}</p>
    ${errorLine}<small role="status" data-request-info></small>
    ${btn(admin?'向平台管理员发送重置申请':'发送重置申请','primary','submit')}`;
  const secret=!reset?loginFields:emailReset?emailFields:requestFields;
  const links=reset?routeLink('#login','返回登录')+
    (emailReset?routeLink('#reset','联系管理员重置'):routeLink('#reset-email','用邮箱验证码重置')):
    routeLink('#reset','忘记密码')+(admin?routeLink('/','师生登录'):routeLink('/school-admin','学校管理员'))+
    routeLink('/platform','平台管理员');
  const description=reset?(emailReset?'验证码将发送到你已绑定的邮箱。':
    admin?'选择学校并填写管理员账号，系统会把重置申请发到平台管理员邮箱。':'填写账号信息，系统会把重置申请发到本校管理员邮箱。'):
    admin?'使用平台分配的账号管理本校。':'使用学校、身份、编号、姓名和密码登录。';
  authCard(reset?(emailReset?'邮箱验证重置':'找回密码'):admin?'学校管理员登录':'欢迎回来',description,
    `<form class="form" id="auth-form">${select('学校','school',schools,selectedSchool)}${identity}${name}${secret}</form>`,links);
  const form=root.querySelector('#auth-form');
  const keys=admin?['school','role','name']:['school','role','number','name'];
  const details=root.querySelector('[data-recovery-fields]');
  const requestInfo=form.querySelector('[data-request-info]');
  let sent=false;
  function update() {
    const v=formData(form);
    rememberedSchool=v.school;
    if(admin) rememberedAdmin=v.name;
    else {
      rememberedRole=v.role;
      rememberedNumber=v.number;
      rememberedName=v.name;
      form.querySelector('[data-number]').hidden=!v.role;
      form.elements.number.disabled=!v.role;
      form.elements.number.closest('.field').querySelector('span').textContent=v.role==='teacher'?'教师号':'学号';
    }
    if(requestInfo) requestInfo.textContent='';
    if(details){
      sent=false;
      details.hidden=true;
      form.querySelector('[data-code-info]').textContent='';
    }
  }
  keys.forEach(key=>form.elements[key].addEventListener('input',update));
  update();
  if(emailReset) attachCode(form,'/auth/recovery/code',keys,result=>{
    sent=result.sent;
    details.hidden=!sent;
    if(sent) form.elements.code.focus();
    else form.querySelector('[data-code-info]').textContent='该账号未绑定可用邮箱，或填写的账号信息有误。请核对信息，或选择「联系管理员重置」。';
  });
  onForm(form,async()=>{
    const values=formData(form);
    if(reset && !emailReset){
      if(!requestInfo) return;
      requestInfo.textContent='';
      await post('/auth/recovery/request',values);
      requestInfo.textContent=admin?'重置申请已发送，请等待平台管理员核对身份。':'重置申请已发送，请等待本校教务管理员联系你。';
      return;
    }
    if(emailReset){
      if(!sent) return;
      confirmPassword(values);
      await post('/auth/recovery',values);
      toast('密码已重置，请登录');
      go('login');
      return;
    }
    await signIn(form,'/auth/login',result=>{
      Object.assign(session,result);
      go('home');route();
    });
  });
}

function confirmPassword(values) {
  if(values.password!==values.confirm) throw new Error('两次输入的新密码不一致');
}

export function profileSecurity() {
  const verified=session.verifiedEmail;
  const initial=session.mustChange&&!verified;
  const school=session.schools.find(s=>s.id===session.school);
  const description=verified?`<p>${h(verified)} ${badge('已验证','mint')}</p>`:
    `<p>尚未绑定邮箱。</p><p class="muted">${initial?'当前使用初始密码，可以在这里修改。':h(contactMessage(school,session.user.role==='admin'))}</p>`;
  const actions=(verified||initial?btn('修改密码','secondary','button','data-change-password'):'')+
    (verified?'':btn('绑定邮箱','primary','button','data-bind-email'));
  return {
    html:card('密码与邮箱',description+`<div class="actions mt">${actions}</div>`),
    mount:refresh=>{
      onClick(root.querySelector('[data-bind-email]'),()=>{
        modal('绑定邮箱',`<div class="form">${field('邮箱','email','email','',{extra:'maxlength="254" autocomplete="email"'})}
          ${passwordField('当前密码','current',true)}${codeControls()}</div>`,async values=>{
          Object.assign(session,await post('/profile/email',values));
          toast('邮箱已绑定');refresh();
        },'验证并绑定');
        attachCode(dialog.querySelector('form'),'/profile/email/code',['email','current']);
      });
      onClick(root.querySelector('[data-change-password]'),()=>{
        const proof=initial?passwordField('当前密码','current',true):
          `<p>验证码将发送到 ${h(verified)}。</p>${codeControls()}`;
        modal('修改密码',`<div class="form">${proof}${passwordField('新密码')}
          ${passwordField('确认新密码','confirm')}</div>`,async values=>{
          confirmPassword(values);
          Object.assign(session,await post(initial?'/profile/initial-password':'/profile/password',values));
          toast('密码已更新');refresh();
        },initial?'保存新密码':'验证并保存');
        if(!initial) attachCode(dialog.querySelector('form'),'/profile/password/code',[]);
      });
    }
  };
}

function platformLogin(route) {
  authCard('平台管理员登录','开通学校、分配学校管理员和管理学校状态。',
    `<form id="platform-form" class="form">${field('平台管理员账号','username','text','',{extra:'maxlength="80" autocomplete="username"'})}
      ${passwordField('密码','password',true)}${errorLine}${btn('登录平台后台','primary','submit')}</form>`,
    routeLink(campusLogin(false),'师生登录')+routeLink(campusLogin(true),'学校管理员'));
  onForm(root.querySelector('#platform-form'),form=>signIn(form,'/platform/login',result=>{
    Object.assign(session,result,{user:null});
    route();
  }));
}

export async function platformScreen(route,valid) {
  if(!session.platform) { platformLogin(route);return; }
  let rows;
  try { rows=await api('/platform/schools'); }
  catch(error) {
    if(!valid()) return;
    if(error.status!==401) throw error;
    session.platform=false;platformLogin(route);return;
  }
  if(!valid()) return;
  const adminFields=row=>`${field('学校管理员账号','admin','text','',{extra:'maxlength="80"'})}
    ${passwordField('学校管理员初始密码')}${field('管理员电话','phone','tel',row?.phone||'',{required:false,extra:'maxlength="32"'})}
    ${field('管理员联系邮箱','contactEmail','email',row?.contact_email||'',{required:false,extra:'maxlength="254"'})}`;
  const tableHtml=table(['学校','状态','密码重置联系方式','操作'],rows.map(row=>[
    `<b>${h(row.name)}</b><br><small>${h(row.code)}</small>`,row.active?badge('已开通','mint'):badge('已停用','amber'),
    h([row.phone,row.contact_email].filter(Boolean).join(' / ')||'待设置'),
    `<div class="actions">${btn('分配管理员','text','button',`data-assign="${h(row.id)}"`)}
      ${btn('更新联系方式','text','button',`data-contact="${h(row.id)}"`)}
      ${btn(row.active?'停用':'恢复',row.active?'warn':'secondary','button',`data-status="${h(row.id)}"`)}</div>`
  ]));
  root.innerHTML=`<div class="platform-shell"><header class="topbar platform-topbar">${brand('/platform')}
    <div class="actions">${btn('修改平台密码','text','button','data-platform-password')}${btn('退出登录','secondary','button','data-platform-logout')}</div></header>
    <main class="content" id="main" tabindex="-1">${title('学校管理','开通学校的数据空间，并分配学校管理员。',btn('添加学校','primary','button','data-add-school'))}
    ${card('学校名录',tableHtml||empty('暂无学校'))}<div data-platform-chat></div></main></div>`;
  onClick(root.querySelector('[data-platform-logout]'),async()=>{
    Object.assign(session,await post('/platform/logout'));route();
  });
  onClick(root.querySelector('[data-platform-password]'),()=>{
    modal('修改平台密码',`<div class="form">${passwordField('当前密码','current',true)}${passwordField('新密码')}${passwordField('确认新密码','confirm')}</div>`,async values=>{
      confirmPassword(values);await post('/platform/password',values);toast('密码已更新');
    });
  });
  onClick(root.querySelector('[data-add-school]'),()=>{
    modal('添加学校',`<div class="form">${field('学校名称','name','text','',{extra:'maxlength="100"'})}
      ${field('学校代码','code','text','',{extra:'minlength="2" maxlength="24" pattern="[A-Za-z0-9][A-Za-z0-9_\\-]{1,23}"'})}
      ${adminFields()}</div>`,async values=>{
      await post('/platform/schools',values);toast('学校已开通');route();
    },'创建学校');
  });
  root.querySelectorAll('[data-assign]').forEach(button=>onClick(button,()=>{
    const row=rows.find(s=>s.id===button.dataset.assign);
    modal('分配管理员 · '+row.name,`<div class="form">${adminFields(row)}<p class="muted">保存后，该校管理员需使用本次分配的账号重新登录。</p></div>`,
      async values=>{
        await post('/platform/schools/'+encodeURIComponent(row.id)+'/administrator',values);
        toast('学校管理员已分配');route();
      },'保存并分配');
  }));
  root.querySelectorAll('[data-contact]').forEach(button=>onClick(button,()=>{
    const row=rows.find(s=>s.id===button.dataset.contact);
    modal('更新联系方式 · '+row.name,`<div class="form">${field('管理员电话','phone','tel',row.phone||'',{required:false,extra:'maxlength="32"'})}
      ${field('管理员联系邮箱','contactEmail','email',row.contact_email||'',{required:false,extra:'maxlength="254"'})}</div>`,async values=>{
      await post('/platform/schools/'+encodeURIComponent(row.id)+'/contact',values);toast('联系方式已更新');route();
    });
  }));
  root.querySelectorAll('[data-status]').forEach(button=>onClick(button,()=>{
    const row=rows.find(s=>s.id===button.dataset.status);
    const label=row.active?'停用':'恢复';
    modal(label+' '+row.name,`<p>${row.active?'停用后，师生和学校管理员会退出，该校的课表和教学数据会保留。':'恢复后，该校会重新出现在登录列表。'}</p>`,
      async()=>{
        await post('/platform/schools/'+encodeURIComponent(row.id)+'/status',{state:row.active?'inactive':'active'});
        toast('学校已'+label);route();
      },'确认'+label);
  }));
  return mountChat(root.querySelector('[data-platform-chat]'),{platform:true});
}
