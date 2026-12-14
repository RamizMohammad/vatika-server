/* EventFlow Console: small progressive enhancements. Every page also works as plain HTML forms. */
(function () {
  "use strict";
  var $ = function (sel, root) { return (root || document).querySelector(sel); };
  var $$ = function (sel, root) { return Array.prototype.slice.call((root || document).querySelectorAll(sel)); };

  /* ---------- show / hide password */
  $$("[data-toggle-pw]").forEach(function (btn) {
    btn.addEventListener("click", function () {
      var input = document.getElementById(btn.getAttribute("data-toggle-pw"));
      var hidden = input.type === "password";
      input.type = hidden ? "text" : "password";
      btn.textContent = hidden ? "Hide" : "Show";
    });
  });

  /* ---------- confirm dialogs (S99.4) */
  $$("[data-open]").forEach(function (btn) {
    btn.addEventListener("click", function (e) {
      var d = document.getElementById(btn.getAttribute("data-open"));
      if (d && d.showModal) { e.preventDefault(); d.showModal(); }
    });
  });
  $$("[data-close]").forEach(function (btn) {
    btn.addEventListener("click", function () { var d = btn.closest("dialog"); if (d) d.close(); });
  });

  /* ---------- toast (S99.5) */
  var toast = $(".toast");
  if (toast) {
    var hide = function () { toast.remove(); };
    var link = toast.querySelector("a");
    if (!link) setTimeout(hide, 6000);
    var x = toast.querySelector("[data-dismiss]");
    if (x) x.addEventListener("click", hide);
  }

  /* ---------- copy buttons */
  $$("[data-copy]").forEach(function (btn) {
    btn.addEventListener("click", function () {
      var text = btn.getAttribute("data-copy");
      var label = btn.querySelector("[data-label]") || btn;
      var old = label.textContent;
      var done = function () { label.textContent = "Copied"; setTimeout(function () { label.textContent = old; }, 1800); };
      if (navigator.clipboard) navigator.clipboard.writeText(text).then(done, function () {});
      else { var t = document.createElement("textarea"); t.value = text; document.body.appendChild(t); t.select(); document.execCommand("copy"); t.remove(); done(); }
    });
  });

  /* ---------- colours: same rules as app/core/text.py readable_on() */
  function lum(hex) {
    var c = [1, 3, 5].map(function (i) { var v = parseInt(hex.substr(i, 2), 16) / 255; return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4); });
    return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
  }
  function ratio(a, b) { var x = lum(a), y = lum(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05); }
  function readable(hex) {
    var w = ratio(hex, "#FFFFFF"), d = ratio(hex, "#1F2340");
    return { text: w >= d ? "#FFFFFF" : "#1F2340", ok: Math.max(w, d) >= 4.5 };
  }
  var HEX = /^#[0-9A-Fa-f]{6}$/;

  function paintPreview() {
    var brand = $("[name=brand_color]"), accent = $("[name=highlight_color]");
    if (!brand) return;
    var b = HEX.test(brand.value) ? brand.value : "#7A1631";
    var a = accent && HEX.test(accent.value) ? accent.value : "#B8925A";
    var r = readable(b);
    $$("[data-preview]").forEach(function (el) {
      el.style.setProperty("--brand", b); el.style.setProperty("--on-brand", r.text); el.style.setProperty("--accent-c", a);
    });
    $$("[data-readable]").forEach(function (el) {
      el.className = "pill " + (r.ok ? "done" : "stuck");
      el.textContent = r.ok ? "Easy to read" : "Hard to read: choose a deeper colour";
    });
  }

  $$("[data-color]").forEach(function (box) {
    var name = box.getAttribute("data-color");
    var hidden = box.querySelector("[name=" + name + "]");
    var picker = box.querySelector("input[type=color]");
    var swatches = $$(".swatches button", box);
    function set(v, from) {
      v = (v || "").trim();
      if (v && v[0] !== "#") v = "#" + v;
      if (from !== "text") hidden.value = v.toUpperCase();
      if (HEX.test(v)) {
        if (picker && from !== "picker") picker.value = v.toLowerCase();
        swatches.forEach(function (s) { s.setAttribute("aria-pressed", s.getAttribute("data-v").toUpperCase() === v.toUpperCase() ? "true" : "false"); });
      }
      paintPreview();
    }
    hidden.addEventListener("input", function () { set(hidden.value, "text"); });
    hidden.addEventListener("blur", function () { if (HEX.test(hidden.value)) hidden.value = hidden.value.toUpperCase(); });
    if (picker) picker.addEventListener("input", function () { set(picker.value, "picker"); });
    swatches.forEach(function (s) { s.addEventListener("click", function () { set(s.getAttribute("data-v")); }); });
    set(hidden.value);
  });

  /* ---------- logo: preview + drag and drop */
  $$("[data-logo]").forEach(function (zone) {
    var input = zone.querySelector("input[type=file]");
    var name = zone.querySelector("[data-logo-name]");
    function show(file) {
      if (!file) return;
      var url = URL.createObjectURL(file);
      $$("[data-logo-img]").forEach(function (box) { box.innerHTML = ""; var img = document.createElement("img"); img.src = url; img.alt = "Logo"; box.appendChild(img); });
      if (name) name.textContent = file.name + " · " + Math.round(file.size / 1024) + " KB";
    }
    zone.addEventListener("click", function (e) { if (e.target !== input) input.click(); });
    input.addEventListener("change", function () { show(input.files[0]); });
    ["dragenter", "dragover"].forEach(function (ev) { zone.addEventListener(ev, function (e) { e.preventDefault(); zone.classList.add("over"); }); });
    ["dragleave", "drop"].forEach(function (ev) { zone.addEventListener(ev, function (e) { e.preventDefault(); zone.classList.remove("over"); }); });
    zone.addEventListener("drop", function (e) {
      // 'change' shows the preview and lets the Add venue draft save the new logo.
      if (e.dataTransfer.files.length) { input.files = e.dataTransfer.files; input.dispatchEvent(new Event("change", { bubbles: true })); }
    });
  });

  /* ---------- add venue wizard (S05-S08) */
  var wiz = $("#wizard");
  if (wiz) {
    var steps = $$(".step", wiz);
    var dots = $$(".stepper .s");
    var current = parseInt(wiz.getAttribute("data-step") || "1", 10);

    function go(n) {
      current = Math.max(1, Math.min(steps.length, n));
      steps.forEach(function (s, i) { s.hidden = i !== current - 1; });
      dots.forEach(function (d, i) { d.classList.toggle("on", i === current - 1); d.classList.toggle("done", i < current - 1); var dot = d.querySelector(".dot"); dot.innerHTML = i < current - 1 ? '<span class="ms" style="font-size:18px">check</span>' : String(i + 1); });
      var label = $("[data-step-label]"); if (label) label.textContent = "Step " + current + " of " + steps.length;
      if (current === steps.length) fillReview();
      window.scrollTo({ top: 0, behavior: "smooth" });
    }
    function valid(n) {
      var ok = true;
      $$("input, select, textarea", steps[n - 1]).forEach(function (el) { if (ok && el.willValidate && !el.checkValidity()) { el.reportValidity(); ok = false; } });
      return ok;
    }
    $$("[data-next]", wiz).forEach(function (b) { b.addEventListener("click", function () { if (valid(current)) go(current + 1); }); });
    $$("[data-back]", wiz).forEach(function (b) { b.addEventListener("click", function () { go(current - 1); }); });
    $$("[data-goto]", wiz).forEach(function (b) { b.addEventListener("click", function () { go(parseInt(b.getAttribute("data-goto"), 10)); }); });
    wiz.addEventListener("submit", function (e) {
      for (var i = 1; i <= steps.length; i++) { steps[i - 1].hidden = false; if (!valid(i)) { e.preventDefault(); go(i); return; } }
      var btn = $("[type=submit]", wiz); if (btn) { btn.setAttribute("disabled", "disabled"); btn.querySelector("[data-label]").textContent = "Creating..."; }
    });

    /* spaces */
    var spaces = $("#spaces"), tpl = $("#space-tpl");
    function wireSpace(row) {
      var kind = row.querySelector("[name=space_kind]"), size = row.querySelector("[name=space_size]");
      function ph() { size.placeholder = kind.value === "rooms" ? "Rooms" : "Guests"; size.required = kind.value === "rooms"; }
      kind.addEventListener("change", ph); ph();
      row.querySelector("[data-remove]").addEventListener("click", function () { row.remove(); });
    }
    $$(".space-row", spaces).forEach(wireSpace);
    $("#add-space").addEventListener("click", function () {
      var row = tpl.content.firstElementChild.cloneNode(true); spaces.appendChild(row); wireSpace(row); row.querySelector("input").focus();
    });

    /* departments */
    var chips = $("#depts"), deptInput = $("#dept-new");
    function wireChip(chip) { chip.querySelector("button").addEventListener("click", function () { chip.remove(); }); }
    $$(".chip", chips).forEach(wireChip);
    function addDept() {
      var v = deptInput.value.trim(); if (!v) return;
      var exists = $$("input[name=dept]", chips).some(function (i) { return i.value.toLowerCase() === v.toLowerCase(); });
      if (!exists) {
        var c = document.createElement("span"); c.className = "chip";
        c.innerHTML = '<input type="hidden" name="dept"><span></span><button type="button" aria-label="Remove"><span class="ms">close</span></button>';
        c.querySelector("input").value = v; c.querySelector("span").textContent = v; chips.appendChild(c); wireChip(c);
      }
      deptInput.value = ""; deptInput.focus();
    }
    $("#dept-add").addEventListener("click", addDept);
    deptInput.addEventListener("keydown", function (e) { if (e.key === "Enter") { e.preventDefault(); addDept(); } });

    /* venue id from name */
    var nameIn = $("[name=name]", wiz), slugIn = $("[name=slug]", wiz), slugNote = $("#slug-note"), slugTouched = !!slugIn.value, timer;
    function slugify(s) { return s.normalize("NFKD").replace(/[̀-ͯ]/g, "").toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-+|-+$/g, "").slice(0, 60); }
    function checkSlug() {
      clearTimeout(timer);
      timer = setTimeout(function () {
        var s = slugIn.value || slugify(nameIn.value); if (!s) { slugNote.textContent = ""; return; }
        fetch(wiz.getAttribute("data-check") + "?slug=" + encodeURIComponent(s), { credentials: "same-origin" })
          .then(function (r) { return r.json(); })
          .then(function (j) { slugNote.textContent = j.taken ? "'" + j.slug + "' is already used. Choose another." : "Web id: " + j.slug; slugNote.style.color = j.taken ? "var(--stuck)" : ""; })
          .catch(function () {});
      }, 350);
    }
    nameIn.addEventListener("input", function () { if (!slugTouched) slugIn.value = slugify(nameIn.value); checkSlug(); updateInvite(); });
    slugIn.addEventListener("input", function () { slugTouched = true; slugIn.value = slugify(slugIn.value) || slugIn.value.toLowerCase(); checkSlug(); });

    /* names in the phone preview + invite message */
    var invite = $("#invite-preview"), tplText = invite ? invite.getAttribute("data-template") : "";
    var ownerIn = $("[name=owner_name]", wiz);
    function updateInvite() {
      var venue = nameIn.value.trim() || "Your venue", owner = (ownerIn.value.trim() || "Owner").split(" ")[0];
      $$("[data-venue-name]").forEach(function (el) { el.textContent = venue; });
      $$("[data-venue-initials]").forEach(function (el) { if (!el.querySelector("img")) el.textContent = venue.split(/\s+/).slice(0, 2).map(function (w) { return w[0] || ""; }).join("").toUpperCase(); });
      if (invite) invite.textContent = tplText.replace("{owner}", owner).replace("{venue}", venue);
    }
    ownerIn.addEventListener("input", updateInvite);
    updateInvite();

    /* review */
    function val(n) { var el = $("[name=" + n + "]", wiz); return el ? el.value.trim() : ""; }
    function fillReview() {
      var type = $("[name=business_type]:checked", wiz);
      var spacesTxt = $$(".space-row", spaces).map(function (r) {
        var n = r.querySelector("[name=space_name]").value.trim(), k = r.querySelector("[name=space_kind]").value, s = r.querySelector("[name=space_size]").value.trim();
        return n ? n + (s ? " (" + s + (k === "rooms" ? " rooms" : "") + ")" : "") : null;
      }).filter(Boolean).join(", ");
      var plan = $("[name=plan]:checked", wiz);
      var set = function (k, v) { var el = $("[data-review=" + k + "]"); if (el) el.textContent = v || "—"; };
      set("name", val("name")); set("type", type ? type.parentNode.textContent.trim() : ""); set("address", val("address"));
      set("contact", [val("phone"), val("email")].filter(Boolean).join(" · ")); set("slug", val("slug") || slugify(val("name")));
      set("spaces", spacesTxt); set("depts", $$("input[name=dept]", chips).map(function (i) { return i.value; }).join(", "));
      set("brand", val("brand_color")); set("accent", val("highlight_color"));
      set("owner", val("owner_name")); set("owner_contact", [val("owner_phone"), val("owner_email")].filter(Boolean).join(" · "));
      set("plan", plan ? plan.getAttribute("data-label") + ($("[name=trial]", wiz).checked ? " · free trial first" : "") : "");
      var sends = []; if ($("[name=send_whatsapp]", wiz).checked) sends.push("WhatsApp"); if ($("[name=send_email]", wiz).checked) sends.push("email");
      set("sends", sends.length ? "Invite by " + sends.join(" and ") : "No invite now");
    }
    go(current);

    /* draft: the form is saved as it is filled in, so leaving half-way loses nothing. Opening Add venue
       again continues on the same step. Saved after a short pause in typing, on every step change, when
       a logo is chosen, and when the tab is closed or hidden. */
    var draftUrl = wiz.getAttribute("data-draft"), draftStatus = $("[data-draft-status]");
    var logoInput = $("input[type=file][name=logo]", wiz);
    var draftTimer, logoDirty = false, submitting = false, lastDraft;
    function draftForm() {
      var fd = new FormData(wiz);
      fd.set("step", String(current));
      if (!logoDirty) fd.delete("logo");
      return fd;
    }
    function signature(fd) {
      var parts = [];
      fd.forEach(function (v, k) { if (k !== "csrf" && typeof v === "string") parts.push(k + "=" + v); });
      return parts.join("&");
    }
    function draftNote(text) { if (draftStatus) draftStatus.textContent = text ? "· " + text : ""; }
    function saveDraft(leaving) {
      clearTimeout(draftTimer);
      if (!draftUrl || submitting) return;
      var fd = draftForm(), sig = signature(fd), withLogo = logoDirty;
      if (sig === lastDraft && !withLogo) return;
      if (leaving === true && !withLogo && navigator.sendBeacon) {
        if (navigator.sendBeacon(draftUrl, fd)) lastDraft = sig;
        return;
      }
      logoDirty = false;
      draftNote("Saving draft...");
      fetch(draftUrl, { method: "POST", body: fd, credentials: "same-origin", keepalive: !withLogo })
        .then(function (r) { return r.json().then(function (j) { return { ok: r.ok && j.ok, j: j }; }); })
        .then(function (res) {
          if (res.ok) { lastDraft = sig; draftNote("Draft saved"); }
          else draftNote(res.j.message || "Draft not saved");
        })
        .catch(function () { if (withLogo) logoDirty = true; draftNote("Draft not saved. Check your connection."); });
    }
    function queueDraft() { clearTimeout(draftTimer); draftTimer = setTimeout(saveDraft, 1200); }
    if (draftUrl) {
      lastDraft = signature(draftForm()); // opening the page alone does not make a draft
      ["input", "change", "click"].forEach(function (ev) { wiz.addEventListener(ev, queueDraft); });
      $$("[data-next], [data-back], [data-goto]", wiz).forEach(function (b) { b.addEventListener("click", function () { saveDraft(); }); });
      if (logoInput) logoInput.addEventListener("change", function () { if (logoInput.files.length) { logoDirty = true; saveDraft(); } });
      wiz.addEventListener("submit", function (e) { if (!e.defaultPrevented) { submitting = true; clearTimeout(draftTimer); } });
      window.addEventListener("pagehide", function () { saveDraft(true); });
      document.addEventListener("visibilitychange", function () { if (document.visibilityState === "hidden") saveDraft(true); });
    }
  }

  paintPreview();

  /* ---------- loader: shown while the next page loads (form sent, link followed). Same picture as the
     app's pull-to-refresh. Appears only if the wait is longer than a blink, and hides on Back. */
  var loader = document.createElement("div");
  loader.className = "ef-loader";
  loader.setAttribute("role", "status");
  loader.setAttribute("aria-live", "polite");
  loader.innerHTML =
    '<div class="bubble">' +
    '<svg class="ring" viewBox="0 0 100 100" aria-hidden="true"><circle cx="50" cy="50" r="45" fill="none" stroke="#ECE6DC" stroke-width="3.5"/>' +
    '<circle cx="50" cy="50" r="45" fill="none" stroke="#C8A46A" stroke-width="3.5" stroke-linecap="round" stroke-dasharray="72 211"/></svg>' +
    '<svg class="mark" viewBox="0 0 64 64" aria-hidden="true">' +
    '<path pathLength="1" stroke-width="4" d="M14 56V31C14 19 23 11 32 7C41 11 50 19 50 31V56"/>' +
    '<circle pathLength="1" stroke-width="2.2" cx="32" cy="3.6" r="2.2"/>' +
    '<path pathLength="1" stroke-width="4" d="M24 30V50M24 30H40M24 40C28.5 36.5 31.5 43.5 37 40M24 50H40"/>' +
    '<path pathLength="1" stroke-width="3" d="M8 58.5H56"/></svg>' +
    '</div><span class="sr">Loading</span>';
  document.body.appendChild(loader);
  var showTimer, safetyTimer;
  function showLoader() {
    clearTimeout(showTimer); clearTimeout(safetyTimer);
    showTimer = setTimeout(function () { loader.classList.add("on"); }, 150);
    // A download (CSV, PDF) never leaves the page: give up after a while.
    safetyTimer = setTimeout(hideLoader, 15000);
  }
  function hideLoader() { clearTimeout(showTimer); clearTimeout(safetyTimer); loader.classList.remove("on"); }
  document.addEventListener("submit", function (e) {
    var f = e.target;
    if (e.defaultPrevented || !f || (f.getAttribute("method") || "").toLowerCase() === "dialog" || f.hasAttribute("data-no-loader")) return;
    showLoader();
  });
  document.addEventListener("click", function (e) {
    var a = e.target && e.target.closest ? e.target.closest("a[href]") : null;
    if (!a || e.defaultPrevented || e.button !== 0 || e.metaKey || e.ctrlKey || e.shiftKey || e.altKey) return;
    if (a.target === "_blank" || a.hasAttribute("download") || a.hasAttribute("data-no-loader")) return;
    var href = a.getAttribute("href") || "";
    if (href.charAt(0) === "#" || a.origin !== location.origin) return;
    showLoader();
  });
  window.addEventListener("pageshow", hideLoader);
})();
