;(function () {
  var own = ["@SELF@", location.pathname.replace(/^\//, "")];
  chrome.runtime.onMessage.addListener(function (m) {
    if (m && m.luvteaDev && m.luvteaDev.some(function (p) { return own.indexOf(p) >= 0 || /\.css$/.test(p); })) location.reload();
  });
})();
