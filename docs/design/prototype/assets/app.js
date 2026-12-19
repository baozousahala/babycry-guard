/* 宝宝哭声 App · 设计原型共享脚本
   图标（24×24 圆角线形，stroke=currentColor）+ 主题切换 + 轻交互 */
(function () {
  "use strict";

  /* —— 图标库 —— */
  var ICONS = {
    home: '<path d="M4 10.5 12 4l8 6.5V20a1 1 0 0 1-1 1h-5v-6h-4v6H5a1 1 0 0 1-1-1z"/>',
    timeline: '<path d="M4 5h16M4 12h10M4 19h16"/><circle cx="17" cy="12" r="2.4"/>',
    review: '<rect x="3.5" y="5" width="17" height="14" rx="3"/><path d="M3.5 10h17M8 3v4M16 3v4"/>',
    settings: '<circle cx="12" cy="12" r="3.2"/><path d="M12 3v2.2M12 18.8V21M3 12h2.2M18.8 12H21M5.6 5.6l1.6 1.6M16.8 16.8l1.6 1.6M18.4 5.6l-1.6 1.6M7.2 16.8l-1.6 1.6"/>',
    mic: '<rect x="9" y="3" width="6" height="11" rx="3"/><path d="M5 11a7 7 0 0 0 14 0M12 18v3"/>',
    micOff: '<path d="M9 9v5a3 3 0 0 0 5.7 1.3M15 11V6a3 3 0 0 0-5.6-1.7M5 11a7 7 0 0 0 11.6 5.3M3 3l18 18M12 18v3"/>',
    bell: '<path d="M6 9a6 6 0 0 1 12 0c0 4 1.5 5.5 2 6H4c.5-.5 2-2 2-6z"/><path d="M10 19a2 2 0 0 0 4 0"/>',
    check: '<path d="M5 12.5 10 17.5 19 6.5"/>',
    close: '<path d="M6 6l12 12M18 6 6 18"/>',
    chevR: '<path d="M9 5l7 7-7 7"/>',
    chevL: '<path d="M15 5l-7 7 7 7"/>',
    back: '<path d="M15 5l-7 7 7 7"/>',
    plus: '<path d="M12 5v14M5 12h14"/>',
    moon: '<path d="M20 13.5A8 8 0 0 1 10.5 4a8 8 0 1 0 9.5 9.5z"/>',
    sun: '<circle cx="12" cy="12" r="4"/><path d="M12 3v2M12 19v2M3 12h2M19 12h2M5.6 5.6l1.4 1.4M17 17l1.4 1.4M18.4 5.6 17 7M7 17l-1.4 1.4"/>',
    lock: '<rect x="5" y="10" width="14" height="10" rx="2.5"/><path d="M8 10V7a4 4 0 0 1 8 0v3"/>',
    trash: '<path d="M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13"/>',
    download: '<path d="M12 4v11M7 11l5 5 5-5M5 20h14"/>',
    info: '<circle cx="12" cy="12" r="9"/><path d="M12 11v5M12 8v.1"/>',
    help: '<circle cx="12" cy="12" r="9"/><path d="M9.5 9.5a2.5 2.5 0 0 1 4.6 1.4c0 1.8-2.3 2-2.3 3.1M12 17.5v.1"/>',
    baby: '<circle cx="12" cy="12" r="8.5"/><path d="M9 10h.01M15 10h.01M9.5 14a3 3 0 0 0 5 0"/><path d="M4.5 8.5c-.8.6-1 1.8-.3 2.6M19.5 8.5c.8.6 1 1.8.3 2.6"/>',
    heart: '<path d="M12 20s-7-4.6-9.2-9A5 5 0 0 1 12 6a5 5 0 0 1 9.2 5c-2.2 4.4-9.2 9-9.2 9z"/>',
    warn: '<path d="M12 3.5 2.8 20h18.4z"/><path d="M12 9v5M12 17v.1"/>',
    bolt: '<path d="M13 3 5 14h5l-1 7 8-11h-5z"/>',
    eye: '<path d="M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z"/><circle cx="12" cy="12" r="3"/>',
    tune: '<path d="M4 7h9M17 7h3M4 17h3M11 17h9M13 4v6M7 14v6"/>',
    calendar: '<rect x="4" y="5" width="16" height="16" rx="3"/><path d="M4 10h16M8 3v4M16 3v4"/>',
    edit: '<path d="M4 20h4L20 8l-4-4L4 16zM13 7l4 4"/>',
    shield: '<path d="M12 3l8 3v6c0 5-3.4 8-8 9-4.6-1-8-4-8-9V6z"/>',
    wifiOff: '<path d="M3 3l18 18M8.5 8.5A9.5 9.5 0 0 1 12 8c3 0 5.6 1.3 7.4 3.3M5 12.5A9 9 0 0 1 9 11M12 15.5a3 3 0 0 1 3-3M19 15.5a6 6 0 0 0-1.5-1.2"/>',
    chart: '<path d="M4 20V4M4 20h16M8 16v-5M12 16V8M16 16v-3"/>',
    clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3.5 2"/>',
    speaker: '<path d="M4 10v4h4l5 4V6L8 10z"/><path d="M16 9a4 4 0 0 1 0 6M18.5 6.5a7.5 7.5 0 0 1 0 11"/>',
    moon2: '<path d="M20 13.5A8 8 0 0 1 10.5 4a8 8 0 1 0 9.5 9.5z"/>',
    cloudOff: '<path d="M3 3l18 18M7 18H6a4 4 0 0 1-.6-8A6 6 0 0 1 17 7.5M18.5 18H18"/>',
    dots: '<circle cx="12" cy="5" r="1.6"/><circle cx="12" cy="12" r="1.6"/><circle cx="12" cy="19" r="1.6"/>',
    battery: '<rect x="3" y="7" width="15" height="10" rx="2.5"/><path d="M21 10v4"/>',
    signal: '<path d="M4 18v-2M9 18v-6M14 18v-9M19 18v-3"/>',
    wifi: '<path d="M3 9a13 13 0 0 1 18 0M6 12.5a9 9 0 0 1 12 0M9 16a4.5 4.5 0 0 1 6 0"/><circle cx="12" cy="19" r="1.4"/>',
    listCheck: '<rect x="4" y="4" width="16" height="16" rx="3"/><path d="M8.5 12l2.2 2.2 4.3-4.6M8.5 8.5h.01"/>'
  };

  function svgEl(name, cls) {
    var s = document.createElementNS("http://www.w3.org/2000/svg", "svg");
    s.setAttribute("viewBox", "0 0 24 24");
    s.setAttribute("fill", "none");
    s.setAttribute("stroke", "currentColor");
    s.setAttribute("stroke-width", "1.8");
    s.setAttribute("stroke-linecap", "round");
    s.setAttribute("stroke-linejoin", "round");
    if (cls) s.setAttribute("class", cls);
    s.innerHTML = ICONS[name] || "";
    return s;
  }

  /* —— 注入 <i data-icon="..."> —— */
  function injectIcons(root) {
    (root || document).querySelectorAll("[data-icon]").forEach(function (el) {
      var name = el.getAttribute("data-icon");
      if (ICONS[name]) el.appendChild(svgEl(name));
    });
  }

  /* —— 主题切换 —— */
  function currentTheme() {
    return document.documentElement.getAttribute("data-theme") === "dark" ? "dark" : "light";
  }
  function toggleTheme() {
    var next = currentTheme() === "dark" ? "light" : "dark";
    document.documentElement.setAttribute("data-theme", next);
    localStorage.setItem("babycry-theme", next);
    var t = document.getElementById("themeToggle");
    if (t) { t.innerHTML = ""; t.appendChild(svgEl(next === "dark" ? "sun" : "moon")); }
  }

  /* —— 交互绑定 —— */
  function bind(root) {
    (root || document).querySelectorAll("[data-toggle='chip']").forEach(function (c) {
      c.addEventListener("click", function () { c.classList.toggle("on"); });
    });
    (root || document).querySelectorAll("[data-toggle='check']").forEach(function (c) {
      c.addEventListener("click", function () { c.classList.toggle("on"); });
    });
    (root || document).querySelectorAll("[data-toggle='seg']").forEach(function (g) {
      g.querySelectorAll(".seg-item").forEach(function (it) {
        it.addEventListener("click", function () {
          g.querySelectorAll(".seg-item").forEach(function (x) { x.classList.remove("on"); });
          it.classList.add("on");
        });
      });
    });
  }

  /* —— 初始化 —— */
  document.addEventListener("DOMContentLoaded", function () {
    injectIcons(document);
    bind(document);

    // 恢复主题
    var saved = localStorage.getItem("babycry-theme");
    if (!saved) saved = document.documentElement.getAttribute("data-theme") || "dark";
    document.documentElement.setAttribute("data-theme", saved);

    // 浮动主题按钮
    var t = document.createElement("button");
    t.className = "theme-toggle";
    t.id = "themeToggle";
    t.setAttribute("aria-label", "切换亮暗主题");
    t.title = "切换亮暗主题（夜间 / 白天）";
    t.appendChild(svgEl(saved === "dark" ? "sun" : "moon"));
    t.addEventListener("click", toggleTheme);
    document.body.appendChild(t);
  });
})();
