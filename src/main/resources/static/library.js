import {root, api, post, h, card, btn, aBtn, title, empty, checkbox, modal, onForm, toast} from './ui.js';

const shelfUrl = '#library';
const detailUrl = id => shelfUrl + '/' + encodeURIComponent(id);
const chapterUrl = (id, number) => detailUrl(id) + '/' + number;
const bookApi = id => '/library/books/' + encodeURIComponent(id);
const categoryColors = {'科普':'sea','文学':'clay','历史':'moss','计算机':'ink'};

function bookCard(book, note = '', href = detailUrl(book.id)) {
  const cover = book.cover
    ? `<img class="lib-cover" src="${h(book.cover)}" alt="">`
    : `<span aria-hidden="true" class="lib-cover lib-${categoryColors[book.category] || 'sea'}">${h(book.title)}</span>`;
  return `<a class="lib-book" href="${h(href)}">${cover}<div><small>${h(book.category)} · ${h(book.author)}</small>
    <h3>${h(book.title)}</h3><p>${h(book.description)}</p>${note ? `<strong>${h(note)}</strong>` : ''}</div></a>`;
}

const grid = (items, placeholder) => items.length
  ? '<div class="lib-grid">' + items.join('') + '</div>' : empty(placeholder);

async function home(refresh) {
  const data = await api('/library');
  const books = new Map(data.books.map(book => [book.id, book]));
  const categories = [...new Set(data.books.map(book => book.category))];
  const filter = `<label class="lib-filter">分类 <select data-category><option value="">全部分类</option>
    ${categories.map(c => `<option>${h(c)}</option>`).join('')}</select></label>`;
  const searchForm = `<form class="lib-search" data-search>
    <label for="lib-query">搜索图书</label>
    <input id="lib-query" type="search" maxlength="400" placeholder="书名、作者、分类，或描述你想读的书">
    ${btn('搜书库','secondary','submit','value="catalog"')} ${btn('AI 荐书','primary','submit','value="ai"')}
    <p class="form-error" role="alert" data-form-error></p></form>`;
  const recent = data.recent.filter(r => books.has(r.book_id)).map(r => {
    const book = books.get(r.book_id);
    return bookCard(book, `读至第 ${r.chapter_no} 章，共 ${book.length} 章`, chapterUrl(book.id,r.chapter_no));
  });
  const popular = data.popular.filter(r => books.has(r.book_id)).map((r,i) =>
    bookCard(books.get(r.book_id), `第 ${i+1} 名 · ${r.readers} 人阅读`));
  const sections = [
    card('分类书库', '<div data-catalog></div>', filter),
    card('继续阅读', grid(recent,'读过的书会出现在这里')),
    card('为你推荐', grid(data.recommendations.filter(id=>books.has(id)).map(id=>bookCard(books.get(id))),
      '选择兴趣分类，或读一本书获取推荐'),btn('选择兴趣','secondary','button','data-interests')),
    card('本周热门', grid(popular,'最近七天还没有阅读记录'))
  ];
  return {caption:'图书', html:title('图书') + '<div class="lib-home">' + searchForm +
    '<div data-ai-results aria-live="polite"></div>' + sections.join('') + '</div>', mount() {
    const form = root.querySelector('[data-search]');
    const query = form.querySelector('input');
    const category = root.querySelector('[data-category]');
    const catalog = root.querySelector('[data-catalog]');
    const results = root.querySelector('[data-ai-results]');
    let keyword = '', revision = 0;
    function renderCatalog() {
      const rows = data.books.filter(b => (!category.value || category.value === b.category) &&
        [b.title,b.author,b.category].some(v => v.toLocaleLowerCase().includes(keyword)));
      catalog.innerHTML = grid(rows.map(b => bookCard(b)), '没有找到匹配的图书');
    }
    renderCatalog();
    category.onchange = renderCatalog;
    query.oninput = () => {
      revision++;
      results.replaceChildren();
      if (!query.value.trim()) { keyword = ''; renderCatalog(); }
    };
    onForm(form, async (_, submitter) => {
      const text = query.value.trim();
      if (submitter?.value !== 'ai') {
        results.replaceChildren();
        keyword = text.toLocaleLowerCase();
        renderCatalog();
        return;
      }
      if (!text) { query.focus(); throw new Error('请描述你想读的书'); }
      const turn = ++revision;
      results.textContent = '正在从书库中挑选图书…';
      try {
        const matches = await post('/library/search',{query:text});
        if (turn === revision) results.innerHTML = card('AI 推荐结果',grid(matches.filter(r=>books.has(r.id))
          .map(r=>bookCard(books.get(r.id),r.reason)), '书库中尚无符合该需求的图书'));
      } catch (err) {
        if (turn === revision) { results.replaceChildren(); throw err; }
      }
    });
    root.querySelector('[data-interests]').onclick = () => modal('我的阅读兴趣',
      categories.map(c=>checkbox(c,'category',data.interests.includes(c),c)).join(''),
      async (_, interestForm) => {
        await post('/library/interests',{categories:new FormData(interestForm).getAll('category')});
        toast('阅读兴趣已保存');
        await refresh();
      });
  }};
}

async function details(id) {
  const {book,chapters,position} = await api(bookApi(id));
  const start = aBtn(position ? '继续阅读 · 第 '+position+' 章' : '开始阅读',chapterUrl(id,position || 1),'primary');
  const contents = chapters.map((name,i) => `<li><a href="${chapterUrl(id,i+1)}">
    <span>第 ${i+1} 章</span> ${h(name)}</a></li>`).join('');
  return {caption:book.title, html:aBtn('返回书库',shelfUrl,'text') +
    title(book.title,book.author+' · '+book.category,start) +
    card('图书简介','<p>'+h(book.description)+'</p>') +
    card('章节目录','<ol class="lib-contents">'+contents+'</ol>','','mt')};
}

async function reader(id, number) {
  const {book,chapter} = await post(bookApi(id)+'/read',{chapter:number});
  const previous = number > 1 ? aBtn('上一章',chapterUrl(id,number-1)) : '';
  const next = number < book.length ? aBtn('下一章',chapterUrl(id,number+1),'primary') : aBtn('返回书库',shelfUrl,'primary');
  return {caption:book.title, html:`<article class="panel lib-reader">
    <header>${aBtn('返回目录',detailUrl(id),'text')} <span>${h(book.title)} · 第 ${number} / ${book.length} 章</span></header>
    <h1>${h(chapter.title)}</h1>${chapter.body.split('\n\n').map(p=>'<p>'+h(p)+'</p>').join('')}
    <footer>${previous}${next}</footer></article>`};
}

export function libraryView(id, chapter, refresh) {
  if (!id) return home(refresh);
  if (chapter === undefined) return details(id);
  return reader(id, Number(chapter));
}
