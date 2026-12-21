export const root = document.querySelector('#app');
export const dialog = document.querySelector('#dialog');
export const session = { user: null, profile: null, csrf: '', demo: false, communityUnread: { count: 0, messages: 0 } };
export const sessionReplacedEvent = 'campusflow:session-replaced';

const entities = {'&':'&amp;', '<':'&lt;', '>':'&gt;', '"':'&quot;', "'":'&#39;'};
export const h = value => String(value ?? '').replace(/[&<>"']/g, c => entities[c]);
const glyphs = {home:'⌂',calendar:'▦',course:'▤',flag:'⚑',chat:'◫',people:'♙',import:'⇧',settings:'⚙',bell:'♧',check:'✓',arrow:'›',clock:'◷',class:'▣',file:'≡',logout:'↪',help:'?',list:'☷',menu:'☰',pin:'⌖',spark:'✧',close:'×',search:'⌕',add:'+',play:'▶',back:'‹',community:'◎',heart:'♡',heartOn:'♥',star:'☆',starOn:'★',reply:'↩',mail:'✉',image:'▧',send:'➤',trash:'⌫'};
export const icon = (name, size = '') => `<span class="icon ${size}" aria-hidden="true">${glyphs[name] || '·'}</span>`;
export const brand = (url = '#home') => `<a class="brand" href="${url}"><span class="brand-mark" aria-hidden="true"><i></i><i></i><i></i></span><span><b>CampusFlow</b><small>知序校园</small></span></a>`;
export const role = value => ({student:'学生',teacher:'教师',admin:'管理员'})[value] || '';
export const status = value => ({planned:'待上课',live:'课堂进行中',ended:'课堂已结束',draft:'草稿',submitted:'待批阅',graded:'已评分',returned:'待订正',pending:'待处理',approved:'已通过',rejected:'已驳回',present:'已签到',absent:'缺勤',excused:'请假',late:'迟到',leave:'请假',makeup:'补签',roster:'名单纠错'})[value] || value || '暂无记录';
export const badge = (text, tone='neutral') => `<span class="badge ${tone}">${h(text)}</span>`;
export const clock = value => String(value || '').slice(0,5);
export const day = value => String(value || '').slice(0,10);
export const moment = value => String(value || '').replace('T',' ').slice(0,16);
export const weekdays = ['一','二','三','四','五','六','日'];
export const week = value => '周' + (weekdays[Number(value)-1] || '');
export const labelDate = value => {
  const local = new Date(day(value) + 'T12:00:00+08:00');
  return Number.isNaN(+local) ? '' : local.toLocaleDateString('zh-CN',{timeZone:'Asia/Shanghai',month:'long',day:'numeric',weekday:'long'});
};
export const shanghai = () => new Intl.DateTimeFormat('sv-SE',{timeZone:'Asia/Shanghai',dateStyle:'short',timeStyle:'short'}).format(new Date()).replace(' ','T');
export const active = row => row && row.archived !== true && row.archived !== 1;
export const statusBadge = value => badge(status(value), ['live','present','graded','approved'].includes(value)?'mint':['draft','returned','pending','late'].includes(value)?'amber':'neutral');
export const go = target => { location.hash = target.startsWith('#') ? target : '#' + target; };

export async function api(path,{body,method,...options} = {}) {
  const csrf = session.csrf;
  const headers = new Headers(options.headers || {});
  if (body !== undefined) {
    headers.set('X-CSRF-Token',csrf);
    if (!(body instanceof FormData)) {
      headers.set('Content-Type','application/json');
      body = JSON.stringify(body);
    }
  }
  const response = await fetch('/api' + path, {cache:'no-store',credentials:'same-origin',...options,method:method || (body===undefined?'GET':'POST'),headers,body});
  const kind = response.headers.get('Content-Type') || '';
  const payload = kind.includes('json') ? await response.json() : null;
  if (!response.ok) {
    const error = new Error(payload?.error || '请求未完成，请稍后重试');
    error.status = response.status;
    error.code = payload?.code;
    error.confirmation = payload?.confirmation;
    if(error.code==='SESSION_REPLACED'&&csrf===session.csrf)window.dispatchEvent(new Event(sessionReplacedEvent));
    throw error;
  }
  return payload;
}
export async function refreshSession() { Object.assign(session,await api('/session')); return session; }
export const post = (path,body={}) => api(path,{body});
export async function refreshCommunityUnread() {
  const user=session.user;
  const csrf=session.csrf;
  if (!user) return;
  try {
    const unread=await api('/community/unread');
    if(session.user===user&&session.csrf===csrf)session.communityUnread=unread;
  } catch {}
}

let timer;
export function toast(text,kind='success') {
  const el = document.querySelector('#toast');
  el.textContent = text;
  el.dataset.kind = kind;
  el.hidden = false;
  clearTimeout(timer);
  timer = setTimeout(() => el.hidden = true, 4400);
}
export const error = err => toast(err.message || '操作未完成','error');

let passwordFieldCount = 0;
export function field(label,name,type='text',value='',opts={}) {
  const {required=true,placeholder='',extra=''} = opts;
  const attrs = `name="${h(name)}" type="${type}" value="${h(value)}" placeholder="${h(placeholder)}" ${required?'required':''} ${extra}`;
  if (type !== 'password') return `<label class="field"><span>${h(label)}</span><input ${attrs}></label>`;
  const id = `password-${++passwordFieldCount}`;
  return `<div class="field password-field"><label for="${id}">${h(label)}</label><div class="password-control">
    <input id="${id}" class="password-input" ${attrs}>
    <button class="password-toggle" type="button" data-password-toggle aria-controls="${id}" aria-label="显示密码">
      <span class="password-eye" aria-hidden="true"></span>
    </button></div></div>`;
}

document.addEventListener('click', event => {
  const toggle = event.target.closest?.('[data-password-toggle]');
  if (!toggle) return;
  const input = document.getElementById(toggle.getAttribute('aria-controls'));
  const reveal = input.type === 'password';
  input.type = reveal ? 'text' : 'password';
  toggle.setAttribute('aria-label', reveal ? '隐藏密码' : '显示密码');
});
export const area = (label,name,value='',required=true,max=4000) => `<label class="field"><span>${h(label)}</span><textarea name="${h(name)}" maxlength="${max}" ${required?'required':''} rows="3">${h(value)}</textarea></label>`;
export function select(label,name,options,value='',required=true,extra='') {
  return `<label class="field"><span>${h(label)}</span><select name="${h(name)}" ${required?'required':''} ${extra}>${options.map(([id,label])=>`<option value="${h(id)}" ${String(value)===String(id)?'selected':''}>${h(label)}</option>`).join('')}</select></label>`;
}
export const checkbox = (label,name,isChecked=false,value='true') => `<label class="check"><input type="checkbox" name="${h(name)}" value="${h(value)}" ${isChecked?'checked':''}>${h(label)}</label>`;
export const btn = (label,kind='primary',type='button',attrs='') => `<button type="${type}" class="button ${kind}" ${attrs}>${h(label)}</button>`;
export const aBtn = (label,href,kind='secondary',attrs='') => `<a class="button ${kind}" href="${h(href)}" ${attrs}>${h(label)}</a>`;
export const title = (heading,desc='',actions='') => `<div class="page-title"><div><h1>${h(heading)}</h1>${desc?`<p>${h(desc)}</p>`:''}</div>${actions?`<div class="actions">${actions}</div>`:''}</div>`;
export const card = (heading,html,action='',cls='') => `<section class="panel ${cls}"><header class="panel-head"><h2>${h(heading)}</h2>${action}</header>${html}</section>`;
export const empty = (heading,description='',actions='') => `<div class="empty"><span class="empty-icon">${icon('spark')}</span><b>${h(heading)}</b>${description?`<p>${h(description)}</p>`:''}${actions}</div>`;
export const table = (headers,rows) => rows.length ? `<div class="table-scroll"><table><thead><tr>${headers.map(x=>`<th scope="col">${h(x)}</th>`).join('')}</tr></thead><tbody>${rows.map(cells=>`<tr>${cells.map(cell=>`<td>${cell??'–'}</td>`).join('')}</tr>`).join('')}</tbody></table></div>` : empty('暂无记录');
export const fileLink = (filename,id,section) => id?`<a class="file-link" href="/api/files/${encodeURIComponent(id)}?section=${encodeURIComponent(section)}">${icon('file')} ${h(filename||'下载附件')}</a>`:'';
export const formData = form => Object.fromEntries(new FormData(form));
export const chars = value => h(String(value || '?').slice(0,1));
export const textBtn = (name,attrs='') => btn(name,'text','button',attrs);

export function onForm(form, submit) {
  form.addEventListener('submit',async e=>{
    e.preventDefault();
    const controls = [...form.querySelectorAll('button[type=submit]')];
    controls.forEach(button=>button.disabled=true);
    const output = form.querySelector('[data-form-error]');
    if (output) output.textContent='';
    try { await submit(form,e.submitter); }
    catch(err) { if(output) output.textContent=err.message; else error(err); }
    finally { controls.forEach(button=>button.disabled=false); }
  });
}
export function onClick(el, fn) {
  if (!el) return;
  el.addEventListener('click',async e=>{
    el.disabled = true;
    try { await fn(e); } catch(err) { error(err); } finally { el.disabled=false; }
  });
}
export function modal(heading,contents,save,button='保存') {
  dialog.innerHTML = `<form><div class="dialog-head"><h2>${h(heading)}</h2>${btn('关闭','text','button','data-close')}</div><div class="dialog-body">${contents}<p class="form-error" role="alert" data-form-error></p></div><div class="dialog-actions">${btn('取消','secondary','button','data-close')} ${btn(button,'primary','submit')}</div></form>`;
  for (const close of dialog.querySelectorAll('[data-close]')) close.onclick=()=>dialog.close();
  onForm(dialog.querySelector('form'),async (form,submitter)=>{
    const result=await save(formData(form),form,submitter);
    if (result!==false) dialog.close();
  });
  dialog.showModal();
}
export function info(heading,contents) {
  dialog.innerHTML=`<div class="dialog-head"><h2>${h(heading)}</h2>${btn('关闭','text','button','data-close')}</div><div class="dialog-body">${contents}</div>`;
  dialog.querySelector('[data-close]').onclick=()=>dialog.close();
  dialog.showModal();
}
export function bindCode(container,purpose) {
  const button=container.querySelector('[data-code]');
  const email=container.querySelector('input[name=email]');
  const hint=container.querySelector('[data-code-info]');
  if(!button) return;
  button.addEventListener('click',async ()=>{
    if(!email.reportValidity()) return;
    const schoolField=container.querySelector('select[name=school]');
    if(schoolField && !schoolField.reportValidity()) return;
    button.disabled=true;
    try {
      const result=await post('/auth/code',{email:email.value,purpose,school:schoolField?.value});
      hint.textContent=result.demoCode?`演示验证码 ${result.demoCode}`:'验证码已发送，请检查邮箱。';
      let seconds=60;
      button.textContent=seconds+' 秒后重发';
      const tick=setInterval(()=>{
        if(!button.isConnected || --seconds<=0) {clearInterval(tick);button.disabled=false;button.textContent='获取验证码';}
        else button.textContent=seconds+' 秒后重发';
      },1000);
    } catch(err) {hint.textContent=err.message;button.disabled=false;}
  });
}
