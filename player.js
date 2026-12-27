(function () {
  if (window.__randomPlayer) return;
  window.__randomPlayer = true;
  // 1. 영상 정보에서 광고 항목을 지운다.
  var KEYS = ['adPlacements', 'playerAds', 'adSlots', 'adBreakHeartbeatParams'];
  function clean(o) {
    if (!o || typeof o !== 'object') return o;
    if (Array.isArray(o)) { o.forEach(clean); return o; }
    KEYS.forEach(function (k) { if (k in o) delete o[k]; });
    if (o.playerResponse) clean(o.playerResponse);
    return o;
  }
  var parse = JSON.parse;
  JSON.parse = function () { return clean(parse.apply(this, arguments)); };
  var json = Response.prototype.json;
  Response.prototype.json = function () { return json.apply(this, arguments).then(clean); };
  var first;
  Object.defineProperty(window, 'ytInitialPlayerResponse', {
    configurable: true, get: function () { return first; }, set: function (v) { first = clean(v); }
  });
  // 2. 화면에는 영상만 남긴다.
  function style() {
    if (document.getElementById('rp-style') || !document.documentElement) return;
    var s = document.createElement('style');
    s.id = 'rp-style';
    s.textContent = 'html.rp,html.rp body{background:#000!important;overflow:hidden!important}' +
      'html.rp .rp-hide{display:none!important}' +
      'html.rp .rp-up{transform:none!important;filter:none!important;contain:none!important}' +
      'html.rp #movie_player{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;z-index:2147483647!important}' +
      'html.rp #movie_player video{position:absolute!important;inset:0!important;width:100%!important;height:100%!important;object-fit:contain!important;opacity:1!important;visibility:visible!important;transform:none!important}' +
      // 모바일 유튜브는 영상 상자 높이가 0이라 소리만 나온다. 상자를 화면 크기로 키우고, 덮는 것은 숨긴다.
      'html.rp #movie_player>*{display:none!important}' +
      'html.rp #movie_player>.html5-video-container{display:block!important;position:absolute!important;inset:0!important;width:100%!important;height:100%!important;z-index:1!important}' +
      // 자막: 상자 위치는 captions()가 정하고, 안에서는 가운데에 둔다.
      'html.rp #movie_player>.ytp-caption-window-container{display:block!important;position:absolute!important;z-index:2!important;pointer-events:none!important}' +
      'html.rp .caption-window{left:4%!important;right:4%!important;width:auto!important;margin:0!important;transform:none!important;text-align:center!important}' +
      'html.rp .rp-over .caption-window{top:auto!important;bottom:0!important}' +
      'html.rp .rp-below .caption-window{top:0!important;bottom:auto!important}' +
      // 앱 안에서는 버튼을 맨 아래 한 줄로만 둔다.
      'html.rp-app:not(.rp-wide) #movie_player{height:calc(100vh - 68px)!important}' +
      '#rp-ui{position:fixed;inset:0;z-index:2147483647;font:14px/1 sans-serif;color:#fff;-webkit-user-select:none;user-select:none;-webkit-tap-highlight-color:transparent;touch-action:none}' +
      '#rp-bar{position:absolute;left:0;right:0;bottom:0;height:68px;padding:0 8px;box-sizing:border-box;background:#000}' +
      '.rp-wide #rp-bar{padding:0 32px;background:linear-gradient(transparent,rgba(0,0,0,.75));transition:opacity .2s}' +
      '.rp-wide .rp-away #rp-bar{opacity:0;pointer-events:none}' +
      '#rp-seek{height:24px;margin:0 8px;position:relative}' +
      '#rp-seek i{position:absolute;left:0;top:11px;height:3px;border-radius:2px;background:#fff}' +
      '#rp-seek i:first-child{width:100%;background:#555}' +
      '#rp-seek b{position:absolute;top:6px;width:13px;height:13px;margin-left:-6px;border-radius:50%;background:#fff}' +
      '#rp-row{display:flex;align-items:center;height:44px}' +
      '#rp-row>div{height:44px;min-width:44px;display:flex;align-items:center;justify-content:center;white-space:nowrap}' +
      '#rp-row svg{width:24px;height:24px;fill:#fff}' +
      '#rp-row #rp-time{flex:1;justify-content:flex-start;padding-left:4px;font-variant-numeric:tabular-nums}' +
      '#rp-row #rp-q{padding:0 8px}' +
      '#rp-menu{position:absolute;right:56px;bottom:52px;background:#222;border-radius:8px;padding:4px 0;max-height:calc(100vh - 64px);overflow:auto;touch-action:pan-y}' +
      '#rp-menu div{padding:12px 20px;white-space:nowrap}';
    document.documentElement.appendChild(s);
  }
  // 앱의 버튼이 부르는 것: 화질 바꾸기, 세로 영상인지 알려 주기
  var ORDER = ['hd1080', 'hd720', 'large', 'medium', 'small', 'tiny'];
  var want = window.__rpQuality || 'auto', applied = want === 'auto';
  function setQuality(p) {
    if (!p.setPlaybackQualityRange || !p.getAvailableQualityLevels) return;
    var have = p.getAvailableQualityLevels(), q = want;
    if (!have || !have.length) return;
    // 고른 화질이 없는 영상이면 그보다 낮은 것 중 가장 좋은 것을 쓴다.
    if (q !== 'auto') for (var i = ORDER.indexOf(q); i >= 0 && i < ORDER.length; i++) if (have.indexOf(ORDER[i]) >= 0) { q = ORDER[i]; break; }
    p.setPlaybackQualityRange(q, q);
    applied = true;
  }
  window.rp = {
    quality: function (q) { want = q; applied = false; },
    wide: function (on) { wide = on; document.documentElement.classList.toggle('rp-wide', on); draw(ui && ui.full, on ? SMALL : WIDE); wake(); },
    upgrade: function () { canUpgrade = true; if (ui) ui.up.style.display = ''; },
    idle: function () { if (ui) ui.next.style.opacity = 1; },
    tall: function () { var v = document.querySelector('#movie_player video'); return !!v && v.videoHeight > v.videoWidth; }
  };
  // 앱이 있으면 재생, 시간, 화질, 전체 화면, 다음 영상을 한 줄로 그린다.
  var app = window.rpApp, ui = null, wide = !!window.__rpWide, canUpgrade = !!window.__rpUpgrade, awakeUntil = 0, dragging = false;
  var PLAY = 'M8 5v14l11-7z', PAUSE = 'M6 5h4v14H6zM14 5h4v14h-4z', NEXT = 'M6 18l8.5-6L6 6zM16 6h2v12h-2z',
    WIDE = 'M7 14H5v5h5v-2H7zM5 10h2V7h3V5H5zM17 17h-3v2h5v-5h-2zM14 5v2h3v3h2V5z',
    SMALL = 'M5 16h3v3h2v-5H5zM8 8H5v2h5V5H8zM14 19h2v-3h3v-2h-5zM16 8V5h-2v5h5V8z';
  var NAME = { highres: '4320p', hd2160: '2160p', hd1440: '1440p', hd1080: '1080p', hd720: '720p', large: '480p', medium: '360p', small: '240p', tiny: '144p' };
  function player() { return document.getElementById('movie_player'); }
  function video() { return document.querySelector('#movie_player video'); }
  function draw(box, d) {
    if (!box || box.__d === d) return;
    box.__d = d;
    var NS = 'http://www.w3.org/2000/svg', g = document.createElementNS(NS, 'svg'), h = document.createElementNS(NS, 'path');
    g.setAttribute('viewBox', '0 0 24 24'); h.setAttribute('d', d); g.appendChild(h);
    box.textContent = ''; box.appendChild(g);
  }
  function add(parent, tag, id, name, click) {
    var e = document.createElement(tag);
    if (id) e.id = id;
    if (name) { e.setAttribute('role', 'button'); e.setAttribute('aria-label', name); }
    if (click) e.addEventListener('click', click);
    parent.appendChild(e);
    return e;
  }
  function wake() { awakeUntil = Date.now() + 3000; if (ui) ui.box.classList.remove('rp-away'); }
  function toggle() {
    var p = player(), v = video();
    if (!v) return;
    if (v.paused) { if (p.playVideo) p.playVideo(); else v.play(); } else { if (p.pauseVideo) p.pauseVideo(); else v.pause(); }
  }
  function now() {
    var p = player(), v = video(), q = p && p.getPlaybackQuality && p.getPlaybackQuality();
    if (NAME[q]) return NAME[q];
    var n = v ? Math.min(v.videoWidth, v.videoHeight) : 0;
    return n ? n + 'p' : '';
  }
  function menu() {
    if (ui.menu) { ui.menu.remove(); ui.menu = null; return; }
    var p = player(), have = (p && p.getAvailableQualityLevels && p.getAvailableQualityLevels()) || [];
    ui.menu = add(ui.box, 'div', 'rp-menu');
    ['auto'].concat(ORDER.filter(function (q) { return !have.length || have.indexOf(q) >= 0; })).forEach(function (q) {
      add(ui.menu, 'div', '', q, function () { window.rp.quality(q); app.quality(q); menu(); }).textContent = (q === want ? '✓ ' : '') + (NAME[q] || '자동');
    });
  }
  function clock(t) {
    t = Math.floor(t);
    var h = Math.floor(t / 3600), m = Math.floor(t / 60) % 60, s = t % 60;
    return (h ? h + ':' + (m < 10 ? '0' : '') : '') + m + ':' + (s < 10 ? '0' : '') + s;
  }
  function build() {
    var box = add(document.documentElement, 'div', 'rp-ui');
    ui = { box: box, menu: null };
    // 유튜브가 같은 터치를 또 처리하지 않게 여기서 끝낸다.
    ['click', 'touchstart', 'touchend', 'pointerdown', 'pointerup', 'mousedown', 'mouseup'].forEach(function (n) { box.addEventListener(n, function (e) { e.stopPropagation(); }); });
    box.addEventListener('click', function (e) {
      var away = box.classList.contains('rp-away');
      wake();
      if (e.target !== box) return;
      if (ui.menu) menu(); else if (!away) toggle();
    });
    var bar = add(box, 'div', 'rp-bar'), seek = add(bar, 'div', 'rp-seek'), row = add(bar, 'div', 'rp-row');
    add(seek, 'i'); ui.done = add(seek, 'i'); ui.dot = add(seek, 'b'); ui.seek = seek;
    function to(e, end) {
      var r = seek.getBoundingClientRect(), v = video(), p = player();
      if (!v || !isFinite(v.duration)) return;
      var f = Math.max(0, Math.min(1, (e.clientX - r.left) / r.width));
      show(f * v.duration, v.duration);
      if (end) { if (p.seekTo) p.seekTo(f * v.duration, true); else v.currentTime = f * v.duration; }
    }
    seek.addEventListener('pointerdown', function (e) { dragging = true; seek.setPointerCapture(e.pointerId); wake(); to(e); });
    seek.addEventListener('pointermove', function (e) { if (dragging) { wake(); to(e); } });
    seek.addEventListener('pointerup', function (e) { if (dragging) { dragging = false; to(e, true); } });
    seek.addEventListener('pointercancel', function () { dragging = false; });
    ui.play = add(row, 'div', '', '재생/일시정지', toggle);
    ui.time = add(row, 'div', 'rp-time');
    ui.up = add(row, 'div', '', '앱 업데이트', function () { app.upgrade(); });
    ui.up.textContent = '업데이트'; ui.up.style.display = canUpgrade ? '' : 'none';
    ui.q = add(row, 'div', 'rp-q', '화질', menu);
    ui.full = add(row, 'div', '', '전체 화면', function () { app.wide(!wide); });
    ui.next = add(row, 'div', '', '다른 영상', function () { ui.next.style.opacity = .35; app.next(); });
    draw(ui.next, NEXT);
    document.documentElement.classList.add('rp-app');
    window.rp.wide(wide);
    app.ready();
  }
  function show(t, d) {
    var f = d > 0 && isFinite(d) ? t / d * 100 : 0;
    ui.done.style.width = f + '%'; ui.dot.style.left = f + '%';
    ui.time.textContent = isFinite(d) ? clock(t) + ' / ' + clock(d || 0) : '생방송';
  }
  function refresh(v) {
    if (!ui) build();
    draw(ui.play, v.paused ? PLAY : PAUSE);
    if (!dragging) show(v.currentTime, v.duration);
    ui.seek.style.visibility = isFinite(v.duration) ? '' : 'hidden';
    ui.q.textContent = ((want === 'auto' ? '자동 ' : '') + now()).trim();
    ui.box.classList.toggle('rp-away', wide && !v.paused && !ui.menu && !dragging && Date.now() > awakeUntil);
  }
  // 자막은 영상 바로 아래에 두고, 아래에 자리가 없으면 영상 안쪽 아래에 둔다.
  function captions(p, v) {
    var c = p.querySelector('.ytp-caption-window-container');
    if (!c || !v.videoWidth) return;
    var W = p.clientWidth, H = p.clientHeight, k = Math.min(W / v.videoWidth, H / v.videoHeight);
    var w = v.videoWidth * k, h = v.videoHeight * k, top = (H - h) / 2, room = top - (app ? 0 : 110), below = room >= 84;
    var lift = !below && wide && ui && !ui.box.classList.contains('rp-away') ? Math.max(0, 68 - top) : 0;
    function set(n, x) { c.style.setProperty(n, Math.round(x) + 'px', 'important'); }
    set('left', below ? 0 : (W - w) / 2); set('width', below ? W : w);
    set('top', below ? top + h + 10 : top); set('height', below ? room - 10 : h - 12 - lift);
    c.classList.toggle('rp-below', below); c.classList.toggle('rp-over', !below);
  }
  var started = false, asked = 0;
  function tick() {
    var p = document.getElementById('movie_player');
    var v = p && p.querySelector('video');
    if (!v) return;
    style();
    document.documentElement.classList.add('rp');
    for (var e = p; e && e !== document.body; e = e.parentElement) {
      e.classList.remove('rp-hide');
      if (e !== p) e.classList.add('rp-up');
      var sib = e.parentElement ? e.parentElement.children : [];
      for (var i = 0; i < sib.length; i++) if (sib[i] !== e) sib[i].classList.add('rp-hide');
    }
    if (v.controls !== !app) v.controls = !app;
    if (app) refresh(v);
    captions(p, v);
    // 3. 그래도 광고가 나오면 건너뛰기를 누르거나 끝으로 넘긴다.
    if (p.classList.contains('ad-showing')) {
      var b = p.querySelector('.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button');
      if (b) b.click();
      v.muted = true; v.__ad = true;
      if (isFinite(v.duration) && v.duration > 0) v.currentTime = v.duration;
      return;
    }
    if (v.__ad) { v.__ad = false; v.muted = false; }
    if (started && !applied) setQuality(p);
    if (!started) {
      if (p.unMute) p.unMute();
      v.muted = false;
      // 실제로 화면이 흐르기 시작할 때까지 1.5초마다 재생을 다시 시킨다.
      if (!v.paused && v.readyState > 2 && v.currentTime > 0) started = true;
      else if (Date.now() - asked > 1500) {
        asked = Date.now();
        if (p.playVideo) p.playVideo();
        else { var r = v.play(); if (r && r.catch) r.catch(function () {}); }
      }
    }
  }
  setInterval(tick, 300);
})();
