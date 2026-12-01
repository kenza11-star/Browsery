// Asisten AI Browsery: jembatan antara halaman dan aplikasi. Skrip ini PASIF: tidak mengirim apa pun sampai aplikasi
// meminta (observe/click/type/scroll) atas perintah pengguna. Tidak ada koneksi jaringan dari skrip ini; pesan hanya
// lewat port native ke aplikasi Browsery di perangkat. Kolom kata sandi dan kartu pembayaran tidak pernah dibaca/diisi.
// Saat bekerja, skrip menampilkan kursor animasi + sorotan elemen + keterangan, agar terlihat apa yang diklik/diisi.
(function () {
  "use strict";
  if (window.top !== window) return;

  var port = null;
  var tries = 0;
  var els = [];

  var SEL = 'a[href],button,input,select,textarea,summary,[role=button],[role=link],[role=tab],[role=menuitem],' +
    '[role=checkbox],[role=switch],[onclick],[contenteditable=""],[contenteditable="true"]';

  function sleep(ms) { return new Promise(function (r) { setTimeout(r, ms); }); }
  function clamp(v, a, b) { return Math.max(a, Math.min(b, v)); }

  // ---------- Lapisan visual (shadow DOM tertutup, tidak menangkap sentuhan) ----------
  var host = null, cur = null, ring = null, tip = null, tipText = null, hideT = null, cx = -1, cy = -1;

  var CSS =
    ".cur{position:fixed;left:0;top:0;width:30px;height:30px;opacity:0;will-change:transform;" +
    "transition:transform .36s cubic-bezier(.2,.9,.25,1),opacity .25s;filter:drop-shadow(0 3px 7px rgba(0,0,0,.5))}" +
    ".cur svg{display:block;transform-origin:3px 2px}" +
    ".cur.press svg{animation:pr .18s ease-out}" +
    "@keyframes pr{50%{transform:scale(.78)}}" +
    ".chip{position:absolute;left:17px;top:21px;font:700 10px/1 system-ui,sans-serif;color:#07070a;padding:3px 7px;" +
    "border-radius:99px;background:linear-gradient(135deg,#7cd4ff,#b69bff);white-space:nowrap}" +
    ".ring{position:fixed;border-radius:10px;border:2px solid #7cd4ff;opacity:0;" +
    "box-shadow:0 0 0 4px rgba(124,212,255,.22),0 0 22px rgba(124,212,255,.65);" +
    "transition:left .28s,top .28s,width .28s,height .28s,opacity .2s}" +
    ".rp{position:fixed;width:10px;height:10px;margin:-5px 0 0 -5px;border-radius:50%;border:2px solid #7cd4ff;" +
    "background:rgba(124,212,255,.25);animation:rp .55s ease-out forwards}" +
    "@keyframes rp{to{transform:scale(5);opacity:0}}" +
    ".tip{position:fixed;left:50%;bottom:20px;transform:translate(-50%,12px);max-width:88vw;opacity:0;" +
    "transition:opacity .2s,transform .2s;background:rgba(10,10,16,.9);color:#eaf7ff;border:1px solid rgba(124,212,255,.5);" +
    "border-radius:14px;padding:8px 13px;font:600 13px/1.25 ui-monospace,monospace;box-shadow:0 6px 24px rgba(0,0,0,.45);" +
    "white-space:nowrap;overflow:hidden;text-overflow:ellipsis}" +
    ".tip.on{opacity:1;transform:translate(-50%,0)}" +
    ".caret{display:inline-block;width:2px;height:1em;margin-left:2px;vertical-align:-2px;background:#7cd4ff;animation:bl .7s steps(1) infinite}" +
    "@keyframes bl{50%{opacity:0}}";

  function ui() {
    if (host && host.isConnected) return;
    host = document.createElement("div");
    host.style.cssText = "all:initial;position:fixed;left:0;top:0;width:0;height:0;z-index:2147483647;pointer-events:none;";
    var root = host.attachShadow({ mode: "closed" });
    var st = document.createElement("style");
    st.textContent = CSS;
    root.appendChild(st);
    ring = document.createElement("div");
    ring.className = "ring";
    cur = document.createElement("div");
    cur.className = "cur";
    cur.innerHTML = '<svg width="30" height="30" viewBox="0 0 30 30"><path d="M3 2 L3 22 L8.4 17.2 L12 25 L15.4 23.5 L11.8 15.8 L19 15.6 Z" ' +
      'fill="#fff" stroke="#0b0b10" stroke-width="1.7" stroke-linejoin="round"/></svg><div class="chip">AI</div>';
    tip = document.createElement("div");
    tip.className = "tip";
    tipText = document.createElement("span");
    tip.appendChild(tipText);
    root.appendChild(ring);
    root.appendChild(cur);
    root.appendChild(tip);
    host.__root = root;
    document.documentElement.appendChild(host);
  }

  function showTip(text, caret) {
    ui();
    tipText.textContent = text;
    var old = tip.querySelector(".caret");
    if (old) old.remove();
    if (caret) {
      var c = document.createElement("span");
      c.className = "caret";
      tip.appendChild(c);
    }
    tip.classList.add("on");
    clearTimeout(hideT);
  }

  function highlight(r) {
    ring.style.left = r.left - 4 + "px";
    ring.style.top = r.top - 4 + "px";
    ring.style.width = r.width + 8 + "px";
    ring.style.height = r.height + 8 + "px";
    ring.style.opacity = "1";
  }

  async function moveTo(x, y) {
    ui();
    if (cx < 0) {
      cur.style.transition = "none";
      cur.style.transform = "translate(" + Math.round(window.innerWidth * 0.82) + "px," + Math.round(window.innerHeight * 0.88) + "px)";
      void cur.offsetWidth;
      cur.style.transition = "";
    }
    cur.style.opacity = "1";
    cur.style.transform = "translate(" + Math.round(x) + "px," + Math.round(y) + "px)";
    cx = x;
    cy = y;
    await sleep(380);
  }

  function press(x, y) {
    cur.classList.remove("press");
    void cur.offsetWidth;
    cur.classList.add("press");
    var d = document.createElement("div");
    d.className = "rp";
    d.style.left = x + "px";
    d.style.top = y + "px";
    host.__root.appendChild(d);
    setTimeout(function () { d.remove(); }, 650);
  }

  function hideLater() {
    clearTimeout(hideT);
    hideT = setTimeout(function () {
      if (!host) return;
      cur.style.opacity = "0";
      ring.style.opacity = "0";
      tip.classList.remove("on");
      cx = -1;
    }, 2200);
  }

  // ---------- Koneksi ke aplikasi ----------
  function connect() {
    if (port || document.visibilityState === "hidden") return;
    try {
      port = browser.runtime.connectNative("browser");
      port.onMessage.addListener(onMsg);
      port.onDisconnect.addListener(function () {
        port = null;
        schedule();
      });
    } catch (e) {
      port = null;
      schedule();
    }
  }

  function schedule() {
    tries++;
    if (tries > 120) return;
    setTimeout(connect, Math.min(1000 * tries, 5000));
  }

  document.addEventListener("visibilitychange", function () {
    if (document.visibilityState === "visible" && !port) {
      tries = 0;
      connect();
    }
  });

  // ---------- Observasi ----------
  function isVisible(el, r) {
    if (r.width < 4 || r.height < 4) return false;
    var cs = window.getComputedStyle(el);
    return cs.visibility !== "hidden" && cs.display !== "none" && cs.opacity !== "0";
  }

  function labelOf(el) {
    var t = el.getAttribute("aria-label") || "";
    if (!t && el.labels && el.labels.length) t = el.labels[0].innerText || "";
    if (!t) t = el.innerText || el.textContent || "";
    if (!t) t = el.getAttribute("placeholder") || el.getAttribute("alt") || el.getAttribute("title") || el.getAttribute("name") || "";
    if (!t && el.tagName === "INPUT" && (el.type === "submit" || el.type === "button")) t = el.value || "";
    return t.replace(/\s+/g, " ").trim().slice(0, 80);
  }

  function observe() {
    els = [];
    var vh = window.innerHeight, vw = window.innerWidth;
    var all = Array.prototype.slice.call(document.querySelectorAll(SEL));
    var items = [];
    for (var n = 0; n < all.length && items.length < 400; n++) {
      var el = all[n];
      var r = el.getBoundingClientRect();
      if (!isVisible(el, r)) continue;
      var inView = r.bottom > 0 && r.top < vh && r.right > 0 && r.left < vw;
      items.push({ el: el, v: inView, top: r.top + window.scrollY });
    }
    items.sort(function (a, b) {
      if (a.v !== b.v) return a.v ? -1 : 1;
      return a.top - b.top;
    });
    items = items.slice(0, 50);
    var list = items.map(function (it, k) {
      var el = it.el;
      els.push(el);
      var tag = el.tagName.toLowerCase();
      var type = (el.type || "").toLowerCase();
      var o = { i: k, tag: tag, text: labelOf(el), v: it.v };
      if (type && type !== tag) o.type = type;
      if (el.disabled) o.dis = true;
      if (tag === "a") o.href = (el.href || "").slice(0, 100);
      if ((tag === "input" || tag === "textarea") && type !== "password" && !/^cc-/.test((el.getAttribute("autocomplete") || "").toLowerCase())) {
        if (el.value) o.val = String(el.value).slice(0, 40);
      }
      return o;
    });
    var de = document.documentElement;
    return {
      ok: true,
      url: location.href,
      title: document.title || "",
      scrollY: Math.round(window.scrollY),
      scrollMax: Math.max(0, Math.round(de.scrollHeight - window.innerHeight)),
      els: list,
      text: ((document.body && document.body.innerText) || "").replace(/\s+/g, " ").slice(0, 2200)
    };
  }

  function byId(i) {
    var el = els[i];
    if (!el || !el.isConnected) return null;
    return el;
  }

  var NOT_FOUND = { ok: false, error: "Elemen tidak ditemukan. Minta observasi baru." };

  // ---------- Aksi (dengan animasi) ----------
  async function pointAt(el, label) {
    el.scrollIntoView({ block: "center", inline: "center" });
    await sleep(60);
    var r = el.getBoundingClientRect();
    var x = clamp(r.left + Math.min(r.width / 2, 140), 8, window.innerWidth - 8);
    var y = clamp(r.top + r.height / 2, 8, window.innerHeight - 8);
    showTip(label, false);
    highlight(r);
    await moveTo(x, y);
    press(x, y);
    return { x: x, y: y };
  }

  async function click(i) {
    var el = byId(i);
    if (!el) return NOT_FOUND;
    await pointAt(el, "Mengetuk: " + (labelOf(el) || el.tagName.toLowerCase()));
    try { el.focus({ preventScroll: true }); } catch (e) { /* abaikan */ }
    el.click();
    hideLater();
    return { ok: true };
  }

  function setVal(el, v) {
    var proto = el.tagName === "TEXTAREA" ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
    var d = Object.getOwnPropertyDescriptor(proto, "value");
    if (d && d.set) d.set.call(el, v); else el.value = v;
  }

  function fire(el, ch) {
    try {
      el.dispatchEvent(new InputEvent("input", { bubbles: true, data: ch, inputType: "insertText" }));
    } catch (e) {
      el.dispatchEvent(new Event("input", { bubbles: true }));
    }
  }

  async function typeText(i, text, submit) {
    var el = byId(i);
    if (!el) return NOT_FOUND;
    var tag = el.tagName;
    var type = (el.type || "").toLowerCase();
    var ac = (el.getAttribute("autocomplete") || "").toLowerCase();
    if (type === "password") return { ok: false, error: "Mengisi kolom kata sandi tidak diizinkan." };
    if (/^cc-/.test(ac)) return { ok: false, error: "Kolom kartu pembayaran tidak diizinkan." };
    var editable = el.isContentEditable;
    if (!editable && tag !== "INPUT" && tag !== "TEXTAREA") return { ok: false, error: "Elemen ini bukan kolom isian." };
    await pointAt(el, "Mengisi: " + (labelOf(el) || "kolom"));
    try { el.focus({ preventScroll: true }); } catch (e) { /* abaikan */ }
    if (editable) el.textContent = ""; else setVal(el, "");
    var n = text.length;
    var step = n > 500 ? 0 : Math.max(6, Math.min(45, Math.floor(1000 / Math.max(1, n))));
    if (step === 0) {
      if (editable) el.textContent = text; else setVal(el, text);
      fire(el, text);
    } else {
      for (var k = 0; k < n; k++) {
        var part = text.slice(0, k + 1);
        if (editable) el.textContent = part; else setVal(el, part);
        fire(el, text.charAt(k));
        showTip("⌨ " + part.slice(-34), true);
        await sleep(step);
      }
    }
    if (!editable) el.dispatchEvent(new Event("change", { bubbles: true }));
    if (submit) {
      showTip("↵ Enter", false);
      await sleep(140);
      if (el.form && el.form.requestSubmit) {
        el.form.requestSubmit();
      } else {
        ["keydown", "keypress", "keyup"].forEach(function (t) {
          el.dispatchEvent(new KeyboardEvent(t, { key: "Enter", code: "Enter", keyCode: 13, which: 13, bubbles: true }));
        });
      }
    }
    hideLater();
    return { ok: true };
  }

  function innerScroller() {
    var best = null, area = 0;
    var all = document.querySelectorAll("div,main,section,article,ul");
    for (var n = 0; n < all.length && n < 600; n++) {
      var e = all[n];
      if (e.scrollHeight <= e.clientHeight + 40) continue;
      var oy = window.getComputedStyle(e).overflowY;
      if (oy !== "auto" && oy !== "scroll") continue;
      var r = e.getBoundingClientRect();
      var a = Math.max(0, Math.min(r.bottom, window.innerHeight) - Math.max(r.top, 0)) * r.width;
      if (a > area) { area = a; best = e; }
    }
    return best;
  }

  async function scroll(dir) {
    ui();
    var vh = window.innerHeight;
    var h = Math.round(vh * 0.8);
    var de = document.documentElement;
    var pageScrolls = de.scrollHeight > vh + 4;
    var target = pageScrolls ? null : innerScroller();
    var arrow = dir === "up" ? "↑ Scroll ke atas" : dir === "top" ? "⤒ Ke paling atas" : dir === "bottom" ? "⤓ Ke paling bawah" : "↓ Scroll ke bawah";
    showTip(arrow, false);
    await moveTo(window.innerWidth * 0.55, vh * 0.55);
    var instant = dir === "top" || dir === "bottom";
    var behavior = instant ? "auto" : "smooth";
    var dy = dir === "up" ? -h : h;
    if (target) {
      if (dir === "top") target.scrollTo({ top: 0 });
      else if (dir === "bottom") target.scrollTo({ top: target.scrollHeight });
      else target.scrollBy({ top: dy, behavior: behavior });
    } else {
      if (dir === "top") window.scrollTo(0, 0);
      else if (dir === "bottom") window.scrollTo(0, de.scrollHeight);
      else window.scrollBy({ top: dy, behavior: behavior });
    }
    await sleep(instant ? 120 : 430);
    hideLater();
    return { ok: true, scrollY: Math.round(target ? target.scrollTop : window.scrollY) };
  }

  function reply(m, res) {
    res = res || { ok: false, error: "Tidak ada hasil." };
    res.id = m.id;
    try { port.postMessage(res); } catch (e) { /* port tertutup */ }
  }

  function onMsg(m) {
    var p;
    try {
      if (m.cmd === "observe") p = observe();
      else if (m.cmd === "click") p = click(m.i);
      else if (m.cmd === "type") p = typeText(m.i, String(m.text || ""), !!m.submit);
      else if (m.cmd === "scroll") p = scroll(m.dir);
      else p = { ok: false, error: "Perintah tidak dikenal." };
    } catch (e) {
      p = { ok: false, error: String(e && e.message ? e.message : e) };
    }
    Promise.resolve(p).then(function (res) { reply(m, res); }, function (e) {
      reply(m, { ok: false, error: String(e && e.message ? e.message : e) });
    });
  }

  connect();
})();
