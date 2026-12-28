import {root,session,api,post,h,icon,btn,aBtn,badge,title,card,empty,field,area,select,modal,info,toast,moment,refreshCommunityUnread} from './ui.js';

const p = encodeURIComponent;
const GENDER = { male: '男', female: '女', other: '其他' };
const REASONS = [['spam', '垃圾广告或引流'], ['abuse', '辱骂或人身攻击'], ['sexual', '色情低俗内容'], ['illegal', '违法违规内容'], ['privacy', '泄露隐私或侵权'], ['other', '其他不当内容']];
const RESOLUTION = { removed: '已下架违规内容', dismissed: '已驳回举报', deleted: '作者已删除内容' };
const TARGET_STATE = { published: '正常展示', deleted: '作者已删除', removed: '已下架' };
const TONES = ['sage', 'ochre', 'blue', 'rose', 'teal'];
const KINDS = [['daily', '日常分享'], ['help', '求助问答'], ['lost', '失物招领']];
const KIND_LABEL = { daily: '日常分享', help: '求助问答', lost: '失物招领' };
const KIND_PLACEHOLDER = {
  daily: '分享你的校园新鲜事…',
  help: '说说你遇到了什么问题，需要哪方面的帮助…',
  lost: '描述一下物品特征，以及丢失或拾到的经过…'
};
const KIND_HINT = {
  daily: '分享校园里的新鲜事，最多添加 9 张图片。',
  help: '把问题描述清楚，更容易得到有帮助的回答；有帮助的回答可以采纳为最佳回答。',
  lost: '写清物品特征和地点，找回或归还后可以标记「已找回」。'
};
const uid = () => session.user?.id || '';

function toneOf(value) {
  let sum = 0;
  for (const ch of String(value || '?')) sum = (sum + ch.codePointAt(0)) % 997;
  return TONES[sum % TONES.length];
}

function avatar(user, size = 'md', link = true) {
  const outer = `cm-avatar cm-avatar-${size} tone-${toneOf(user?.id)}`;
  const inner = user?.avatar
    ? `<img src="${h(user.avatar)}" alt="" loading="lazy">`
    : `<span aria-hidden="true">${h(Array.from(String(user?.nickname || '?'))[0] || '?')}</span>`;
  const body = `<span class="${outer}">${inner}</span>`;
  return link && user?.id
    ? `<a class="cm-avatar-link" href="#community/user/${p(user.id)}" aria-label="${h(user.nickname)}的社区主页">${body}</a>`
    : body;
}

function dateOf(value) {
  if (!value) return null;
  const text = String(value);
  for (const candidate of [text, text.replace(' ', 'T'), text.replace(' ', 'T') + '+08:00']) {
    const date = new Date(candidate);
    if (!Number.isNaN(+date)) return date;
  }
  return null;
}

function when(value) {
  const absolute = moment(value);
  if (!absolute) return '';
  const date = dateOf(value);
  if (!date) return absolute.slice(5, 16);
  const diff = Date.now() - date.getTime();
  if (diff < 0) return absolute.slice(5, 16);
  if (diff < 60_000) return '刚刚';
  if (diff < 3_600_000) return Math.floor(diff / 60_000) + ' 分钟前';
  if (diff < 86_400_000) return Math.floor(diff / 3_600_000) + ' 小时前';
  if (diff < 172_800_000) return '昨天 ' + absolute.slice(11, 16);
  return absolute.slice(5, 16);
}

function fullTime(value) { return moment(value).slice(0, 16); }

function imageClass(count) { return count === 1 ? 'n1' : count === 2 ? 'n2' : count === 3 ? 'n3' : count === 4 ? 'n4' : 'n5'; }

// ------------------------------------------------------------------ 通用 UI

function tabs(active) {
  const unread = session.communityUnread || { count: 0, messages: 0 };
  const count = n => n > 0 ? `<span class="cm-tab-count">${n > 99 ? '99+' : n}</span>` : '';
  const items = [
    ['feed', '全部动态', '#community'],
    ['following', '关注动态', '#community/following'],
    ['notices', `消息提醒${count(unread.count || 0)}`, '#community/notices'],
    ['messages', `私信${count(unread.messages || 0)}`, '#community/messages'],
    ['me', '我的主页', '#community/user/' + p(uid())],
    ['favorites', '我的收藏', '#community/favorites']
  ];
  if (session.user.role === 'admin') items.push(['reports', '举报管理', '#community/reports']);
  return `<nav class="cm-tabs" aria-label="社区导航">${items.map(([key, label, href]) =>
    `<a href="${href}" ${active === key ? 'aria-current="page"' : ''}>${label}</a>`).join('')}</nav>`;
}

const pageFrame = (active, html) => `<div class="cm-page">${tabs(active)}${html}</div>`;

const relationText = person => person.mutual ? '互相关注' : person.following ? '已关注' : person.followedBy ? '关注了你' : '';

function followButton(person, style = 'inline', extra = '') {
  const big = style === 'profile' || style === 'chat';
  const cls = big ? `button ${person.following ? 'secondary' : 'primary'} cm-follow-big`
    : `cm-follow-inline ${person.following ? 'is-following' : ''}`;
  const label = style === 'chat'
    ? (person.following ? '已关注' : person.followedBy ? '回关并解锁聊天' : '关注 TA')
    : style === 'profile'
      ? (person.following ? '已关注' : person.followedBy ? '回关 TA' : '+ 关注')
      : (person.following ? '已关注' : person.followedBy ? '回关' : '关注');
  return `<button type="button" class="${cls} ${extra}" data-cm-follow="${h(person.id)}" data-follow-style="${style}" data-following="${person.following}" data-followed-by="${person.followedBy}" aria-pressed="${person.following}" aria-label="${person.following ? '取消关注' : '关注'}"><span data-follow-label>${h(label)}</span></button>`;
}

function miniStats(profile) {
  return `<div class="cm-mini-stats">
    <span><b>${profile.postCount}</b><small>动态</small></span>
    <span><b>${profile.likeCount}</b><small>获赞</small></span>
    <span><b>${profile.followingCount}</b><small>关注</small></span>
    <span><b data-follower-count="${h(profile.id)}">${profile.followerCount}</b><small>粉丝</small></span>
  </div>`;
}

function sideProfile(profile) {
  const actions = profile.isSelf
    ? `${aBtn('我的主页', '#community/user/' + p(profile.id), 'secondary small')}${btn('编辑资料', 'primary small', 'button', 'data-cm-edit-profile')}`
    : `${followButton(profile, 'inline')}<a class="button secondary small" href="#community/messages/${p(profile.id)}">私信</a>`;
  return `<section class="panel cm-me-card">
    <div class="cm-me-top">${avatar(profile, 'lg', true)}<div><small>${h(GENDER[profile.gender] || '社区成员')}</small><h2>${h(profile.nickname)}</h2></div></div>
    <p class="cm-bio">${h(profile.bio || '这位同学还没有填写个人简介。')}</p>
    ${miniStats(profile)}
    <div class="actions cm-me-actions">${actions}</div>
  </section>`;
}

function tipsCard() {
  return card('社区小贴士', `<ul class="cm-tips">
    <li>社区使用独立的昵称和头像，公开页面不会展示你的教务档案。</li>
    <li>友善评论、真诚点赞；发现不当内容可以举报。</li>
    <li>互相关注后可以连续私信；收藏夹只有自己能看到。</li>
  </ul>`);
}

function hotCard(posts) {
  const list = posts.length
    ? `<ol class="cm-hot-list">${posts.map(item => `<li>
        <a class="cm-hot-item" href="#community/post/${h(item.id)}" aria-label="校园热榜第 ${item.rank} 名：${h(item.excerpt)}">
          <span class="cm-hot-rank rank-${item.rank}">${item.rank}</span>
          <span class="cm-hot-copy">
            <span class="cm-hot-excerpt">${h(item.excerpt)}</span>
            <span class="cm-hot-meta"><span>赞 ${item.likeCount}</span><span>评 ${item.commentCount}</span><b>互动 ${item.heat}</b></span>
          </span>
        </a>
      </li>`).join('')}</ol>`
    : `<div class="cm-hot-empty">最近 7 天暂无帖子</div>`;
  return `<section class="panel cm-hot-card">
    <header class="cm-hot-head"><div><h2>校园热榜</h2><p>本校近 7 天热门帖子</p></div><span class="cm-hot-badge">近 7 天</span></header>
    ${list}
  </section>`;
}

