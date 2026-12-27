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
      'html.rp #movie_player>.ytp-caption-window-container{display:block!important;z-index:2!important;pointer-events:none!important}';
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
    tall: function () { var v = document.querySelector('#movie_player video'); return !!v && v.videoHeight > v.videoWidth; }
  };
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
    if (!v.controls) v.controls = true;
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
