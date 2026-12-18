import {aBtn, api, btn, card, empty, fileLink, h, onClick, onForm, post, root, select, title, toast} from '../ui.js';
import {bindStudyActions, clueRows, encode, evidenceRows, locationLinks, sectionRoute, statusBadge, topicActions} from './study-shared.js';

const relationLabel=relation=>relation==='prerequisite'?'前置关系':'相关关系';
const NODE_W=178,NODE_H=94,GAP_X=42,GAP_Y=42;

function diagram(data,route,selected,teacher) {
  const cols=Math.min(4,Math.max(1,data.nodes.length));
  const width=cols*(NODE_W+GAP_X)+GAP_X;
  const height=Math.ceil(data.nodes.length/cols)*(NODE_H+GAP_Y)+GAP_Y;
  const statuses=new Map(data.reports.map(r=>[r.node.id,r.status]));
  const nodes=data.nodes.map((node,index)=>{
    const x=GAP_X+index%cols*(NODE_W+GAP_X),y=GAP_Y+Math.floor(index/cols)*(NODE_H+GAP_Y);
    const body=`<b>${h(node.title)}</b><small>${h(node.locations[0]?.chapter)}</small>${teacher?'':statusBadge(statuses.get(node.id))}`;
    const attrs=`class="knowledge-node ${selected===node.id?'knowledge-selected':''}" style="left:${x}px;top:${y}px;width:${NODE_W}px;height:${NODE_H}px" data-knowledge-node="${h(node.id)}"`;
    return teacher?`<div ${attrs}>${body}</div>`:`<a ${attrs} href="${route}/${encode(node.id)}">${body}</a>`;
  }).join('');
  return `<div class="knowledge-scroll"><div class="knowledge-map" style="width:${width}px;height:${height}px">
    <canvas data-knowledge-canvas width="${width}" height="${height}" aria-hidden="true"></canvas>${nodes}</div></div>
    <p class="muted">实线箭头为前置关系，虚线为相关关系。</p>`;
}

function paint(data) {
  const canvas=root.querySelector('[data-knowledge-canvas]');
  if(!canvas)return;
  const ctx=canvas.getContext('2d');
  if(!ctx)return;
  const positions=new Map([...root.querySelectorAll('[data-knowledge-node]')].map(el=>[el.dataset.knowledgeNode,
    {x:el.offsetLeft+el.offsetWidth/2,y:el.offsetTop+el.offsetHeight/2}]));
  for(const edge of data.edges){
    const from=positions.get(edge.from),to=positions.get(edge.to);
    if(!from||!to)continue;
    const dx=to.x-from.x,dy=to.y-from.y;
    const scale=Math.min(dx?NODE_W/2/Math.abs(dx):Infinity,dy?NODE_H/2/Math.abs(dy):Infinity);
    const start={x:from.x+dx*scale,y:from.y+dy*scale};
    const end={x:to.x-dx*scale,y:to.y-dy*scale};
    const arrow=edge.relation==='prerequisite';
    ctx.strokeStyle=arrow?'#116b55':'#9aada5';
    ctx.lineWidth=arrow?2:1.5;
    ctx.setLineDash(arrow?[]:[5,4]);
    ctx.beginPath();ctx.moveTo(start.x,start.y);ctx.lineTo(end.x,end.y);ctx.stroke();
    if(arrow){
      const a=Math.atan2(dy,dx);
      ctx.setLineDash([]);ctx.fillStyle='#116b55';ctx.beginPath();ctx.moveTo(end.x,end.y);
      ctx.lineTo(end.x-9*Math.cos(a-.48),end.y-9*Math.sin(a-.48));
      ctx.lineTo(end.x-9*Math.cos(a+.48),end.y-9*Math.sin(a+.48));ctx.closePath();ctx.fill();
    }
  }
}

function edgeRows(data,teacher) {
  const labels=new Map(data.nodes.map(n=>[n.id,n.title]));
  return data.edges.length?data.edges.map((edge,index)=>`<div class="list-item"><span class="item-copy">
    <b>${h(labels.get(edge.from))} ${edge.relation==='prerequisite'?'→':'↔'} ${h(labels.get(edge.to))}</b>
    <small>${relationLabel(edge.relation)} · ${edge.teacherDefined?'教师维护':'同课次关联'}</small></span>
    ${teacher&&data.editable&&edge.teacherDefined?btn('移除','text','button',`data-edge-remove="${index}"`):''}</div>`).join(''):
    empty('暂无关系','任课教师可以添加前置或相关知识点。');
}