function kindFilterTabs(active) {
  const items = [['all', '全部'], ['help', '求助问答'], ['lost', '失物招领']];
  return `<nav class="cm-kind-filter" aria-label="动态分类筛选">${items.map(([key, label]) =>
    `<a href="${key === 'all' ? '#community' : '#community/' + key}" ${active === key ? 'aria-current="page"' : ''}>${label}</a>`).join('')}</nav>`;
}

function followText(style, result) {
  if (result.following) return '已关注';
  if (style === 'chat') return result.followedBy ? '回关并解锁聊天' : '关注 TA';
  if (style === 'profile') return result.followedBy ? '回关 TA' : '+ 关注';
  if (style === 'member') return result.followedBy ? '回关' : '关注';
  return result.followedBy ? '回关' : '关注';
}

// ------------------------------------------------------------------ 动态卡片

function postCard(post, options = {}) {
  const detail = options.detail === true;
  const active = post.state === 'published';
  const author = post.author;
  const stateNote = post.state === 'deleted' ? `<div class="callout bad cm-state-note">该动态已被作者删除。</div>`
    : post.state === 'removed' ? `<div class="callout bad cm-state-note">该动态已被学校管理员下架。</div>` : '';
  const kind = post.kind || 'daily';
  const structured = kind === 'help' || kind === 'lost';
  const statusLabel = post.resolved ? (kind === 'lost' ? '已找回' : '已解决') : (kind === 'lost' ? '寻找中' : '求助中');
  const kindRow = structured ? `<div class="cm-post-kind-row">
    <a class="cm-kind-chip cm-kind-${kind}" href="#community/${kind}">${KIND_LABEL[kind]}</a>
    <span class="cm-kind-status ${post.resolved ? 'is-done' : ''}">${statusLabel}</span>
    ${kind === 'lost' && post.location ? `<span class="cm-post-location">${icon('pin')}${h(post.location)}</span>` : ''}
    ${post.isOwner && kind === 'lost' ? `<button type="button" class="cm-kind-toggle" data-cm-lost-toggle="${h(post.id)}">${post.resolved ? '重新开启寻找' : '标记已找回'}</button>` : ''}
  </div>` : '';
  const images = post.images?.length ? `<div class="cm-images ${imageClass(post.images.length)}">${post.images.map(img =>
    `<button type="button" class="cm-img" data-cm-image="${h(img.url)}" aria-label="查看大图"><img src="${h(img.url)}" alt="动态配图" loading="lazy"></button>`).join('')}</div>` : '';
  const preview = !detail && active && post.commentCount > 0
    ? `<div class="cm-preview-comments">${(post.previewComments || []).map(comment =>
        `<div class="cm-preview-comment"><a class="cm-mini-name" href="#community/user/${p(comment.author.id)}"><b>${h(comment.author.nickname)}</b></a><span>${h(comment.body)}</span></div>`).join('')}
        <a class="cm-more-link" href="#community/post/${h(post.id)}/comments">查看全部 ${post.commentCount} 条评论</a></div>`
    : '';
  const likeIco = post.liked ? '♥' : '♡';
  const favIco = post.favorited ? '★' : '☆';
  const footer = active ? `<footer class="cm-post-foot">
    <div class="cm-actions">
      <button type="button" class="cm-action ${post.liked ? 'is-on' : ''}" data-cm-like="${h(post.id)}" aria-pressed="${post.liked}" aria-label="${post.liked ? '取消点赞' : '点赞'}">
        <span class="cm-action-ico" data-like-ico>${likeIco}</span><span data-like-label>${post.liked ? '已赞' : '点赞'}</span><span class="cm-count" data-like-count>${post.likeCount}</span>
      </button>
      ${detail
        ? `<button type="button" class="cm-action" data-cm-focus-comment><span class="cm-action-ico">◌</span><span>评论</span><span class="cm-count">${post.commentCount}</span></button>`
        : `<a class="cm-action" href="#community/post/${h(post.id)}/comments"><span class="cm-action-ico">◌</span><span>评论</span><span class="cm-count">${post.commentCount}</span></a>`}
      <button type="button" class="cm-action ${post.favorited ? 'is-on' : ''}" data-cm-fav="${h(post.id)}" aria-pressed="${post.favorited}" aria-label="${post.favorited ? '取消收藏' : '收藏'}">
        <span class="cm-action-ico" data-fav-ico>${favIco}</span><span data-fav-label>${post.favorited ? '已收藏' : '收藏'}</span>
      </button>
      <span class="cm-spacer"></span>
      ${post.isOwner
        ? `<button type="button" class="cm-action cm-danger" data-cm-delete-post="${h(post.id)}">删除</button>`
        : `<button type="button" class="cm-action" data-cm-report="post" data-target="${h(post.id)}">举报</button>`}
    </div>
  </footer>` : '';
  return `<article class="panel cm-post" id="post-${h(post.id)}" data-post="${h(post.id)}">
    <header class="cm-post-head">
      <a class="cm-user-link" href="#community/user/${p(author.id)}">
        ${avatar(author, 'md', false)}
        <span class="cm-user-copy"><b>${h(author.nickname)}</b><small>${h(when(post.created))}${post.isOwner ? ' · 我的动态' : ''}</small></span>
      </a>
      ${!post.isOwner ? followButton({ ...author, following: post.following, followedBy: false }, 'inline', 'cm-post-follow') : ''}
    </header>
    ${stateNote}
    ${kindRow}
    ${post.body ? `<p class="cm-post-body prose">${h(post.body)}</p>` : ''}
    ${images}
    ${preview}
    ${footer}
  </article>`;
}

// ------------------------------------------------------------------ 动态列表（全部 / 关注）

function composer(me, initialKind = 'daily') {
  const kind = KINDS.some(([value]) => value === initialKind) ? initialKind : 'daily';
  return `<section class="panel cm-composer">
    <form data-cm-post-form novalidate>
      <div class="cm-kind-picker" role="group" aria-label="发布类型">
        ${KINDS.map(([value, label]) => `<button type="button" class="cm-kind-pick ${value === kind ? 'is-active' : ''}" data-cm-kind-pick="${value}" aria-pressed="${value === kind}">${label}</button>`).join('')}
      </div>
      <div class="cm-composer-top">
        ${avatar(me, 'md', true)}
        <textarea name="body" rows="3" maxlength="2000" placeholder="${h(KIND_PLACEHOLDER[kind])}" aria-label="动态正文"></textarea>
      </div>
      <div class="cm-kind-extra">
        <p class="cm-kind-hint" data-cm-kind-hint>${h(KIND_HINT[kind])}</p>
        <label class="field cm-location-field" data-cm-lost-fields ${kind === 'lost' ? '' : 'hidden'}>
          <span>丢失 / 拾到地点</span>
          <input type="text" name="location" maxlength="120" placeholder="例如：图书馆三楼自习区 / 二食堂门口" autocomplete="off">
        </label>
      </div>
      <div class="cm-previews" data-cm-previews hidden></div>
      <div class="cm-composer-bar">
        <label class="button secondary small cm-file-button">${icon('image')}<span>添加图片</span><input type="file" name="images" accept="image/png,image/jpeg,image/gif" multiple data-cm-files hidden></label>
        <span class="muted cm-hint" data-cm-count>最多 9 张图片</span>
        <span class="cm-spacer"></span>
        <p class="form-error" role="alert" data-form-error></p>
        <button type="submit" class="button primary">发布动态</button>
      </div>
    </form>
  </section>`;
}

