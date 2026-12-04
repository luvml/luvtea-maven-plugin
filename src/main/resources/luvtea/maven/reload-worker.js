;(function () {
  var url = "http://localhost:@PORT@/luvtea-dev/wait?since=";
  function sleep(ms) { return new Promise(function (r) { setTimeout(r, ms); }); }
  chrome.storage.session.get("luvteaDevTabs").then(function (o) {
    (o.luvteaDevTabs || []).forEach(function (id) { chrome.tabs.reload(id).catch(function () {}); });
    return chrome.storage.session.remove("luvteaDevTabs");
  }).catch(function () {});
  (async function () {
    var since = -1, alive = false;
    for (;;) {
      try {
        if (alive) chrome.runtime.getPlatformInfo();
        var parts = (await (await fetch(url + since)).text()).split("|");
        alive = true;
        var first = since < 0;
        since = +parts[0];
        if (first || !parts[2]) continue;
        if (parts[1] === "1") {
          var tabs = await chrome.tabs.query({ active: true, lastFocusedWindow: true });
          await chrome.storage.session.set({ luvteaDevTabs: tabs.map(function (t) { return t.id; }) });
          chrome.runtime.reload();
          return;
        }
        chrome.runtime.sendMessage({ luvteaDev: parts[2].split(",") }).catch(function () {});
      } catch (e) {
        alive = false;
        await sleep(3000);
      }
    }
  })();
})();
