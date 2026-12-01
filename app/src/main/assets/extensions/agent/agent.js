// Asisten AI Browsery: jembatan antara halaman dan aplikasi. Skrip ini PASIF: tidak mengirim apa pun sampai aplikasi
// meminta (observe/click/type/scroll) atas perintah pengguna. Tidak ada koneksi jaringan dari skrip ini; pesan hanya
// lewat port native ke aplikasi Browsery di perangkat. Kolom kata sandi dan kartu pembayaran tidak pernah dibaca/diisi.
(function () {
  "use strict";
  if (window.top !== window) return;

  var port = null;
  var tries = 0;
  var els = [];

  var SEL = 'a[href],button,input,select,textarea,summary,[role=button],[role=link],[role=tab],[role=menuitem],' +
    '[role=checkbox],[role=switch],[onclick],[contenteditable=""],[contenteditable="true"]';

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
    items = items.slice(0, 60);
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
      text: ((document.body && document.body.innerText) || "").replace(/\s+/g, " ").slice(0, 3000)
    };
  }

  function byId(i) {
    var el = els[i];
    if (!el || !el.isConnected) return null;
    return el;
  }

  var NOT_FOUND = { ok: false, error: "Elemen tidak ditemukan. Minta observasi baru." };

  function click(i) {
    var el = byId(i);
    if (!el) return NOT_FOUND;
    el.scrollIntoView({ block: "center", inline: "center" });
    try { el.focus({ preventScroll: true }); } catch (e) { /* abaikan */ }
    el.click();
    return { ok: true };
  }

  function typeText(i, text, submit) {
    var el = byId(i);
    if (!el) return NOT_FOUND;
    var tag = el.tagName;
    var type = (el.type || "").toLowerCase();
    var ac = (el.getAttribute("autocomplete") || "").toLowerCase();
    if (type === "password") return { ok: false, error: "Mengisi kolom kata sandi tidak diizinkan." };
    if (/^cc-/.test(ac)) return { ok: false, error: "Kolom kartu pembayaran tidak diizinkan." };
    el.scrollIntoView({ block: "center", inline: "center" });
    try { el.focus({ preventScroll: true }); } catch (e) { /* abaikan */ }
    if (el.isContentEditable) {
      el.textContent = text;
      el.dispatchEvent(new Event("input", { bubbles: true }));
    } else if (tag === "INPUT" || tag === "TEXTAREA") {
      el.value = text;
      el.dispatchEvent(new Event("input", { bubbles: true }));
      el.dispatchEvent(new Event("change", { bubbles: true }));
    } else {
      return { ok: false, error: "Elemen ini bukan kolom isian." };
    }
    if (submit) {
      if (el.form && el.form.requestSubmit) {
        el.form.requestSubmit();
      } else {
        ["keydown", "keypress", "keyup"].forEach(function (t) {
          el.dispatchEvent(new KeyboardEvent(t, { key: "Enter", code: "Enter", keyCode: 13, which: 13, bubbles: true }));
        });
      }
    }
    return { ok: true };
  }

  function scroll(dir) {
    var h = Math.round(window.innerHeight * 0.8);
    if (dir === "up") window.scrollBy(0, -h);
    else if (dir === "top") window.scrollTo(0, 0);
    else if (dir === "bottom") window.scrollTo(0, document.documentElement.scrollHeight);
    else window.scrollBy(0, h);
    return { ok: true, scrollY: Math.round(window.scrollY) };
  }

  function onMsg(m) {
    var res;
    try {
      if (m.cmd === "observe") res = observe();
      else if (m.cmd === "click") res = click(m.i);
      else if (m.cmd === "type") res = typeText(m.i, String(m.text || ""), !!m.submit);
      else if (m.cmd === "scroll") res = scroll(m.dir);
      else res = { ok: false, error: "Perintah tidak dikenal." };
    } catch (e) {
      res = { ok: false, error: String(e && e.message ? e.message : e) };
    }
    res.id = m.id;
    try { port.postMessage(res); } catch (e) { /* port tertutup */ }
  }

  connect();
})();