async function feedView(scope, route, kindFilter = 'all') {
  const following = scope === 'following';
  const activeKind = scope === 'all' && (kindFilter === 'help' || kindFilter === 'lost') ? kindFilter : 'all';
  const feedQuery = pageNo => '/community/feed?scope=' + p(scope) + '&page=' + pageNo + (activeKind === 'all' ? '' : '&kind=' + p(activeKind));
  const [me, data, hot] = await Promise.all([
    api('/community/profile'),
    api(feedQuery(0)),
    following ? Promise.resolve(null) : api('/community/hot')
  ]);
  const posts = data.posts || [];
  const active = following ? 'following' : 'feed';
  const heading = following ? '关注动态' : activeKind === 'help' ? '求助问答' : activeKind === 'lost' ? '失物招领' : '全部动态';
  const description = following ? '这里只展示你关注的社区成员发布的动态。'
    : activeKind === 'help' ? '遇到学习或生活上的问题？把问题说清楚，让同学和老师帮你出主意；有帮助的回答可以被采纳为最佳回答。'
    : activeKind === 'lost' ? '丢了东西别着急，捡到物品也可以在这里发布。写清地点和物品特征，找回后可以标记「已找回」。'
    : '看看本校的同学们都在分享什么，给喜欢的动态点个赞吧。';
  const emptyText = following
    ? empty('关注动态还是空的', '去「全部动态」认识新同学，关注后就能在这里看到他们的分享。', aBtn('去全部动态', '#community', 'secondary'))
    : activeKind === 'help' ? empty('还没有求助问答', '遇到问题？在发帖区选择「求助问答」，发出第一条求助吧。')
    : activeKind === 'lost' ? empty('还没有失物招领', '丢了东西或捡到物品？在发帖区选择「失物招领」发布一则启事吧。')
    : empty('还没有动态', '来发布第一条校园动态吧。');
  const more = data.hasMore ? `<div class="cm-more"><button type="button" class="button secondary" data-cm-feed-more data-next="1">加载更多动态</button></div>` : '';
  const filters = scope === 'all' ? kindFilterTabs(activeKind) : '';
  const initialKind = activeKind === 'help' || activeKind === 'lost' ? activeKind : 'daily';
  const feedHtml = `${filters}${composer(me, initialKind)}<div class="cm-feed" data-feed-list>${posts.map(post => postCard(post)).join('')}</div><div data-feed-empty ${posts.length ? 'hidden' : ''}>${emptyText}</div>${more}`;
  const html = following
    ? pageFrame(active, `<div class="cm-narrow">${title(heading, description)}${feedHtml}</div>`)
    : pageFrame(active, `${title(heading, description)}<div class="cm-layout">
        <div class="cm-main">${feedHtml}</div>
        <aside class="cm-side">${hotCard(hot?.posts || [])}${tipsCard()}</aside>
      </div>`);
  return {
    caption: '校园社区 · ' + heading,
    html,
    mount: () => {
      const page = root.querySelector('.cm-page');
      if (!page) return;
      bindActions(page, route, { me });
      bindComposer(page, route, { files: [], kind: initialKind, filter: activeKind });
      wireLoadMore(page, '[data-cm-feed-more]', '[data-feed-list]', '[data-feed-empty]',
        pageNo => api(feedQuery(pageNo)));
    }
  };
}

function bindComposer(page, route, state) {
  const form = page.querySelector('[data-cm-post-form]');
  if (!form) return;
  const input = form.querySelector('[data-cm-files]');
  const previews = form.querySelector('[data-cm-previews]');
  const hint = form.querySelector('[data-cm-count]');
  const errorLine = form.querySelector('[data-form-error]');
  const render = () => {
    previews.innerHTML = state.files.map((entry, index) =>
      `<div class="cm-preview"><img src="${entry.url}" alt="待发布图片 ${index + 1}"><button type="button" data-cm-unpick="${index}" aria-label="移除第 ${index + 1} 张图片">×</button></div>`).join('');
    previews.hidden = state.files.length === 0;
    hint.textContent = state.files.length ? `已选 ${state.files.length}/9 张` : '最多 9 张图片';
  };
  const setKind = kind => {
    state.kind = kind;
    form.dataset.kind = kind;
    for (const button of form.querySelectorAll('[data-cm-kind-pick]')) {
      const on = button.dataset.cmKindPick === kind;
      button.classList.toggle('is-active', on);
      button.setAttribute('aria-pressed', String(on));
    }
    form.elements.body.placeholder = KIND_PLACEHOLDER[kind] || KIND_PLACEHOLDER.daily;
    const kindHint = form.querySelector('[data-cm-kind-hint]');
    if (kindHint) kindHint.textContent = KIND_HINT[kind] || KIND_HINT.daily;
    const lostFields = form.querySelector('[data-cm-lost-fields]');
    if (lostFields) lostFields.hidden = kind !== 'lost';
  };
  setKind(KINDS.some(([value]) => value === state.kind) ? state.kind : 'daily');
  form.addEventListener('change', event => {
    if (event.target !== input) return;
    errorLine.textContent = '';
    for (const file of [...input.files]) {
      if (state.files.length >= 9) { errorLine.textContent = '每条动态最多上传 9 张图片'; break; }
      if (!/^image\/(png|jpeg|gif)$/.test(file.type)) { errorLine.textContent = '仅支持 PNG、JPEG 或 GIF 图片'; continue; }
      if (file.size > 8_000_000) { errorLine.textContent = '单张图片不能超过 8 MB'; continue; }
      state.files.push({ file, url: URL.createObjectURL(file) });
    }
    input.value = '';
    render();
  });
  form.addEventListener('click', event => {
    const pick = event.target.closest('[data-cm-kind-pick]');
    if (pick) {
      setKind(pick.dataset.cmKindPick);
      errorLine.textContent = '';
      return;
    }
    const remove = event.target.closest('[data-cm-unpick]');
    if (!remove) return;
    const index = Number(remove.dataset.cmUnpick);
    if (Number.isInteger(index) && state.files[index]) {
      URL.revokeObjectURL(state.files[index].url);
      state.files.splice(index, 1);
      render();
    }
  });
  form.addEventListener('submit', async event => {
    event.preventDefault();
    if (form.dataset.busy === 'true') return;
    errorLine.textContent = '';
    const text = form.elements.body.value.trim();
    const kind = state.kind || 'daily';
    const locationField = form.elements.location;
    const locationValue = locationField ? locationField.value.trim() : '';
    if ((kind === 'help' || kind === 'lost') && !text) {
      errorLine.textContent = kind === 'help' ? '求助问答需要填写问题描述' : '失物招领需要填写物品描述';
      form.elements.body.focus();
      return;
    }
    if (!text && !state.files.length) { errorLine.textContent = '写点文字或添加图片后再发布'; return; }
    if (kind === 'lost' && !locationValue) {
      errorLine.textContent = '失物招领请填写丢失或拾到地点';
      locationField?.focus();
      return;
    }
    form.dataset.busy = 'true';
    const submit = form.querySelector('button[type=submit]');
    if (submit) submit.disabled = true;
    const data = new FormData();
    data.append('body', text);
    data.append('kind', kind);
    if (kind === 'lost') data.append('location', locationValue);
    state.files.forEach(entry => data.append('images', entry.file));
    try {
      await api('/community/posts', { body: data });
      state.files.forEach(entry => URL.revokeObjectURL(entry.url));
      state.files.length = 0;
      toast(kind === 'daily' ? '动态已发布' : KIND_LABEL[kind] + '已发布');
      if (state.filter && state.filter !== 'all' && state.filter !== kind) location.hash = '#community';
      else await route();
    } catch (err) {
      errorLine.textContent = err.message;
    } finally {
      form.dataset.busy = 'false';
      if (submit) submit.disabled = false;
    }
  });
}

function wireLoadMore(page, buttonSelector, listSelector, emptySelector, fetchPage) {
  const button = page.querySelector(buttonSelector);
  const list = page.querySelector(listSelector);
  if (!button || !list) return;
  button.addEventListener('click', async () => {
    if (button.dataset.loading === 'true') return;
    button.dataset.loading = 'true';
    button.disabled = true;
    const old = button.textContent;
    button.textContent = '正在加载…';
    try {
      const next = Number(button.dataset.next || 1);
      const data = await fetchPage(next);
      if (data.posts?.length) list.insertAdjacentHTML('beforeend', data.posts.map(post => postCard(post)).join(''));
      button.dataset.next = String(next + 1);
      if (emptySelector) { const blank = page.querySelector(emptySelector); if (blank) blank.hidden = true; }
      if (!data.hasMore) button.closest('.cm-more')?.remove();
      else button.disabled = false;
    } catch (err) {
      toast(err.message, 'error');
      button.disabled = false;
    } finally {
      button.textContent = old;
      button.dataset.loading = 'false';
    }
  });
}

