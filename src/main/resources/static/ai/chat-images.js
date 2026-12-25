import {h,root} from '../ui.js';

const MAX_IMAGES=3, MAX_BYTES=4*1024*1024;

export function savedImages(images=[]) {
  const valid=images.filter(item=>typeof item.url==='string'&&/^\/api\/ai\/conversations\/[\w-]+\/images\/[\w-]+$/.test(item.url));
  if(!valid.length)return '';
  return `<div class="ai-message-images">${valid.map((item,index)=>`<a href="${h(item.url)}" target="_blank" rel="noopener noreferrer" aria-label="查看图片 ${index+1}"><img src="${h(item.url)}" alt="学习图片 ${index+1}" loading="lazy"></a>`).join('')}</div>`;
}

export function imageControls(enabled) {
  return `<div class="ai-attachments" data-ai-attachments>
    <div class="ai-attachment-previews" data-ai-previews hidden></div>
    <input type="file" data-ai-files accept="image/png,image/jpeg,.png,.jpg,.jpeg" multiple hidden>
    <button type="button" class="button secondary ai-attach-button" data-ai-attach ${enabled?'':'disabled'} aria-label="上传学习图片">＋ 图片</button>
    <small class="muted">${enabled?'可粘贴截图 · PNG/JPEG · 最多3张，每张4 MB':'当前模型未启用图片提问'}</small>
  </div>`;
}

export function mountImages(form,enabled,notice) {
  const input=form.querySelector('[data-ai-files]'),attach=form.querySelector('[data-ai-attach]'),preview=form.querySelector('[data-ai-previews]');
  let items=[],busy=false;
  const observer=new MutationObserver(()=>{if(!form.isConnected)clear();});
  function clear(){items.forEach(item=>URL.revokeObjectURL(item.url));items=[];observer.disconnect();}
  function render() {
    preview.hidden=!items.length;
    preview.innerHTML=items.map((item,i)=>`<div class="ai-attachment"><img src="${h(item.url)}" alt="${h(item.file.name||'截图')}"><button type="button" data-ai-remove-image="${i}" aria-label="移除图片 ${i+1}" ${busy?'disabled':''}>×</button></div>`).join('');
    attach.disabled=!enabled||busy||items.length>=MAX_IMAGES;
    if(items.length)observer.observe(root,{childList:true,subtree:true});
    else observer.disconnect();
  }
  function add(files) {
    if(!enabled||busy)return;
    const errors=[];
    for(const file of files) {
      if(items.length>=MAX_IMAGES){errors.push('每条消息最多添加3张图片');break;}
      if(!['image/png','image/jpeg'].includes(file.type)&&!(file.type===''&&/\.(png|jpe?g)$/i.test(file.name))){errors.push('仅支持PNG、JPEG图片');continue;}
      if(file.size<1||file.size>MAX_BYTES){errors.push('单张图片须在4 MB以内');continue;}
      items.push({file,url:URL.createObjectURL(file)});
    }
    render();
    notice.textContent=[...new Set(errors)].join('，');
  }
  attach.addEventListener('click',()=>input.click());
  input.addEventListener('change',()=>{add(Array.from(input.files));input.value='';});
  form.addEventListener('paste',event=>{
    if(!enabled||busy)return;
    const files=Array.from(event.clipboardData?.items||[]).filter(item=>item.kind==='file'&&item.type.startsWith('image/')).map(item=>item.getAsFile()).filter(Boolean);
    if(!files.length)return;
    if(!event.clipboardData.getData('text/plain'))event.preventDefault();
    add(files);
  });
  preview.addEventListener('click',event=>{
    const button=event.target.closest('[data-ai-remove-image]');
    if(!button||busy)return;
    const [removed]=items.splice(Number(button.dataset.aiRemoveImage),1);
    if(removed)URL.revokeObjectURL(removed.url);
    render();notice.textContent='';
  });
  return {
    files:()=>items.map(item=>item.file),
    markup:()=>items.length?`<div class="ai-message-images">${items.map(item=>`<img src="${h(item.url)}" alt="${h(item.file.name||'截图')}">`).join('')}</div>`:'',
    setBusy:value=>{busy=value;render();}
  };
}
