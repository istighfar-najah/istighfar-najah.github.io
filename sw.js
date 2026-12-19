/* خدمة العمل بدون إنترنت — نسخة التطبيق تتغير مع كل نشر */
const VERSION = "v119";
const APP_CACHE = "najah-app-" + VERSION;
const DATA_CACHE = "najah-data-v2";     /* quran.json — ما يتنزّلش تاني مع كل تحديث */
const AUDIO_CACHE = "najah-audio-v4";   /* صوت السور والآيات اللي المستخدم نزّلها — ما يتمسحش أبدًا */
const AUDIO_CACHE_OLD = "najah-audio-v3";  /* كاش الصوت القديم: بنحافظ عليه كمان */
const PAGES_CACHE = "najah-pages-v1";   /* صفحات المصحف ٦٠٤ — ما تتمسحش مع تحديث الموقع */

const SHELL = [
  "./",
  "./index.html",
  "./manifest.json",
  "./icon-192.png",
  "./icon-512.png",
  "./icon-512-maskable.png",
  "./apple-touch-icon.png",
  "./amiri-400.woff2",
  "./amiri-700.woff2",
  "./reem-kufi-700.woff2",
  "./plex-ar-400.woff2",
  "./plex-ar-600.woff2",
  "./audio/istiaadha-minshawi.mp3",
  "./audio/adhan-mn-full.mp3",
  "./audio/adhan-mn-short.mp3",
  "./audio/adhan-tb-full.mp3",
  "./audio/adhan-tb-short.mp3",
  "./og-1200x630.png"
];
const DATA = [
  "./qpages.json",
  "./quran.json",
  "./tajweed.json",
  "./mushaf-counts.json",
  "./books/nawawi.json",
  "./books/fusul.json"
];

function postAll(msg){
  self.clients.matchAll({includeUncontrolled:true}).then(function(cs){
    cs.forEach(function(c){ c.postMessage(msg); });
  }).catch(function(){});
}

self.addEventListener("install", function(e){
  e.waitUntil((async function(){
    const cache = await caches.open(APP_CACHE);
    const total = SHELL.length + DATA.length;
    let done = 0;
    postAll({type:"najah-progress", done:0, total:total});
    for (const url of SHELL) {
      try { await cache.add(new Request(url, {cache:"reload"})); } catch(err) {}
      done++;
      postAll({type:"najah-progress", done:done, total:total});
    }
    const data = await caches.open(DATA_CACHE);
    for (const url of DATA) {
      try {
        const hit = await data.match(url);
        if (!hit) await data.add(new Request(url, {cache:"reload"}));
      } catch(err) {}
      done++;
      postAll({type:"najah-progress", done:done, total:total});
    }
    /* مابنستعجلش التنشيط: النسخة الجديدة تستنى، والصفحة تعرض شريط «في تحديث جديد»
       وتفعّلها بضغطة أو أول ما التطبيق يتقفل ويتفتح. */
    postAll({type:"najah-ready"});
  })());
});

self.addEventListener("activate", function(e){
  e.waitUntil((async function(){
    const keep = [APP_CACHE, DATA_CACHE, AUDIO_CACHE, AUDIO_CACHE_OLD, PAGES_CACHE];
    const keys = await caches.keys();
    await Promise.all(keys.map(function(k){
      if (keep.indexOf(k) >= 0) return null;
      return caches.delete(k);   /* كاشات النسخ القديمة (najah-v1..v7 وغيرها) */
    }));
    await self.clients.claim();
    postAll({type:"najah-activated", version: VERSION});
  })());
});

self.addEventListener("message", function(e){
  const d = e.data || {};
  if (d.type === "skip-waiting") { self.skipWaiting(); }
});

self.addEventListener("fetch", function(e){
  const req = e.request;
  if (req.method !== "GET") return;
  const url = new URL(req.url);
  if (url.origin !== location.origin) return;

  /* بيانات القرآن: كاش منفصل، ما بيتنزّلش مع كل تحديث */
  /* ملفات البيانات: من الشبكة الأول، والكاش احتياطي — عشان أي نشر جديد يوصل
     ومايفضلش المستخدم على ملف قديم (ده اللي كان بيكسر فحص السلامة) */
  const DATA_FILES = ["/quran.json", "/tajweed.json", "/mushaf-counts.json", "/books/nawawi.json", "/books/fusul.json"];
  if (DATA_FILES.indexOf(url.pathname) >= 0) {
    e.respondWith(caches.open(DATA_CACHE).then(function(c){
      return fetch(new Request(req.url, {cache:"no-store"})).then(function(res){
        if (res && res.ok) { try{ c.put(req, res.clone()); }catch(err){} }
        return res;
      }).catch(function(){
        return c.match(req).then(function(hit){ return hit || new Response("", {status:504}); });
      });
    }));
    return;
  }

  /* صوت الآيات: كاش najah-audio بس (مايتخزنش مرتين) */
  if (url.pathname.indexOf("/audio/") >= 0) {
    e.respondWith(caches.open(AUDIO_CACHE).then(function(c){
      return c.match(req).then(function(hit){
        if (hit) return hit;
        return caches.open(AUDIO_CACHE_OLD).then(function(o){
          return o.match(req).then(function(old){ return old || fetch(req); });
        });
      });
    }));
    return;
  }

  if (req.mode === "navigate") {
    e.respondWith(
      fetch(req, {cache:"reload"}).then(function(res){
        const copy = res.clone();
        caches.open(APP_CACHE).then(function(c){ c.put(req, copy); }).catch(function(){});
        return res;
      }).catch(function(){
        return caches.match("./index.html").then(function(r){ return r || caches.match("./"); });
      })
    );
    return;
  }

  e.respondWith(
    caches.match(req).then(function(hit){
      if (hit) return hit;
      return fetch(req).then(function(res){
        if (res && res.ok) {                      /* 404/خطأ ما يتخزنش ويفضل عالق */
          const copy = res.clone();
          caches.open(APP_CACHE).then(function(c){ c.put(req, copy); }).catch(function(){});
        }
        return res;
      }).catch(function(){ return hit; });
    })
  );
});