// ------------------------------------------------------------------ 同步页面状态

function syncLike(page, postId, data) {
  for (const el of page.querySelectorAll('[data-cm-like]')) {
    if (el.dataset.cmLike !== postId) continue;
    el.classList.toggle('is-on', data.liked);
    el.setAttribute('aria-pressed', String(data.liked));
    el.setAttribute('aria-label', data.liked ? '取消点赞' : '点赞');
    const ico = el.querySelector('[data-like-ico]'); if (ico) ico.textContent = data.liked ? '♥' : '♡';
    const label = el.querySelector('[data-like-label]'); if (label) label.textContent = data.liked ? '已赞' : '点赞';
    const count = el.querySelector('[data-like-count]'); if (count) count.textContent = String(data.likeCount);
  }
}

function syncFavorite(page, postId, favorited) {
  for (const el of page.querySelectorAll('[data-cm-fav]')) {
    if (el.dataset.cmFav !== postId) continue;
    el.classList.toggle('is-on', favorited);
    el.setAttribute('aria-pressed', String(favorited));
    el.setAttribute('aria-label', favorited ? '取消收藏' : '收藏');
    const ico = el.querySelector('[data-fav-ico]'); if (ico) ico.textContent = favorited ? '★' : '☆';
    const label = el.querySelector('[data-fav-label]'); if (label) label.textContent = favorited ? '已收藏' : '收藏';
  }
}

function syncFollow(page, userId, result) {
  for (const el of page.querySelectorAll('[data-cm-follow]')) {
    if (el.dataset.cmFollow !== userId) continue;
    const style = el.dataset.followStyle || 'inline';
    el.dataset.following = String(result.following);
    el.dataset.followedBy = String(result.followedBy);
    el.classList.toggle('is-following', result.following);
    el.classList.toggle('is-mutual', result.mutual);
    el.setAttribute('aria-pressed', String(result.following));
    el.setAttribute('aria-label', result.following ? '取消关注' : '关注');
    const label = el.querySelector('[data-follow-label]');
    if (label) label.textContent = followText(style, result);
    if (style === 'profile' || style === 'chat') {
      el.classList.toggle('primary', !result.following);
      el.classList.toggle('secondary', result.following);
    }
  }
  for (const el of page.querySelectorAll('[data-follower-count]')) {
    if (el.dataset.followerCount === userId) el.textContent = String(result.followerCount);
  }
  for (const el of page.querySelectorAll('[data-cm-relation]')) {
    if (el.dataset.cmRelation !== userId) continue;
    el.textContent = result.mutual ? '互相关注' : result.following ? '已关注' : result.followedBy ? '关注了你' : '';
    el.className = 'cm-relation ' + (result.mutual ? 'is-mutual' : (result.following || result.followedBy) ? 'is-following' : '');
  }
}

function goComment(postId, commentId, route) {
  const target = '#community/post/' + p(postId) + '/comment/' + p(commentId);
  if (location.hash === target) { route(); return; }
  location.hash = target;
}

// ------------------------------------------------------------------ 点击操作（委托）

