import {h} from '../ui.js';

function math(text,displayMode) {
  try {
    if(window.katex)return window.katex.renderToString(text,{displayMode,throwOnError:true,trust:false,strict:'ignore'});
  } catch {}
  return '<span class="ai-formula-fallback">'+h(text)+'</span>';
}

function inline(text) {
  const pattern=/(`[^`\n]+`|\*\*[^*\n]+\*\*|\$[^$\n]+\$|\\\([^\n]*?\\\))/g;
  let cursor=0,result='';
  for(const match of text.matchAll(pattern)) {
    result+=h(text.slice(cursor,match.index));
    const value=match[0];
    if(value.startsWith('`'))result+='<code>'+h(value.slice(1,-1))+'</code>';
    else if(value.startsWith('**'))result+='<strong>'+h(value.slice(2,-2))+'</strong>';
    else if(value.startsWith('\\('))result+=math(value.slice(2,-2),false);
    else result+=math(value.slice(1,-1),false);
    cursor=match.index+value.length;
  }
  return result+h(text.slice(cursor));
}

export function formatAnswer(value) {
  const text=String(value??'').replace(/\r\n/g,'\n');
  const blocks=text.split(/(```[\s\S]*?```|\$\$[\s\S]*?\$\$|\\\[[\s\S]*?\\\])/g);
  return blocks.map(block=>{
    if(block.startsWith('```')&&block.endsWith('```')) {
      const body=block.slice(3,-3).replace(/^[a-zA-Z0-9_+-]*\n/,'');
      return '<pre><code>'+h(body)+'</code></pre>';
    }
    if(block.startsWith('$$')&&block.endsWith('$$'))return math(block.slice(2,-2),true);
    if(block.startsWith('\\[')&&block.endsWith('\\]'))return math(block.slice(2,-2),true);
    return block.split('\n').map(line=>{
      if(/^#{1,4}\s/.test(line))return '<h4>'+inline(line.replace(/^#{1,4}\s+/,''))+'</h4>';
      if(/^[-*]\s/.test(line))return '<div class="ai-list-line">• '+inline(line.slice(2))+'</div>';
      return line?'<div>'+inline(line)+'</div>':'<br>';
    }).join('');
  }).join('');
}
