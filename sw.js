const CACHE = "najah-v7";
const ASSETS = [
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
  "./quran.json"
];

function postAll(msg){
  self.clients.matchAll({includeUncontrolled:true}).then(function(cs){
    cs.forEach(function(c){ c.postMessage(msg); });
  }).catch(function(){});
}

self.addEventListener("install", function(e){
  e.waitUntil((async function(){
    const cache = await caches.open(CACHE);
    const total = ASSETS.length;
    let done = 0;
    postAll({type:"najah-progress", done:0, total:total});
    for (const url of ASSETS) {
      try { await cache.add(new Request(url, {cache:"reload"})); } catch(err) {}
      done++;
      postAll({type:"najah-progress", done:done, total:total});
    }
    await self.skipWaiting();
    postAll({type:"najah-ready"});
  })());
});

self.addEventListener("activate", function(e){
  e.waitUntil(
    caches.keys().then(function(keys){
      return Promise.all(keys.filter(function(k){ return k !== CACHE; }).map(function(k){ return caches.delete(k); }));
    }).then(function(){ return self.clients.claim(); })
  );
});

self.addEventListener("fetch", function(e){
  const req = e.request;
  if (req.method !== "GET") return;
  const url = new URL(req.url);
  if (url.origin !== location.origin) return;

  if (req.mode === "navigate") {
    e.respondWith(
      fetch(req).then(function(res){
        const copy = res.clone();
        caches.open(CACHE).then(function(c){ c.put(req, copy); }).catch(function(){});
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
        const copy = res.clone();
        caches.open(CACHE).then(function(c){ c.put(req, copy); }).catch(function(){});
        return res;
      }).catch(function(){ return hit; });
    })
  );
});