function bindActions(page, route, ctx = {}) {
  page.addEventListener('click', async event => {
    const hit = selector => event.target.closest?.(selector);
    try {
      const like = hit('[data-cm-like]');
      if (like) {
        const id = like.dataset.cmLike;
        like.disabled = true;
        try { syncLike(page, id, await post('/community/posts/' + p(id) + '/like')); }
        catch (err) { toast(err.message, 'error'); }
        finally { like.disabled = false; }
        return;
      }
      const fav = hit('[data-cm-fav]');
      if (fav) {
        const id = fav.dataset.cmFav;
        fav.disabled = true;
        try {
          const result = await post('/community/posts/' + p(id) + '/favorite');
          if (page.querySelector('[data-favorites-list]')) {
            toast(result.favorited ? '已收藏' : '已取消收藏');
            await route({ keepScroll: window.scrollY });
          } else syncFavorite(page, id, result.favorited);
        } catch (err) { toast(err.message, 'error'); }
        finally { fav.disabled = false; }
        return;
      }
      const follow = hit('[data-cm-follow]');
      if (follow) {
        const id = follow.dataset.cmFollow;
        follow.disabled = true;
        try {
          const result = await post('/community/users/' + p(id) + '/follow');
          syncFollow(page, id, result);
          toast(result.following ? '已关注' : '已取消关注');
          const path = location.hash.slice(1);
          if (path.startsWith('community/messages/') || (path.startsWith('community/following') && !result.following)) {
            await route({ keepScroll: window.scrollY });
          }
        } catch (err) { toast(err.message, 'error'); }
        finally { follow.disabled = false; }
        return;
      }
      const report = hit('[data-cm-report]');
      if (report) {
        openReport(report.dataset.cmReport, report.dataset.target);
        return;
      }
      const removePost = hit('[data-cm-delete-post]');
      if (removePost) {
        const id = removePost.dataset.cmDeletePost;
        modal('删除动态', '<p>删除后，这条动态将从社区中移除，其他同学的点赞、评论和收藏也将无法再看到它。</p><input type="hidden" name="confirm" value="1">', async () => {
          await post('/community/posts/' + p(id) + '/delete');
          toast('动态已删除');
          await route({ keepScroll: window.scrollY });
        }, '确认删除');
        return;
      }
      const accept = hit('[data-cm-accept]');
      if (accept) {
        accept.disabled = true;
        try {
          const result = await post('/community/posts/' + p(accept.dataset.postId) + '/accept', { commentId: accept.dataset.cmAccept });
          toast(result.resolved ? '已采纳为最佳回答' : '已取消采纳');
          await route({ keepScroll: window.scrollY });
        } catch (err) {
          toast(err.message, 'error');
          accept.disabled = false;
        }
        return;
      }
      const lostToggle = hit('[data-cm-lost-toggle]');
      if (lostToggle) {
        lostToggle.disabled = true;
        try {
          const result = await post('/community/posts/' + p(lostToggle.dataset.cmLostToggle) + '/resolve');
          toast(result.resolved ? '已标记为已找回' : '已重新开启寻找');
          await route({ keepScroll: window.scrollY });
        } catch (err) {
          toast(err.message, 'error');
          lostToggle.disabled = false;
        }
        return;
      }
      const removeComment = hit('[data-cm-delete-comment]');
      if (removeComment) {
        const id = removeComment.dataset.cmDeleteComment;
        modal('删除评论', '<p>确定删除这条评论吗？删除后无法恢复。</p><input type="hidden" name="confirm" value="1">', async () => {
          await post('/community/comments/' + p(id) + '/delete');
          toast('评论已删除');
          await route({ keepScroll: window.scrollY });
        }, '确认删除');
        return;
      }
      const reply = hit('[data-cm-reply]');
      if (reply) {
        const commentId = reply.dataset.cmReply, postId = reply.dataset.postId, name = reply.dataset.replyName || '同学';
        modal('回复 ' + name, `${area('回复内容', 'body', '', true, 1000)}<small class="muted">回复会公开显示在帖子评论中，请保持友善。</small>`, async values => {
          const created = await post('/community/posts/' + p(postId) + '/comments', { body: values.body, replyTo: commentId });
          toast('回复已发布');
          goComment(postId, created.id, route);
        }, '发布回复');
        return;
      }
      const image = hit('[data-cm-image]');
      if (image) {
        info('查看图片', `<div class="cm-lightbox"><img src="${h(image.dataset.cmImage)}" alt="动态配图"></div>`);
        return;
      }
      const edit = hit('[data-cm-edit-profile]');
      if (edit) {
        const me = ctx.me || await api('/community/profile');
        openProfileEditor(me, route);
        return;
      }
      const resetAvatar = hit('[data-cm-reset-avatar]');
      if (resetAvatar) {
        modal('恢复默认头像', '<p>恢复后将使用昵称首字作为默认头像，确定继续吗？</p><input type="hidden" name="confirm" value="1">', async () => {
          await post('/community/profile/avatar/reset');
          toast('已恢复默认头像');
          await route({ keepScroll: window.scrollY });
        }, '恢复默认');
        return;
      }
      const notice = hit('[data-cm-notice]');
      if (notice) {
        if (event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
        event.preventDefault();
        const id = notice.dataset.cmNotice, link = notice.getAttribute('href');
        try { await post('/community/notifications/' + p(id) + '/read'); await refreshCommunityUnread(); }
        catch (err) { toast(err.message, 'error'); }
        if (location.hash === link) await route({ keepScroll: window.scrollY });
        else location.hash = link;
        return;
      }
      const readAll = hit('[data-cm-read-all]');
      if (readAll) {
        readAll.disabled = true;
        try {
          await post('/community/notifications/read-all');
          await refreshCommunityUnread();
          toast('已全部标为已读');
          await route({ keepScroll: window.scrollY });
        } catch (err) { toast(err.message, 'error'); }
        finally { readAll.disabled = false; }
        return;
      }
      const resolve = hit('[data-cm-resolve]');
      if (resolve) {
        const action = resolve.dataset.cmResolve, reportId = resolve.dataset.report;
        if (action === 'remove') {
          modal('下架违规内容', '<p>下架后，该内容将从社区中隐藏，相关待处理举报会一并结案。确定下架吗？</p><input type="hidden" name="confirm" value="1">', async () => {
            const result = await post('/community/reports/' + p(reportId) + '/resolve', { action: 'remove' });
            toast(`已下架违规内容，共处理 ${result.resolved} 条举报`);
            await route({ keepScroll: window.scrollY });
          }, '确认下架');
        } else {
          resolve.disabled = true;
          try {
            await post('/community/reports/' + p(reportId) + '/resolve', { action: 'dismiss' });
            toast('已驳回举报');
            await route({ keepScroll: window.scrollY });
          } catch (err) { toast(err.message, 'error'); resolve.disabled = false; }
        }
        return;
      }
      const focusComment = hit('[data-cm-focus-comment]');
      if (focusComment) {
        const box = page.querySelector('[data-cm-comment-input]');
        if (box) { box.scrollIntoView({ block: 'center', behavior: 'smooth' }); box.focus(); }
        return;
      }
    } catch (err) {
      toast(err.message || '操作未完成', 'error');
    }
  });
}

function openReport(type, targetId) {
  modal(type === 'post' ? '举报帖子' : '举报评论', `<div class="form">${select('举报原因', 'reason', REASONS, 'spam')}${area('补充说明（可选）', 'detail', '', false, 500)}<small class="muted">举报会提交给本校管理员人工审核，请如实说明情况。</small></div>`, async values => {
    await post('/community/reports', { targetType: type, targetId, reason: values.reason, detail: values.detail || '' });
    toast('举报已提交，学校管理员会尽快处理');
  }, '提交举报');
}

function openProfileEditor(profile, route) {
  modal('编辑社区资料', `<div class="form">
    ${field('社区昵称', 'nickname', 'text', profile.nickname, { extra: 'maxlength="20" autocomplete="off"' })}
    ${select('性别', 'gender', [['', '不公开'], ['male', '男'], ['female', '女'], ['other', '其他']], profile.gender, false)}
    ${area('个人简介', 'bio', profile.bio, false, 200)}
    <small class="muted">这里是社区公开资料，不会显示你的真实姓名、学号、教师号或邮箱。</small>
  </div>`, async values => {
    await post('/community/profile', { nickname: values.nickname, gender: values.gender || '', bio: values.bio || '' });
    toast('社区资料已保存');
    await route({ keepScroll: window.scrollY });
  }, '保存修改');
}

// ------------------------------------------------------------------ 帖子详情与评论

function commentItem(comment, postId, isReply) {
  const state = comment.state;
  const admin = session.user.role === 'admin';
  const showBody = state === 'published' || admin;
  const accepted = comment.accepted === true && state === 'published';
  const replyPrefix = comment.replyTo && isReply ? `<a class="cm-reply-to" href="#community/user/${p(comment.replyTo.id)}">@${h(comment.replyTo.nickname)}</a> ` : '';
  const body = showBody
    ? `<p class="cm-comment-body prose">${replyPrefix}${h(comment.body)}</p>`
    : `<p class="cm-comment-missing">${state === 'removed' ? '该评论已被学校管理员下架。' : '该评论已删除。'}</p>`;
  const controls = state === 'published' ? `<div class="cm-comment-actions">
    ${comment.canAccept ? `<button type="button" class="cm-mini-action cm-accept-toggle ${accepted ? 'is-on' : ''}" data-cm-accept="${h(comment.id)}" data-post-id="${h(postId)}" aria-pressed="${accepted}">${accepted ? '取消采纳' : '采纳回答'}</button>` : ''}
    <button type="button" class="cm-mini-action" data-cm-reply="${h(comment.id)}" data-reply-name="${h(comment.author.nickname)}" data-post-id="${h(postId)}">回复</button>
    ${comment.canDelete ? `<button type="button" class="cm-mini-action cm-danger" data-cm-delete-comment="${h(comment.id)}">删除</button>` : ''}
    ${comment.canReport ? `<button type="button" class="cm-mini-action" data-cm-report="comment" data-target="${h(comment.id)}">举报</button>` : ''}
  </div>` : '';
  const replies = !isReply && comment.replies?.length ? `<div class="cm-replies">${comment.replies.map(item => commentItem(item, postId, true)).join('')}</div>` : '';
  return `<div class="cm-comment ${isReply ? 'cm-reply' : ''} ${state !== 'published' ? 'is-missing' : ''} ${accepted ? 'is-accepted' : ''}" id="comment-${h(comment.id)}">
    ${avatar(comment.author, 'sm', true)}
    <div class="cm-comment-main">
      <div class="cm-comment-head"><a class="cm-comment-name" href="#community/user/${p(comment.author.id)}"><b>${h(comment.author.nickname)}</b></a>${accepted ? '<span class="cm-best-badge">最佳回答</span>' : ''}${state !== 'published' ? badge(state === 'removed' ? '已下架' : '已删除', 'amber') : ''}<small title="${h(fullTime(comment.created))}">${h(when(comment.created))}</small></div>
      ${body}${controls}
    </div>
    ${replies}
  </div>`;
}

function buildPostView(data, authorProfile, postId, rest, route) {
  const post = data.post;
  const kind = post.kind || 'daily';
  const isHelp = kind === 'help';
  const anchor = rest[2] === 'comment' ? rest[3] : (rest[2] === 'comments' ? 'comments' : '');
  const threads = data.comments || [];
  const active = '';
  const commentLabel = isHelp ? '回答' : '评论';
  const commentPlaceholder = isHelp ? '写下你的回答，帮助同学解决问题…'
    : kind === 'lost' ? '提供线索，或补充失物招领信息…' : '写下你的评论，和大家友善交流…';
  const backHref = kind === 'help' ? '#community/help' : kind === 'lost' ? '#community/lost' : '#community';
  const backLabel = kind === 'help' ? '返回求助问答' : kind === 'lost' ? '返回失物招领' : '返回全部动态';
  const composerHtml = post.state === 'published'
    ? `<form class="cm-comment-form" data-cm-comment-form novalidate>
        <textarea name="body" rows="3" maxlength="1000" placeholder="${h(commentPlaceholder)}" aria-label="${commentLabel}内容" data-cm-comment-input></textarea>
        <div class="cm-comment-bar"><p class="form-error" role="alert" data-form-error></p><button type="submit" class="button primary">发表${commentLabel}</button></div>
      </form>`
    : `<div class="callout bad">该动态当前不可评论。</div>`;
  const commentList = threads.length
    ? `<div class="cm-comment-list">${threads.map(comment => commentItem(comment, postId, false)).join('')}</div>`
    : isHelp ? empty('还没有回答', post.state === 'published' ? '知道答案？来帮助这位同学吧。' : '')
    : empty('还没有评论', post.state === 'published' ? '来留下第一条友善的评论吧。' : '');
  const answerHint = isHelp ? `<span class="cm-answer-hint">${post.resolved ? '已采纳最佳回答' : post.isOwner ? '有帮助的回答可以采纳为最佳回答' : '来帮同学出出主意吧'}</span>` : '';
  const html = pageFrame(active, `<div class="cm-layout">
    <div class="cm-main">
      <a class="back" href="${backHref}">${icon('back')} ${backLabel}</a>
      ${postCard(post, { detail: true })}
      <section class="panel cm-comments" id="comments">
        <header class="panel-head"><h2>${commentLabel} <span class="cm-count-pill">${post.commentCount}</span></h2>${answerHint}</header>
        ${composerHtml}${commentList}
      </section>
    </div>
    <aside class="cm-side">${sideProfile(authorProfile)}${tipsCard()}</aside>
  </div>`);
  return {
    caption: '校园社区 · 动态详情',
    html,
    mount: () => {
      const page = root.querySelector('.cm-page');
      if (!page) return;
      bindActions(page, route, { me: authorProfile.isSelf ? authorProfile : undefined });
      bindCommentForm(page, route, postId);
      if (anchor) {
        const reveal = () => {
          const el = anchor === 'comments' ? page.querySelector('#comments') : page.querySelector('#comment-' + anchor);
          if (el) { el.scrollIntoView({ block: 'center' }); el.classList.add('is-target'); }
        };
        requestAnimationFrame(reveal);
        // 图片稍后加载会撑开页面高度：加载完成后重新定位，确保提醒/回复链接仍能落到目标评论
        for (const img of page.querySelectorAll('.cm-post img,.cm-comment img,.cm-side img')) {
          if (img.complete) continue;
          img.addEventListener('load', () => requestAnimationFrame(reveal), { once: true });
          img.addEventListener('error', () => requestAnimationFrame(reveal), { once: true });
        }
        setTimeout(reveal, 600);
      }
    }
  };
}

function bindCommentForm(page, route, postId) {
  const form = page.querySelector('[data-cm-comment-form]');
  if (!form) return;
  const box = form.elements.body;
  const errorLine = form.querySelector('[data-form-error]');
  form.addEventListener('submit', async event => {
    event.preventDefault();
    if (form.dataset.busy === 'true') return;
    errorLine.textContent = '';
    const body = box.value.trim();
    if (!body) { errorLine.textContent = '评论内容不能为空'; box.focus(); return; }
    form.dataset.busy = 'true';
    const submit = form.querySelector('button[type=submit]');
    if (submit) submit.disabled = true;
    try {
      const created = await post('/community/posts/' + p(postId) + '/comments', { body });
      toast('评论已发布');
      box.value = '';
      goComment(postId, created.id, route);
    } catch (err) {
      errorLine.textContent = err.message;
    } finally {
      form.dataset.busy = 'false';
      if (submit) submit.disabled = false;
    }
  });
}

// ------------------------------------------------------------------ 个人社区主页

async function profileView(id, route) {
  const [profile, posts] = await Promise.all([api('/community/users/' + p(id)), api('/community/users/' + p(id) + '/posts?page=0')]);
  const isSelf = profile.isSelf;
  const active = isSelf ? 'me' : '';
  const gender = GENDER[profile.gender] ? badge(GENDER[profile.gender]) : '';
  const actions = isSelf
    ? `${btn('编辑资料', 'primary', 'button', 'data-cm-edit-profile')}
       <label class="button secondary cm-file-button">更换头像<input type="file" accept="image/png,image/jpeg,image/gif" data-cm-avatar-file hidden></label>
       ${profile.avatar ? btn('恢复默认头像', 'text', 'button', 'data-cm-reset-avatar') : ''}
       ${aBtn(`我的收藏 (${profile.favoriteCount || 0})`, '#community/favorites', 'secondary')}`
    : `${followButton(profile, 'profile')}<a class="button secondary" href="#community/messages/${p(profile.id)}">${icon('mail')} 私信</a>`;
  const postsHtml = posts.posts.map(post => postCard(post)).join('');
  const emptyText = isSelf
    ? empty('还没有发布动态', '去「全部动态」发布第一条校园动态吧。', aBtn('去发布动态', '#community', 'primary'))
    : empty('TA 还没有发布动态', '等 TA 分享第一条校园动态吧。');
  const more = posts.hasMore ? `<div class="cm-more"><button type="button" class="button secondary" data-cm-user-more data-next="1">加载更多动态</button></div>` : '';
  const html = pageFrame(active, `<div class="cm-narrow cm-profile-page"><section class="cm-profile">
      <div class="cm-profile-banner" aria-hidden="true"><span></span><span></span><span></span></div>
      <div class="cm-profile-main">
        <div class="cm-profile-avatar">${avatar(profile, 'xl', false)}</div>
        <div class="cm-profile-copy">
          <div class="cm-profile-name"><h2>${h(profile.nickname)}</h2>${gender}${!isSelf ? `<span class="cm-relation ${profile.mutual ? 'is-mutual' : (profile.following || profile.followedBy) ? 'is-following' : ''}" data-cm-relation="${h(profile.id)}">${h(relationText(profile))}</span>` : badge('我的社区身份', 'mint')}</div>
          <p class="cm-profile-bio">${h(profile.bio || (isSelf ? '还没有填写个人简介，点击「编辑资料」完善你的社区名片。' : '这位同学还没有填写个人简介。'))}</p>
        </div>
        <div class="cm-profile-actions">${actions}</div>
      </div>
      <div class="cm-profile-stats">
        <div class="cm-stat"><b>${profile.postCount}</b><small>动态</small></div>
        <div class="cm-stat"><b>${profile.likeCount}</b><small>累计获赞</small></div>
        <a class="cm-stat" href="#community/user/${p(profile.id)}/following"><b>${profile.followingCount}</b><small>关注</small></a>
        <a class="cm-stat" href="#community/user/${p(profile.id)}/followers"><b data-follower-count="${h(profile.id)}">${profile.followerCount}</b><small>粉丝</small></a>
      </div>
    </section>
    <section class="panel cm-user-posts">
      <header class="panel-head"><h2>${isSelf ? '我发布的动态' : 'TA 的动态'}</h2>${isSelf ? `<a class="button text small" href="#community/favorites">我的收藏 (${profile.favoriteCount || 0})</a>` : ''}</header>
      <div class="cm-feed" data-user-posts-list data-user-posts-owner="${h(profile.id)}">${postsHtml}</div>
      <div data-user-posts-empty ${posts.posts.length ? 'hidden' : ''}>${emptyText}</div>
      ${more}
    </section></div>`);
  return {
    caption: isSelf ? '校园社区 · 我的主页' : '校园社区 · ' + profile.nickname,
    html,
    mount: () => {
      const page = root.querySelector('.cm-page');
      if (!page) return;
      bindActions(page, route, { me: isSelf ? profile : undefined });
      bindAvatarInput(page, route);
      wireLoadMore(page, '[data-cm-user-more]', '[data-user-posts-list]', '[data-user-posts-empty]',
        pageNo => api('/community/users/' + p(id) + '/posts?page=' + pageNo));
    }
  };
}

function bindAvatarInput(page, route) {
  const input = page.querySelector('[data-cm-avatar-file]');
  if (!input) return;
  input.addEventListener('change', async () => {
    const file = input.files?.[0];
    if (!file) return;
    if (!/^image\/(png|jpeg|gif)$/.test(file.type)) { toast('仅支持 PNG、JPEG 或 GIF 图片', 'error'); input.value = ''; return; }
    if (file.size > 5_000_000) { toast('头像图片不能超过 5 MB', 'error'); input.value = ''; return; }
    const data = new FormData();
    data.append('file', file);
    try {
      await api('/community/profile/avatar', { body: data });
      toast('社区头像已更新');
      await route({ keepScroll: window.scrollY });
    } catch (err) { toast(err.message, 'error'); }
    finally { input.value = ''; }
  });
}

async function connectionsView(id, kind, route) {
  const data = await api('/community/users/' + p(id) + '/' + kind);
  const target = data.profile, members = data.members || [];
  const active = target.isSelf ? 'me' : '';
  const following = kind === 'following';
  const heading = following ? `${target.nickname} 的关注` : `${target.nickname} 的粉丝`;
  const memberHtml = members.map(member => `<article class="panel cm-member">
    ${avatar(member, 'lg', true)}
    <div class="cm-member-copy">
      <div class="cm-member-name"><a href="#community/user/${p(member.id)}"><b>${h(member.nickname)}</b></a>${GENDER[member.gender] ? badge(GENDER[member.gender]) : ''}<span class="cm-relation ${member.mutual ? 'is-mutual' : (member.following || member.followedBy) ? 'is-following' : ''}" data-cm-relation="${h(member.id)}">${member.isSelf ? '' : h(relationText(member))}</span></div>
      <p class="cm-member-bio">${h(member.bio || '这位同学还没有填写个人简介。')}</p>
      <small>${member.postCount} 条动态 · ${member.followerCount} 位粉丝</small>
    </div>
    <div class="cm-member-actions">${member.isSelf ? badge('我', 'mint') : followButton(member, 'member')}<a class="button text small" href="#community/user/${p(member.id)}">主页</a></div>
  </article>`).join('');
  const blank = following
    ? empty('还没有关注任何人', '在社区里遇到感兴趣的同学，可以在 TA 的主页点击「关注」。', aBtn('去逛逛社区', '#community', 'secondary'))
    : empty('还没有粉丝', '多分享一些有趣的动态，让更多同学认识你吧。');
  const html = pageFrame(active, `<div class="cm-narrow"><a class="back" href="#community/user/${p(id)}">${icon('back')} 返回 ${h(target.nickname)} 的主页</a>
    ${title(heading, `${members.length} 位社区成员`, aBtn('我的主页', '#community/user/' + p(uid()), 'secondary small'))}
    <div class="cm-member-list">${memberHtml || blank}</div></div>`);
  return {
    caption: '校园社区 · ' + heading,
    html,
    mount: () => { const page = root.querySelector('.cm-page'); if (page) bindActions(page, route, {}); }
  };
}

async function favoritesView(route) {
  const data = await api('/community/favorites?page=0');
  const posts = data.posts || [];
  const more = data.hasMore ? `<div class="cm-more"><button type="button" class="button secondary" data-cm-fav-more data-next="1">加载更多收藏</button></div>` : '';
  const blank = empty('还没有收藏', '看到喜欢的动态，点一下「收藏」就会出现在这里。', aBtn('去逛逛社区', '#community', 'secondary'));
  const html = pageFrame('favorites', `<div class="cm-narrow">${title('我的收藏', '收藏夹仅自己可见，展示你收藏过的已发布动态。', aBtn('我的主页', '#community/user/' + p(uid()), 'secondary small'))}
    <div class="cm-feed" data-favorites-list data-fav-list>${posts.map(post => postCard(post)).join('')}</div>
    <div data-fav-empty ${posts.length ? 'hidden' : ''}>${blank}</div>${more}</div>`);
  return {
    caption: '校园社区 · 我的收藏',
    html,
    mount: () => {
      const page = root.querySelector('.cm-page');
      if (!page) return;
      bindActions(page, route, {});
      wireLoadMore(page, '[data-cm-fav-more]', '[data-fav-list]', '[data-fav-empty]',
        pageNo => api('/community/favorites?page=' + pageNo));
    }
  };
}

// ------------------------------------------------------------------ 消息提醒

function noticeRow(n) {
  const context = n.kind === 'favorite' ? `${n.actor.nickname} · ${when(n.created)}` : when(n.created);
  return `<a class="cm-notice ${n.seen ? '' : 'is-unread'}" href="${h(n.link)}" data-cm-notice="${h(n.id)}">
    ${avatar(n.actor, 'md', false)}
    <span class="cm-notice-copy">
      <b class="cm-notice-title">${h(n.title)}</b>
      ${n.preview ? `<span class="cm-notice-quote">${h(n.preview)}</span>` : ''}
      <small title="${h(fullTime(n.created))}">${h(context)}</small>
    </span>
    ${n.seen ? '' : '<i class="cm-unread-dot" aria-label="未读"></i>'}
  </a>`;
}

async function noticesView(route) {
  const list = await api('/community/notifications');
  const unseen = list.filter(n => !n.seen).length;
  const action = unseen ? btn('全部标为已读', 'secondary', 'button', 'data-cm-read-all') : '';
  const body = list.length
    ? `<section class="panel cm-notice-panel"><div class="cm-notice-list">${list.map(noticeRow).join('')}</div></section>`
    : empty('还没有消息提醒', '当有人赞了你的帖子、评论、收藏、关注你或给你发私信时，会在这里提醒你。');
  return {
    caption: '校园社区 · 消息提醒',
    html: pageFrame('notices', `<div class="cm-narrow">${title('消息提醒', unseen ? `还有 ${unseen} 条未读提醒。点击任意提醒即可回到帖子、评论、主页或私信会话。` : '所有提醒都已读。点击任意提醒可直达对应内容。', action)}${body}</div>`),
    mount: () => { const page = root.querySelector('.cm-page'); if (page) bindActions(page, route, {}); }
  };
}

// ------------------------------------------------------------------ 私信

async function messagesView(route) {
  const conversations = await api('/community/conversations');
  const rows = conversations.map(item => {
    const user = item.user;
    return `<a class="cm-conv ${item.unread ? 'is-unread' : ''}" href="#community/messages/${p(user.id)}">
      ${avatar(user, 'lg', false)}
      <span class="cm-conv-copy">
        <span class="cm-conv-name"><b>${h(user.nickname)}</b>${user.mutual ? badge('互相关注', 'mint') : ''}${item.unread ? `<span class="cm-count-badge">${item.unread}</span>` : ''}</span>
        <span class="cm-conv-last">${item.last.mine ? '我：' : ''}${h(item.last.body)}</span>
      </span>
      <small class="cm-conv-time" title="${h(fullTime(item.last.created))}">${h(when(item.last.created))}</small>
    </a>`;
  }).join('');
  const body = conversations.length ? `<section class="panel cm-conv-panel">${rows}</section>` : empty('暂无私信', '在社区主页点击「私信」，可以先给对方发一条打招呼消息。', aBtn('去社区逛逛', '#community', 'secondary'));
  return {
    caption: '校园社区 · 私信',
    html: pageFrame('messages', `<div class="cm-narrow">${title('私信', '互相关注后可以连续交流；尚未互关时，可以先发送一条文字消息打招呼。', aBtn('消息提醒', '#community/notices', 'secondary small'))}${body}</div>`),
    mount: () => { const page = root.querySelector('.cm-page'); if (page) bindActions(page, route, {}); }
  };
}

async function chatView(otherId, route) {
  const conv = await api('/community/conversations/' + p(otherId));
  if (conv.unread > 0) {
    await post('/community/conversations/' + p(otherId) + '/read');
    await refreshCommunityUnread();
  }
  const other = conv.user, me = conv.me;
  const messages = conv.messages || [];
  let gate = '';
  if (!conv.mutual) {
    if (!conv.greetingUsed) {
      gate = `<div class="callout cm-chat-tip"><div><b>先打个招呼吧</b><p>你们尚未互相关注，可以先发送一条文字消息打招呼；对方回关后即可连续聊天。</p></div></div>`;
    } else {
      const why = !conv.following && conv.followedBy ? '对方已经关注了你，回关后即可继续聊天。'
        : conv.following && !conv.followedBy ? '你已关注对方，等待对方回关后即可继续发送消息。'
        : '你们尚未互相关注，且已经使用过一条打招呼消息。互相关注后即可继续聊天。';
      gate = `<div class="callout bad cm-chat-tip"><div><b>继续聊天需要互相关注</b><p>${h(why)}</p></div></div>`;
    }
  }
  const list = messages.map(m => {
    const who = m.mine ? me : other;
    return `<div class="cm-msg ${m.mine ? 'mine' : 'theirs'}">
      ${avatar(who, 'sm', true)}
      <div class="cm-msg-main">
        <div class="cm-msg-meta"><a href="#community/user/${p(who.id)}"><b>${h(who.nickname)}</b></a><small title="${h(fullTime(m.created))}">${h(when(m.created))}</small></div>
        <p class="cm-msg-bubble prose">${h(m.body)}</p>
      </div>
    </div>`;
  }).join('');
  const relations = other.mutual ? badge('互相关注', 'mint') : (other.followedBy && !other.following) ? badge('关注了你', 'amber') : (other.following && !other.followedBy) ? badge('已关注', 'neutral') : '';
  const composer = conv.canSend
    ? `<form class="cm-chat-form" data-cm-chat-form novalidate>
        <textarea name="body" rows="2" maxlength="1000" placeholder="${conv.mutual ? '输入私信内容…' : '写一句友善的招呼…'}" aria-label="私信内容"></textarea>
        <div class="cm-chat-send"><small class="muted">Enter 发送，Shift + Enter 换行</small><p class="form-error" role="alert" data-form-error></p><button type="submit" class="button primary">${conv.mutual ? '发送' : '发送招呼'}</button></div>
      </form>`
    : '';
  const html = pageFrame('messages', `<a class="back" href="#community/messages">${icon('back')} 返回私信列表</a>
    <section class="panel cm-chat">
      <header class="cm-chat-head">
        ${avatar(other, 'lg', true)}
        <div class="cm-chat-who"><div class="row"><h2><a href="#community/user/${p(other.id)}">${h(other.nickname)}</a></h2>${relations}</div><small>${h(other.bio || '这位同学还没有填写简介。')}</small></div>
        <div class="actions">${followButton(other, 'chat')}<a class="button text small" href="#community/user/${p(other.id)}">查看主页</a></div>
      </header>
      ${gate}
      <div class="cm-chat-log" data-chat-log>${list || `<div class="cm-chat-empty">${empty('还没有消息', '发一条友好的招呼，开启对话吧。')}</div>`}</div>
      ${composer || `<div class="cm-chat-locked">${icon('mail')} <span>互相关注后即可继续发送私信。</span></div>`}
    </section>`);
  return {
    caption: '校园社区 · 与 ' + other.nickname + ' 的私信',
    html,
    mount: () => {
      const page = root.querySelector('.cm-page');
      if (!page) return;
      bindActions(page, route, { me });
      bindChatForm(page, route, otherId);
      requestAnimationFrame(() => { const log = page.querySelector('[data-chat-log]'); if (log) log.scrollTop = log.scrollHeight; });
    }
  };
}

function bindChatForm(page, route, otherId) {
  const form = page.querySelector('[data-cm-chat-form]');
  if (!form) return;
  const box = form.elements.body, errorLine = form.querySelector('[data-form-error]');
  box.addEventListener('keydown', event => {
    if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) { event.preventDefault(); form.requestSubmit(); }
  });
  form.addEventListener('submit', async event => {
    event.preventDefault();
    if (form.dataset.busy === 'true') return;
    errorLine.textContent = '';
    const body = box.value.trim();
    if (!body) { errorLine.textContent = '私信内容不能为空'; box.focus(); return; }
    form.dataset.busy = 'true';
    const submit = form.querySelector('button[type=submit]');
    if (submit) submit.disabled = true;
    try {
      const result = await post('/community/messages', { to: otherId, body });
      box.value = '';
      toast(result.greeting ? '招呼已发送，等待对方回关' : '私信已发送');
      await route();
    } catch (err) {
      errorLine.textContent = err.message;
    } finally {
      form.dataset.busy = 'false';
      if (submit) submit.disabled = false;
    }
  });
}

