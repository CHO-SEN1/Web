const EDGE = 12;
const MIN_WIDTH = 550;
const MIN_HEIGHT = 360;
const clamp = (value,min,max) => Math.max(min,Math.min(max,value));

function viewport() {
  return {right:document.documentElement.clientWidth-EDGE,bottom:window.innerHeight-EDGE};
}

function fit(box,screen) {
  const width=Math.min(box.width,screen.right-EDGE);
  const height=Math.min(box.height,screen.bottom-EDGE);
  return {
    left:clamp(box.left,EDGE,screen.right-width),top:clamp(box.top,EDGE,screen.bottom-height),width,height
  };
}

function adjust(box,screen,edge,dx,dy) {
  if(edge==='move')return fit({...box,left:box.left+dx,top:box.top+dy},screen);

  const right=box.left+box.width;
  const bottom=box.top+box.height;
  const minWidth=Math.min(MIN_WIDTH,box.width);
  const minHeight=Math.min(MIN_HEIGHT,box.height);
  const result={...box};
  if(edge.includes('w')){
    result.left=clamp(box.left+dx,EDGE,right-minWidth);
    result.width=right-result.left;
  }else if(edge.includes('e')){
    result.width=clamp(box.width+dx,minWidth,screen.right-box.left);
  }
  if(edge.includes('n')){
    result.top=clamp(box.top+dy,EDGE,bottom-minHeight);
    result.height=bottom-result.top;
  }else if(edge.includes('s')){
    result.height=clamp(box.height+dy,minHeight,screen.bottom-box.top);
  }
  return result;
}

export function bindChatWindow(panel,compact,signal) {
  const title=panel.querySelector('.campus-chat-top');
  const expand=panel.querySelector('[data-chat-expand]');
  const grip=panel.querySelector('[data-chat-resize="se"]');
  const listeners={signal};
  let bounds, gesture, frame=0;

  function place({left,top,width,height}) {
    panel.style.setProperty('--chat-left',`${left}px`);
    panel.style.setProperty('--chat-top',`${top}px`);
    panel.style.setProperty('--chat-width',`${width}px`);
    panel.style.setProperty('--chat-height',`${height}px`);
    panel.dataset.positioned='true';
  }

  function floating() {
    return !compact.matches && panel.dataset.expanded!=='true';
  }

  function applyPointer(x,y) {
    const {box,screen,edge,startX,startY}=gesture;
    bounds=adjust(box,screen,edge,x-startX,y-startY);
    place(bounds);
  }

  function finish(event) {
    if(!gesture||(event?.pointerId!==undefined&&event.pointerId!==gesture.id))return;
    cancelAnimationFrame(frame);
    frame=0;
    if(event?.type==='pointerup'&&(event.clientX!==gesture.startX||event.clientY!==gesture.startY)){
      applyPointer(event.clientX,event.clientY);
    }
    const {id,capture}=gesture;
    gesture=null;
    delete panel.dataset.windowGesture;
    if(capture.hasPointerCapture(id))capture.releasePointerCapture(id);
  }

  function fitSavedPosition() {
    finish();
    if(bounds&&floating())place(fit(bounds,viewport()));
  }

  function toggleExpanded() {
    if(compact.matches)return;
    finish();
    const expanded=panel.dataset.expanded!=='true';
    panel.dataset.expanded=String(expanded);
    expand.textContent=expanded?'▣':'□';
    expand.setAttribute('aria-label',expanded?'还原聊天窗口':'最大化聊天窗口');
    expand.setAttribute('aria-pressed',String(expanded));
    expand.title=expand.getAttribute('aria-label');
    fitSavedPosition();
  }

  panel.addEventListener('pointerdown',event=>{
    if(!floating()||gesture||!event.isPrimary||event.button!==0)return;
    const handle=event.target.closest('[data-chat-resize]');
    const onTitle=title.contains(event.target)&&!event.target.closest('button');
    if(!handle&&!onTitle)return;
    const edge=handle?.dataset.chatResize||'move';
    if(handle===grip)grip.focus({preventScroll:true});
    event.preventDefault();
    const {left,top,width,height}=panel.getBoundingClientRect();
    const capture=handle||title;
    gesture={id:event.pointerId,capture,box:{left,top,width,height},screen:viewport(),edge,startX:event.clientX,startY:event.clientY};
    panel.dataset.windowGesture=edge;
    capture.setPointerCapture(event.pointerId);
  },listeners);

  panel.addEventListener('pointermove',event=>{
    if(event.pointerId!==gesture?.id)return;
    const {clientX,clientY}=event;
    cancelAnimationFrame(frame);
    frame=requestAnimationFrame(()=>applyPointer(clientX,clientY));
  },listeners);
  for(const type of ['pointerup','pointercancel','lostpointercapture','close']){
    panel.addEventListener(type,finish,listeners);
  }
  expand.addEventListener('click',toggleExpanded,listeners);
  title.addEventListener('dblclick',event=>{
    if(!event.target.closest('button'))toggleExpanded();
  },listeners);
  grip.addEventListener('keydown',event=>{
    if(!floating()||!['ArrowLeft','ArrowRight','ArrowUp','ArrowDown'].includes(event.key))return;
    event.preventDefault();
    const dx=event.key==='ArrowLeft'?-24:event.key==='ArrowRight'?24:0;
    const dy=event.key==='ArrowUp'?-24:event.key==='ArrowDown'?24:0;
    const {left,top,width,height}=panel.getBoundingClientRect();
    bounds=adjust({left,top,width,height},viewport(),'se',dx,dy);
    place(bounds);
  },listeners);
  window.addEventListener('resize',fitSavedPosition,listeners);
  signal.addEventListener('abort',()=>finish(),{once:true});
}