function teacherEditor(data) {
  if(!data.editable||data.nodes.length<2)return '';
  const opts=data.nodes.map(n=>[n.id,n.title]);
  return card('维护知识点关系',`<form class="form" data-edge-form>
    ${select('起点','from',opts)}${select('终点','to',opts)}${select('关系','relation',[['prerequisite','前置：起点 → 终点'],['related','相关']])}
    <p data-form-error role="status"></p>${btn('保存关系','primary','submit')}</form>`);
}

function detailPanel(data,detail,section,route) {
  const r=detail.report;
  const names=new Map(data.nodes.map(n=>[n.id,n.title]));
  const resources=detail.resources.map(item=>`<div class="list-item"><span class="item-copy"><b>${h(item.title)}</b><small>${h(item.chapter)}</small></span>
    ${item.media_id?fileLink(item.filename,item.media_id,section):''}
    ${/^https?:\/\//i.test(item.link||'')?aBtn('打开资料',item.link,'text','target="_blank" rel="noopener noreferrer"'):''}</div>`).join('');
  const related=detail.related.map(edge=>{
    const id=edge.from===r.node.id?edge.to:edge.from;
    const label=edge.relation==='prerequisite'?(edge.from===r.node.id?'后续知识点':'前置知识点'):'相关知识点';
    return aBtn(label+' · '+names.get(id),route+'/'+encode(id),'secondary');
  }).join('');
  return card(r.node.title+'　·　知识点详情',`<div class="row">${statusBadge(r.status)}<small>最近 ${h(r.recentAnswers)} 次作答，${h(r.recentWrong)} 次错误</small></div>
    <p>${h(r.recommendation)}</p>${topicActions(section,r)}`)+
    card('相关课件与讲义',locationLinks(r.node)+(resources||''))+
    card('前置与关联知识点',related?`<div class="actions">${related}</div>`:empty('暂无关系'))+
    card('我的作答与错题',evidenceRows(r,section))+
    card('我的提问和学习线索',clueRows(r));
}

export async function graphView(section,nodeId,refresh,teacher=false) {
  const data=await api('/ai/knowledge/'+encode(section.id));
  const route=teacher?'#ai-staff/'+encode(section.id):sectionRoute(section.id)+'/graph';
  const detail=nodeId&&!teacher?await api('/ai/analysis/'+encode(section.id)+'/nodes/'+encode(nodeId)):null;
  const actions=teacher?aBtn('返回课程','#course/'+encode(section.id)):
    aBtn('学情分析',sectionRoute(section.id)+'/analysis')+aBtn('复习清单',sectionRoute(section.id)+'/review');
  return {caption:teacher?'知识图谱管理':'AI助学',html:title(data.section.title+' · 课程知识图谱','',actions)+
      card('知识点网络',data.nodes.length?diagram(data,route,nodeId,teacher):empty('暂无知识点'),
        teacher&&data.editable?btn('导入已开放课次','secondary','button','data-import-lessons'):'')+
      (teacher?teacherEditor(data):'')+card('知识点关系',edgeRows(data,teacher))+
      (detail?`<div data-knowledge-detail>${detailPanel(data,detail,section.id,route)}</div>`:''),
    mount(){
      paint(data);
      if(!teacher){
        bindStudyActions(section.id);
        if(detail)requestAnimationFrame(()=>root.querySelector('[data-knowledge-detail]')?.scrollIntoView({block:'start'}));
        return;
      }
      onClick(root.querySelector('[data-import-lessons]'),async()=>{
        const result=await post('/ai/knowledge/'+encode(section.id)+'/import-lessons');
        toast('已导入 '+result.imported+' 个课次知识点');
        refresh();
      });
      const form=root.querySelector('[data-edge-form]');
      if(form)onForm(form,async element=>{
        await post('/ai/knowledge/'+encode(section.id)+'/edges',Object.fromEntries(new FormData(element)));
        if(element.isConnected)refresh();
      });
      root.querySelectorAll('[data-edge-remove]').forEach(el=>onClick(el,async()=>{
        const edge=data.edges[Number(el.dataset.edgeRemove)];
        await post('/ai/knowledge/'+encode(section.id)+'/edges/remove',{from:edge.from,to:edge.to,relation:edge.relation});
        if(el.isConnected)refresh();
      }));
    }};
}