// ------------------------------------------------------------------ 举报管理（学校管理员）

function reportCard(report) {
  const target = report.target || {};
  const typeLabel = report.target?.type === 'comment' ? '评论' : '帖子';
  const pending = report.state === 'pending';
  const stateLabel = TARGET_STATE[target.state] || '内容不存在';
  const stateTone = target.state === 'published' ? 'mint' : target.state ? 'neutral' : 'amber';
  const images = target.images?.length ? `<div class="cm-images report-images ${imageClass(target.images.length)}">${target.images.map(img => `<button type="button" class="cm-img" data-cm-image="${h(img.url)}" aria-label="查看举报图片"><img src="${h(img.url)}" alt="被举报动态配图" loading="lazy"></button>`).join('')}</div>` : '';
  const postContext = report.target?.type === 'comment' && target.postBody
    ? `<p class="cm-report-context"><b>所属动态：</b>${h(target.postBody.length > 160 ? target.postBody.slice(0, 160) + '…' : target.postBody)}</p>` : '';
  const body = target.body ? h(target.body) : '<span class="muted">（无文字内容）</span>';
  const actions = pending
    ? `<div class="actions cm-report-actions">
        ${target.state === 'published' ? `<button type="button" class="button warn" data-cm-resolve="remove" data-report="${h(report.id)}">下架违规内容</button>` : `<span class="muted">该内容已不在展示状态，可直接驳回。</span>`}
        <button type="button" class="button secondary" data-cm-resolve="dismiss" data-report="${h(report.id)}">驳回举报</button>
      </div>`
    : `<p class="cm-report-result">${badge(RESOLUTION[report.resolution] || '已处理', report.resolution === 'removed' ? 'mint' : 'neutral')} ${report.resolvedAt ? `<small>${h(fullTime(report.resolvedAt))}</small>` : ''}</p>`;
  return `<article class="panel cm-report" id="report-${h(report.id)}">
    <header class="cm-report-head">
      <div class="row">${badge(pending ? '待处理' : '已处理', pending ? 'amber' : 'mint')}${badge(typeLabel)}${badge(report.reasonLabel, 'neutral')}</div>
      <small title="${h(fullTime(report.created))}">${h(when(report.created))}</small>
    </header>
    <div class="cm-report-meta">举报人：${avatar(report.reporter, 'sm', true)}<a href="#community/user/${p(report.reporter.id)}"><b>${h(report.reporter.nickname)}</b></a></div>
    <div class="cm-report-target">
      <div class="cm-report-target-head">
        ${avatar(target.author, 'sm', true)}
        <a href="#community/user/${p(target.author?.id || '')}"><b>${h(target.author?.nickname || '未知用户')}</b></a>
        <small>被举报的${typeLabel}</small>
        ${badge(stateLabel, stateTone)}
      </div>
      <blockquote class="cm-quote">${body}</blockquote>
      ${images}${postContext}
    </div>
    ${report.detail ? `<p class="cm-report-detail"><b>补充说明：</b>${h(report.detail)}</p>` : ''}
    ${actions}
  </article>`;
}

