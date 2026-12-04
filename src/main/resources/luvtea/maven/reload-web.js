;(function () {
  var since = -1;
  (async function () {
    for (;;) {
      try {
        var version = +(await (await fetch("http://localhost:@PORT@/luvtea-dev/wait?since=" + since)).text()).split("|")[0];
        if (since >= 0 && version !== since) { location.reload(); return; }
        since = version;
      } catch (e) {
        await new Promise(function (r) { setTimeout(r, 3000); });
      }
    }
  })();
})();