async function reportsView(route) {
  if (session.user.role !== 'admin') {
    return {
      caption: '校园社区 · 举报管理',
      html: pageFrame('', `<div class="cm-narrow">${empty('仅学校管理员可以查看举报记录', '如果你发现了不当内容，可以在帖子或评论上点击「举报」。', aBtn('返回社区', '#community', 'secondary'))}</div>`)
    };
  }
  const reports = await api('/community/reports');
  const pending = reports.filter(r => r.state === 'pending').length;
  const list = reports.length ? `<div class="cm-report-list">${reports.map(reportCard).join('')}</div>` : empty('暂无举报记录', '本校成员提交的帖子或评论举报会显示在这里。');
  return {
    caption: '校园社区 · 举报管理',
    html: pageFrame('reports', `<div class="cm-report-page">${title('举报管理', '查看本校成员提交的举报，下架违规内容或驳回不实举报。', badge(pending ? `${pending} 条待处理` : '暂无待处理', pending ? 'amber' : 'mint'))}${list}</div>`),
    mount: () => { const page = root.querySelector('.cm-page'); if (page) bindActions(page, route, {}); }
  };
}

// ------------------------------------------------------------------ 路由入口

export async function communityView(path, route) {
  const rest = path.split('/').slice(1).map(part => { try { return decodeURIComponent(part); } catch { return part; } });
  const head = rest[0] || '';
  if (!head || head === 'feed' || head === 'all') return feedView('all', route);
  if (head === 'help' || head === 'lost') return feedView('all', route, head);
  if (head === 'following') return feedView('following', route);
  if (head === 'notices') return noticesView(route);
  if (head === 'messages') return rest[1] ? chatView(rest[1], route) : messagesView(route);
  if (head === 'post') return rest[1] ? postDetails(rest[1], rest, route) : feedView('all', route);
  if (head === 'user' && rest[1]) {
    if (rest[2] === 'following' || rest[2] === 'followers') return connectionsView(rest[1], rest[2], route);
    return profileView(rest[1], route);
  }
  if (head === 'favorites') return favoritesView(route);
  if (head === 'reports') return reportsView(route);
  return feedView('all', route);
}

async function postDetails(postId, rest, route) {
  const data = await api('/community/posts/' + p(postId));
  let authorProfile;
  try { authorProfile = await api('/community/users/' + p(data.post.author.id)); }
  catch { authorProfile = { ...data.post.author, isSelf: data.post.author.id === uid(), postCount: 0, likeCount: 0, followingCount: 0, followerCount: 0, following: false, followedBy: false, mutual: false }; }
  return buildPostView(data, authorProfile, postId, rest, route);
}
