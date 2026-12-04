import { initializeApp } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-app.js";
import { getAuth, onAuthStateChanged, GoogleAuthProvider, signInWithPopup, signInWithEmailAndPassword, createUserWithEmailAndPassword, sendEmailVerification, sendPasswordResetEmail, signOut } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-auth.js";
import { getFirestore, collection, doc, getDoc, getDocs, query, where, orderBy, limit, startAt, endAt, documentId, writeBatch, increment, serverTimestamp, getCountFromServer } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js";

const app = initializeApp({
  apiKey: "AIzaSyDqcXzTCIvf2Y03ZQe9B7LKkewebpNgis4", authDomain: "twirlly-75313.firebaseapp.com", projectId: "twirlly-75313",
  storageBucket: "twirlly-75313.firebasestorage.app", messagingSenderId: "417317261167", appId: "1:417317261167:web:146aceecd212a90dde629a"
});
const auth = getAuth(app), db = getFirestore(app);

// ---- your app: change these when the app is on Google Play ----
const PKG = "com.example.twirlly";
const PLAY_URL = "";                  // https://play.google.com/store/apps/details?id=YOUR.PACKAGE
const SUPPORT = "samsangacom249@gmail.com";

const $ = (s) => document.querySelector(s);
const esc = (s) => String(s ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
const safeUrl = (u) => (/^https:\/\//.test(u || "") ? u : "");
const view = $("#view");
const ACCENTS = ["#ff2d87", "#00c8e0", "#7c4dff", "#00c853", "#ff9100", "#ff4081"];
const ANAMES = ["Twirl pink", "Cyan", "Violet", "Green", "Amber", "Rose"];
const store = { get: (k, d) => { try { const v = localStorage.getItem("tw_" + k); return v === null ? d : JSON.parse(v); } catch (e) { return d; } }, set: (k, v) => { try { localStorage.setItem("tw_" + k, JSON.stringify(v)); } catch (e) {} } };
const S = { theme: store.get("theme", "auto"), accent: store.get("accent", 0), autoplay: store.get("autoplay", true) };

let me = null, myProfile = null, wallet = { coins: 0, premium: false }, APP = null, player = null, reelIO = null;
const isGoogle = () => me && me.providerData.some((p) => p.providerId === "google.com");
const needsVerify = () => me && !me.emailVerified && !isGoogle();
const canRead = () => me && !needsVerify();

function applyLook() {
  document.documentElement.dataset.theme = S.theme;
  const a = ACCENTS[S.accent] || ACCENTS[0];
  document.documentElement.style.setProperty("--a1", a);
  document.documentElement.style.setProperty("--a2", `color-mix(in srgb, ${a} 55%, #3d5afe)`);
}
applyLook();

const linkify = (t) => esc(t).replace(/https?:\/\/[^\s<]+/g, (u) => `<a href="${u}" target="_blank" rel="noopener noreferrer">${u}</a>`);
const ago = (d) => { if (!d) return ""; const s = (Date.now() - d.getTime()) / 1000; return s < 60 ? "now" : s < 3600 ? Math.floor(s / 60) + "m" : s < 86400 ? Math.floor(s / 3600) + "h" : Math.floor(s / 86400) + "d"; };
const avatar = (u, name) => `<span class="av" style="${safeUrl(u) ? `background-image:url('${safeUrl(u)}')` : ""}">${safeUrl(u) ? "" : esc((name || "?")[0].toUpperCase())}</span>`;
const isAndroid = /Android/i.test(navigator.userAgent);
function appLink(path) {
  const fb = PLAY_URL || location.origin + path;
  return isAndroid ? `intent://${location.host}${path}#Intent;scheme=https;package=${PKG};S.browser_fallback_url=${encodeURIComponent(fb)};end` : (PLAY_URL || "#app");
}

// ---------------- the raw data of your app (your saved state in Firebase) ----------------
async function loadAppState(force) {
  if (APP && !force) return APP;
  if (!canRead()) return null;
  try {
    const col = collection(db, "users", me.uid, "state");
    const meta = await getDoc(doc(col, "meta"));
    if (!meta.exists()) return null;
    let b64 = "";
    for (let i = 0; i < (meta.data().parts || 0); i++) b64 += (await getDoc(doc(col, "c" + i))).data().d;
    const bytes = Uint8Array.from(atob(b64), (c) => c.charCodeAt(0));
    const text = await new Response(new Blob([bytes]).stream().pipeThrough(new DecompressionStream("gzip"))).text();
    APP = JSON.parse(text); APP._at = meta.data().updatedAt || 0;
  } catch (e) { APP = null; }
  return APP;
}
async function loadWallet() {
  wallet = { coins: 0, premium: false };
  if (!canRead()) return;
  try {
    const m = await getDoc(doc(db, "users", me.uid, "wallet", "main")); if (m.exists()) wallet.coins = m.data().coins || 0;
    const p = await getDoc(doc(db, "users", me.uid, "wallet", "premium")); if (p.exists()) wallet.premium = !!p.data().active && (p.data().until || 0) > Date.now();
    const t = myProfile?.createdAt?.toDate?.(); if (t && Date.now() < t.getTime() + 7 * 864e5) wallet.premium = true;
  } catch (e) {}
}

// ---------------- chrome: side menu, header, banner ----------------
const NAV = [["/", "Home", "🏠"], ["/following", "Following", "👥"], ["/discover", "Discover", "🔍"], ["/library", "Library", "📚"], ["/rewards", "Rewards", "🏆"], ["/settings", "Settings", "⚙️"]];
function renderChrome() {
  const path = location.pathname;
  $("#nav").innerHTML = `<a href="/" data-link class="logo"><span class="mark">▶</span>Twali</a>` +
    NAV.map(([p, n, i]) => `<a class="item ${path === p ? "on" : ""} ${["/rewards"].includes(p) ? "hide-m" : ""}" href="${p}" data-link><span>${i}</span><span>${n}</span></a>`).join("") +
    (me ? `<a class="item ${path.startsWith("/u/") ? "on" : ""}" href="/u/${esc(myProfile?.username || "")}" data-link><span>👤</span><span>Profile</span></a>` : "") +
    `<span class="sp"></span><a class="item hide-m" href="${appLink("/")}"><span>📱</span><span>Get the app</span></a>`;
  $("#top").innerHTML = `<div class="search"><input id="q" placeholder="Search people" autocomplete="off"><div id="res" class="results" hidden></div></div><span style="flex:1"></span>
    ${me ? `<span class="dim" style="font-size:13px">🪙 ${wallet.coins}${wallet.premium ? " · ⭐ Premium" : ""}</span>${avatar(myProfile?.avatarUrl, myProfile?.username)}` : `<button class="btn small" id="in">Sign in</button>`}`;
  $("#in")?.addEventListener("click", authModal);
  let timer;
  $("#q").addEventListener("input", (e) => {
    clearTimeout(timer);
    const v = e.target.value.trim().toLowerCase().replace(/^@/, "");
    if (v.length < 2) { $("#res").hidden = true; return; }
    timer = setTimeout(async () => {
      $("#res").hidden = false;
      if (!canRead()) { $("#res").innerHTML = `<a>Sign in to search</a>`; return; }
      try {
        const s = await getDocs(query(collection(db, "usernames"), orderBy(documentId()), startAt(v), endAt(v + "\uf8ff"), limit(8)));
        const rows = [];
        for (const d of s.docs) { const u = await getDoc(doc(db, "users", d.data().uid)); if (u.exists()) rows.push(`<a href="/u/${esc(u.data().username)}" data-link>${avatar(u.data().avatarUrl, u.data().username)}<span>${esc(u.data().displayName || u.data().username)}<br><small class="dim">@${esc(u.data().username)}</small></span></a>`); }
        $("#res").innerHTML = rows.join("") || `<a>No one found</a>`;
      } catch (err) { $("#res").innerHTML = `<a>Search is not available</a>`; }
    }, 300);
  });
}
document.addEventListener("click", (e) => { if (!e.target.closest(".search")) { const r = $("#res"); if (r) r.hidden = true; } });

function appBanner() {
  if (store.get("bn", false) || !isAndroid) return;
  const b = document.createElement("div"); b.className = "appbar";
  b.innerHTML = `<span>Twirlly app: create, edit and go LIVE</span><span><a href="${appLink(location.pathname)}">Open</a> <button id="bx" style="color:#fff;font-size:20px">✕</button></span>`;
  $("#col").prepend(b); $("#bx").onclick = () => { store.set("bn", true); b.remove(); };
}

// ---------------- sign in ----------------
function modal(html) { const m = $("#modal"); m.innerHTML = `<div class="box2">${html}</div>`; m.hidden = false; m.onclick = (e) => { if (e.target === m) m.hidden = true; }; return m; }
const closeModal = () => { $("#modal").hidden = true; };
function authModal() {
  let create = false;
  const draw = (msg = "", ok = false) => {
    const m = modal(`<h2 style="margin:0 0 10px">Welcome to Twali</h2><div class="tabs"><button class="${create ? "" : "on"}" data-t="0">Sign in</button><button class="${create ? "on" : ""}" data-t="1">Create account</button></div>
      <input class="tx" id="em" type="email" placeholder="Email" autocomplete="email"><input class="tx" id="pw" type="password" placeholder="${create ? "Password (8+ letters and numbers)" : "Password"}" autocomplete="${create ? "new-password" : "current-password"}">
      <div class="${ok ? "ok" : "err"}">${esc(msg)}</div><button class="btn" id="go" style="width:100%;margin-top:8px">${create ? "Create account" : "Sign in"}</button>
      ${create ? "" : `<button class="btn ghost small" id="fp" style="margin-top:8px">Forgot password?</button>`}
      <div class="dim" style="text-align:center;margin:10px">or</div><button class="btn ghost" id="gg" style="width:100%">Continue with Google</button>
      <p class="dim" style="font-size:12px">Use the same account as in the Twirlly app to see your videos and data here.</p>`);
    m.querySelectorAll(".tabs button").forEach((b) => (b.onclick = () => { create = b.dataset.t === "1"; draw(); }));
    $("#gg").onclick = async () => { try { await signInWithPopup(auth, new GoogleAuthProvider()); closeModal(); } catch (e) { draw("Google sign-in did not work."); } };
    $("#fp")?.addEventListener("click", async () => { const em = $("#em").value.trim(); if (!em) return draw("Enter your email first."); try { await sendPasswordResetEmail(auth, em); } catch (e) {} draw("If an account exists for this email, we sent a link to choose a new password.", true); });
    $("#go").onclick = async () => {
      const em = $("#em").value.trim(), pw = $("#pw").value;
      try {
        if (create) { if (pw.length < 8 || !/\d/.test(pw) || !/[A-Za-z]/.test(pw)) return draw("Use 8+ characters with letters and numbers."); await sendEmailVerification((await createUserWithEmailAndPassword(auth, em, pw)).user); }
        else await signInWithEmailAndPassword(auth, em, pw);
        closeModal();
      } catch (e) { draw(e.code === "auth/email-already-in-use" ? "This email may already have an account. Try signing in." : e.code === "auth/too-many-requests" ? "Too many tries. Please wait a few minutes." : "The email or password is not correct."); }
    };
  };
  draw();
}
function verifyModal() {
  modal(`<h2 style="margin:0 0 8px">Check your email</h2><p class="dim">We sent a link to ${esc(me.email)}. Open it, then tap the button.</p><div id="vm" class="err"></div>
    <button class="btn" id="vd" style="width:100%">I have verified my email</button><button class="btn ghost small" id="vr" style="margin-top:8px">Send again</button> <button class="btn ghost small" id="vo">Use a different email</button>`);
  $("#vd").onclick = async () => { await me.reload(); if (me.emailVerified) { await me.getIdToken(true); closeModal(); await boot(me); } else $("#vm").textContent = "Not confirmed yet. Check the link and the spam folder."; };
  $("#vr").onclick = async () => { try { await sendEmailVerification(me); $("#vm").className = "ok"; $("#vm").textContent = "We sent it again."; } catch (e) { $("#vm").textContent = "Please wait a bit before sending again."; } };
  $("#vo").onclick = () => signOut(auth).then(closeModal);
}
function onboardModal() {
  modal(`<h2 style="margin:0 0 8px">Choose your name</h2><p class="dim">You can change these once every 7 days.</p><input class="tx" id="dn" placeholder="Your name" maxlength="40"><input class="tx" id="un" placeholder="username (letters, numbers, _ .)" maxlength="24"><div id="om" class="err"></div><button class="btn" id="ok" style="width:100%">Get started</button>`);
  $("#ok").onclick = async () => {
    const un = $("#un").value.trim().toLowerCase(), dn = $("#dn").value.trim() || un;
    if (!/^[a-z0-9_.]{3,24}$/.test(un)) return ($("#om").textContent = "Username must be 3 to 24 letters, numbers, _ or .");
    try {
      if ((await getDoc(doc(db, "usernames", un))).exists()) return ($("#om").textContent = "That username is already taken.");
      const b = writeBatch(db);
      b.set(doc(db, "usernames", un), { uid: me.uid });
      b.set(doc(db, "users", me.uid), { username: un, displayName: dn, bio: "", isPrivate: false, verified: false, createdAt: serverTimestamp(), updatedAt: serverTimestamp() });
      await b.commit(); closeModal(); await boot(me);
    } catch (e) { $("#om").textContent = "Could not save. Try another username."; }
  };
}

// ---------------- post player (plays the saved edit) ----------------
const FILTERS = ["", "grayscale(1)", "sepia(.25) saturate(1.2) hue-rotate(-10deg)", "hue-rotate(15deg) saturate(1.1)", "saturate(1.6) contrast(1.1)", "contrast(.85) brightness(1.1) saturate(.8)", "sepia(1)", "grayscale(1) contrast(1.3)", "sepia(.5) contrast(.9)", "hue-rotate(-30deg) saturate(1.3)", "hue-rotate(60deg) saturate(1.4) contrast(1.1)", "sepia(.4) saturate(1.5) hue-rotate(-20deg)", "hue-rotate(110deg) saturate(1.1)", "contrast(1.4) brightness(.9)", "sepia(.6) contrast(.95)", "hue-rotate(30deg) brightness(1.1)", "sepia(.3) saturate(1.3) brightness(1.1)", "grayscale(.8) hue-rotate(190deg) saturate(2)", "sepia(.5) saturate(1.6)", "hue-rotate(200deg) brightness(.9)", "hue-rotate(300deg) saturate(1.8)", "hue-rotate(80deg) saturate(1.2)", "hue-rotate(170deg) saturate(1.4)", "saturate(1.8) brightness(1.1)", "hue-rotate(90deg) contrast(1.3) saturate(.6)", "sepia(.35) contrast(1.05)", "hue-rotate(10deg) saturate(.8) brightness(1.1)", "sepia(.4) brightness(1.1) saturate(.9)"];
const colorCss = (c) => "#" + ((c >>> 0) & 0xffffff).toString(16).padStart(6, "0");
function mountPlayer(box, p) {
  const clips = (p.clips || []).filter((c) => safeUrl(c.path)), layers = p.layers || [], audio = (p.audios || []).find((a) => safeUrl(a.path));
  const durs = clips.map((c) => Math.max(300, ((c.out || 0) - (c.in || 0)) / (c.speed || 1)));
  const starts = []; let total = 0; durs.forEach((d) => { starts.push(total); total += d; });
  box.innerHTML = ""; box.classList.add("stage");
  const first = clips[0];
  const ratio = p.aspect > 0 ? p.aspect : first && first.w > 0 && first.h > 0 ? first.w / first.h : 9 / 16;
  if (ratio > 0.7) box.classList.add("fit");
  if (!clips.length) { box.innerHTML = `<p class="dim" style="padding:20px">This post cannot be played here.</p>`; return { destroy() {} }; }
  const vid = document.createElement("video"); vid.playsInline = true; vid.muted = true; vid.style.display = "none";
  const img = document.createElement("img"); img.className = "m"; img.style.display = "none"; img.alt = "";
  box.append(vid, img);
  const els = layers.map((l) => {
    const e = document.createElement("div"); e.className = "ly";
    if (l.img && safeUrl(l.img)) e.innerHTML = `<img src="${safeUrl(l.img)}" style="width:${(l.size || .2) * 100}%">`;
    else {
      e.textContent = l.text || ""; e.style.color = colorCss(l.color);
      e.style.fontFamily = ["system-ui", "Georgia, serif", "ui-monospace, monospace", "cursive"][l.font || 0] || "system-ui"; e.style.fontWeight = l.bold ? "800" : "500";
      if (l.bg && !l.emoji) { e.style.background = "rgba(0,0,0,.6)"; e.style.padding = ".25em .6em"; e.style.borderRadius = ".4em"; }
      else if (l.st === 2) e.style.textShadow = `0 0 14px ${colorCss(l.color)}, 0 0 28px ${colorCss(l.color)}`;
      else if (l.st === 1) e.style.textShadow = "3px 3px 0 #000"; else e.style.textShadow = "0 0 8px #000";
    }
    const tr = l.tr || {}; e.style.left = (tr.x ?? .5) * 100 + "%"; e.style.top = (tr.y ?? .5) * 100 + "%";
    e.style.transform = `translate(-50%,-50%) rotate(${tr.r || 0}deg) scale(${tr.s ?? 1})`; box.append(e); return e;
  });
  let aud = null;
  if (audio) { aud = new Audio(safeUrl(audio.path)); aud.loop = !!audio.loop; aud.volume = Math.min(1, audio.vol ?? 1); aud.muted = true; }
  const snd = document.createElement("div"); snd.className = "snd"; snd.textContent = "🔇 Tap for sound"; box.append(snd);
  let idx = -1, t = 0, last = performance.now(), playing = true, muted = true, audStarted = false, raf = 0;
  const applyMute = () => { vid.muted = muted; if (aud) aud.muted = muted; snd.style.display = muted ? "block" : "none"; };
  function show(i, off) {
    idx = i; const c = clips[i];
    vid.style.filter = img.style.filter = (FILTERS[c.filter || 0] || "") + ` brightness(${1 + (c.br || 0)}) contrast(${c.ct || 1}) saturate(${c.sat || 1})`;
    if (c.video) { img.style.display = "none"; vid.style.display = "block"; vid.src = safeUrl(c.path); vid.playbackRate = c.speed || 1; vid.volume = Math.min(1, c.vol ?? 1);
      vid.onloadedmetadata = () => { try { vid.currentTime = ((c.in || 0) + off * (c.speed || 1)) / 1000; } catch (e) {} if (playing) vid.play().catch(() => {}); }; }
    else { vid.pause(); vid.style.display = "none"; img.style.display = "block"; img.src = safeUrl(c.path); }
  }
  function frame(now) {
    const dt = now - last; last = now; if (playing && !document.hidden) t += dt;
    if (t >= total) { t = 0; idx = -1; audStarted = false; if (aud) { aud.pause(); aud.currentTime = (audio.in || 0) / 1000; } }
    let i = starts.findIndex((s, k) => t >= s && t < s + durs[k]); if (i < 0) i = 0; if (i !== idx) show(i, t - starts[i]);
    layers.forEach((l, k) => { els[k].style.display = t >= (l.start || 0) && t <= (l.end ?? total) ? "block" : "none"; els[k].style.fontSize = box.clientWidth * (l.size || .08) + "px"; });
    if (aud && playing && !audStarted && t >= (audio.start || 0)) { audStarted = true; aud.currentTime = (audio.in || 0) / 1000; aud.play().catch(() => {}); }
    raf = requestAnimationFrame(frame);
  }
  box.onclick = () => { if (muted) { muted = false; applyMute(); return; } playing = !playing; if (playing) { vid.play().catch(() => {}); aud?.play().catch(() => {}); } else { vid.pause(); aud?.pause(); } };
  applyMute(); raf = requestAnimationFrame(frame);
  return { destroy() { cancelAnimationFrame(raf); vid.pause(); aud?.pause(); } };
}

// ---------------- reels (feed) ----------------
const ps = (d) => { try { return JSON.parse(d.project || "{}"); } catch (e) { return {}; } };
function reelHtml(d) {
  const p = d.data ? d.data() : d; const id = d.id;
  return `<div class="reel" data-id="${id}" data-uid="${esc(p.uid)}" style="position:relative"><div class="box"><div class="st"><div class="poster" style="${safeUrl(p.cover) ? `background-image:url('${safeUrl(p.cover)}')` : ""}">▶</div></div>
    <div class="cap"><a href="/u/${esc(p.username)}" data-link><b>@${esc(p.username)}</b></a>${p.seriesTitle ? ` <span class="dim">· ${esc(p.seriesTitle)} ep ${p.episodeNo || 1}</span>` : ""}<div>${linkify(p.caption || "")}</div><small>♫ ${esc(p.music || "Original sound")}</small></div></div>
    <div class="rail"><a href="/u/${esc(p.username)}" data-link>${avatar("", p.username)}</a>
      <button data-a="like"><span class="ic">❤</span><span class="n">${p.likesCount || 0}</span></button>
      <button data-a="cm"><span class="ic">💬</span><span>${p.commentsCount || 0}</span></button>
      <button data-a="share"><span class="ic">🔗</span><span>Share</span></button>
      <a href="${appLink("/v/" + id)}"><button><span class="ic">📱</span><span>App</span></button></a></div></div>`;
}
function mountReels(docs) {
  if (reelIO) reelIO.disconnect();
  view.innerHTML = `<div class="reels" id="reels">${docs.map(reelHtml).join("")}</div>`;
  const by = Object.fromEntries(docs.map((d) => [d.id, d]));
  const mount = (it) => { if (it._pl) return; const st = it.querySelector(".st"); it._pl = mountPlayer(st, ps(by[it.dataset.id].data ? by[it.dataset.id].data() : by[it.dataset.id])); };
  const unmount = (it) => { if (it._pl) { it._pl.destroy(); it._pl = null; const p = by[it.dataset.id].data ? by[it.dataset.id].data() : by[it.dataset.id]; it.querySelector(".st").className = "st"; it.querySelector(".st").innerHTML = `<div class="poster" style="${safeUrl(p.cover) ? `background-image:url('${safeUrl(p.cover)}')` : ""}">▶</div>`; } };
  reelIO = new IntersectionObserver((es) => es.forEach(async (en) => {
    const it = en.target;
    if (en.isIntersecting && en.intersectionRatio > 0.6) {
      if (S.autoplay) mount(it);
      if (canRead() && !it._lk) { it._lk = 1; try { if ((await getDoc(doc(db, "posts", it.dataset.id, "likes", me.uid))).exists()) it.querySelector('[data-a="like"]').classList.add("on"); } catch (e) {} }
    } else unmount(it);
  }), { root: $("#reels"), threshold: [0, .6] });
  document.querySelectorAll(".reel").forEach((it) => reelIO.observe(it));
  $("#reels").addEventListener("click", async (e) => {
    const it = e.target.closest(".reel"); if (!it) return;
    if (e.target.closest(".poster")) return mount(it);
    const btn = e.target.closest("button[data-a]"); if (!btn) return;
    const id = it.dataset.id, a = btn.dataset.a;
    if (a === "share") { navigator.clipboard?.writeText(location.origin + "/v/" + id); btn.querySelector("span:last-child").textContent = "Copied"; return; }
    if (!canRead()) return authModal();
    if (a === "cm") return openComments(id, it.dataset.uid);
    if (a === "like") {
      const ref = doc(db, "posts", id, "likes", me.uid), liked = btn.classList.contains("on"), b = writeBatch(db);
      if (liked) b.delete(ref); else b.set(ref, { at: serverTimestamp() });
      b.update(doc(db, "posts", id), { likesCount: increment(liked ? -1 : 1) });
      try { await b.commit(); btn.classList.toggle("on"); const n = btn.querySelector(".n"); n.textContent = Number(n.textContent) + (liked ? -1 : 1); } catch (err) {}
    }
  });
}

async function openComments(id, ownerUid) {
  document.querySelector(".sheet")?.remove();
  const sh = document.createElement("div"); sh.className = "sheet";
  sh.innerHTML = `<div class="row" style="justify-content:space-between"><h3 style="margin:0">Comments</h3><button id="cx" style="font-size:22px">✕</button></div><div id="cl"><p class="dim">Loading...</p></div><div id="cf" style="margin-top:12px"></div>`;
  document.body.append(sh); $("#cx").onclick = () => sh.remove();
  const load = async () => {
    const s = await getDocs(query(collection(db, "posts", id, "comments"), orderBy("createdAt"), limit(100)));
    $("#cl").innerHTML = s.docs.map((d) => {
      const c = d.data(), m = safeUrl(c.media); let media = "";
      if (c.media && String(c.media).startsWith("anim:")) media = `<span class="an">${esc(String(c.media).split(":")[1] || "✨")}</span>`;
      else if (m && c.mediaKind === "video") media = `<video src="${m}" autoplay muted loop playsinline></video>`; else if (m) media = `<img src="${m}" alt="">`;
      return `<div class="cm"><div><b>@${esc(c.username)}</b> <small class="dim">${ago(c.createdAt?.toDate())}</small><div>${linkify(c.text || "")}</div>${media}${c.uid === me.uid || ownerUid === me.uid ? `<button class="dim" data-del="${d.id}" style="font-size:12px">Delete</button>` : ""}</div></div>`;
    }).join("") || `<p class="dim">No comments yet.</p>`;
    $("#cl").querySelectorAll("[data-del]").forEach((b) => (b.onclick = async () => { const w = writeBatch(db); w.delete(doc(db, "posts", id, "comments", b.dataset.del)); w.update(doc(db, "posts", id), { commentsCount: increment(-1) }); try { await w.commit(); load(); } catch (e) {} }));
  };
  await load();
  $("#cf").innerHTML = myProfile ? `<input class="tx" id="ct" placeholder="Add a comment..." maxlength="1000"><button class="btn small" id="cs">Send</button> <small class="dim">Photos, GIFs and videos: use the app</small>` : `<p class="dim">Choose a username to comment.</p>`;
  $("#cs")?.addEventListener("click", async () => {
    const text = $("#ct").value.trim(); if (!text) return;
    const b = writeBatch(db); b.set(doc(collection(db, "posts", id, "comments")), { uid: me.uid, username: myProfile.username, text, createdAt: serverTimestamp() }); b.update(doc(db, "posts", id), { commentsCount: increment(1) });
    try { await b.commit(); $("#ct").value = ""; load(); } catch (e) {}
  });
}

const card = (d) => { const p = d.data ? d.data() : d; return `<a class="card" href="/v/${d.id}" data-link><div class="cv" style="${safeUrl(p.cover) ? `background-image:url('${safeUrl(p.cover)}')` : ""}"></div><div class="in"><b>@${esc(p.username)}</b><small>${esc((p.caption || "").slice(0, 70))}</small><br><small>❤ ${p.likesCount || 0} · 💬 ${p.commentsCount || 0}</small></div></a>`; };
const needSign = (t) => { view.innerHTML = `<div class="hero"><h1>${t}</h1><p>Sign in with your Twirlly account to see it.</p><button class="btn" id="hi">Sign in or create an account</button></div>`; $("#hi").onclick = authModal; };
const notBlocked = (d) => !(APP?.blocked || []).includes((d.data ? d.data() : d).username);

// ---------------- pages ----------------
async function homePage(following) {
  if (!canRead()) return needSign("Create. Edit. Share.");
  view.innerHTML = `<p class="dim pad">Loading...</p>`; await loadAppState();
  try {
    let docs = [];
    if (following) {
      const f = await getDocs(query(collection(db, "follows"), where("follower", "==", me.uid), limit(60)));
      const ids = f.docs.map((d) => d.data().following);
      for (let i = 0; i < ids.length; i += 10) { const s = await getDocs(query(collection(db, "posts"), where("uid", "in", ids.slice(i, i + 10)), limit(30))); docs = docs.concat(s.docs); }
      docs.sort((a, b) => (b.data().createdAt?.seconds || 0) - (a.data().createdAt?.seconds || 0));
    } else docs = (await getDocs(query(collection(db, "posts"), orderBy("createdAt", "desc"), limit(40)))).docs;
    docs = docs.filter(notBlocked);
    if (!docs.length) { view.innerHTML = `<div class="hero"><p>${following ? "Follow people to see their posts here." : "No posts yet."}</p></div>`; return; }
    mountReels(docs);
  } catch (e) { view.innerHTML = `<p class="err pad">Could not load the feed.</p>`; }
}

async function discoverPage() {
  if (!canRead()) return needSign("Discover");
  view.innerHTML = `<p class="dim pad">Loading...</p>`;
  try {
    const docs = (await getDocs(query(collection(db, "posts"), orderBy("createdAt", "desc"), limit(60)))).docs.filter(notBlocked);
    const tags = {}; docs.forEach((d) => (String(d.data().caption || "").match(/#\w+/g) || []).forEach((t) => (tags[t.toLowerCase()] = (tags[t.toLowerCase()] || 0) + 1)));
    const top = Object.entries(tags).sort((a, b) => b[1] - a[1]).slice(0, 12);
    const people = [...new Map(docs.map((d) => [d.data().username, d.data().uid])).entries()].slice(0, 14);
    view.innerHTML = `<div class="pad"><h2 style="margin-top:0">Discover</h2>
      <div class="row">${top.map(([t, n]) => `<button class="btn ghost small" data-tag="${esc(t)}">${esc(t)} · ${n}</button>`).join("") || `<span class="dim">No hashtags yet</span>`}</div>
      <h3>Creators</h3><div class="row">${people.map(([u]) => `<a href="/u/${esc(u)}" data-link class="row">${avatar("", u)}<span>@${esc(u)}</span></a>`).join("")}</div>
      <h3>New videos</h3><div class="grid" id="dg">${docs.map(card).join("")}</div></div>`;
    document.querySelectorAll("[data-tag]").forEach((b) => (b.onclick = () => { $("#dg").innerHTML = docs.filter((d) => String(d.data().caption || "").toLowerCase().includes(b.dataset.tag)).map(card).join("") || `<p class="dim">Nothing</p>`; }));
  } catch (e) { view.innerHTML = `<p class="err pad">Could not load.</p>`; }
}

async function libraryPage(tab = "liked") {
  if (!canRead()) return needSign("Your library");
  view.innerHTML = `<p class="dim pad">Loading your data from the app...</p>`;
  const A = await loadAppState();
  if (!A) { view.innerHTML = `<div class="hero"><h1>No app data yet</h1><p>Open the Twirlly app while signed in. Your data is saved to your account and shows here.</p><a class="btn" href="${appLink("/")}">Open the app</a></div>`; return; }
  const vids = A.videos || [];
  const fetchPosts = async (ids) => { const out = []; for (const cid of ids.slice(0, 40)) { try { const d = await getDoc(doc(db, "posts", cid)); if (d.exists()) out.push(d); } catch (e) {} } return out; };
  let body = "";
  if (tab === "liked") { const d = await fetchPosts(vids.filter((v) => v.liked && v.cid).map((v) => v.cid)); body = d.length ? `<div class="grid">${d.map(card).join("")}</div>` : `<p class="dim">Posts you like appear here.</p>`; }
  else if (tab === "saved") { const d = await fetchPosts(vids.filter((v) => v.saved && v.cid).map((v) => v.cid)); body = d.length ? `<div class="grid">${d.map(card).join("")}</div>` : `<p class="dim">Saved posts appear here.</p>`; }
  else if (tab === "playlists") {
    const pl = A.playlists || {}; const byId = Object.fromEntries(vids.map((v) => [v.id, v]));
    body = Object.keys(pl).length ? (await Promise.all(Object.entries(pl).map(async ([n, ids]) => { const d = await fetchPosts(ids.map((i) => byId[i]?.cid).filter(Boolean)); return `<h3>${esc(n)} <small class="dim">${ids.length}</small></h3>${d.length ? `<div class="grid">${d.map(card).join("")}</div>` : `<p class="dim">Videos in this playlist are on your phone.</p>`}`; }))).join("") : `<p class="dim">No playlists yet. Make them in the app.</p>`;
  } else if (tab === "following") {
    body = (A.following || []).length ? `<div class="row">${A.following.map((u) => `<a class="row btn ghost small" href="/u/${esc(u)}" data-link>@${esc(u)}</a>`).join("")}</div>` : `<p class="dim">You follow nobody yet.</p>`;
  } else if (tab === "activity") {
    body = (A.events || []).slice(0, 60).map((e) => `<div class="line"><span>${esc(e.x)}</span><small class="dim">${ago(new Date(e.t))}</small></div>`).join("") || `<p class="dim">No activity yet.</p>`;
  } else if (tab === "blocked") {
    body = (A.blocked || []).length ? A.blocked.map((u) => `<div class="line">@${esc(u)}</div>`).join("") + `<p class="dim">Unblock people in the app.</p>` : `<p class="dim">You have not blocked anyone.</p>`;
  }
  const tabs = [["liked", "Liked"], ["saved", "Saved"], ["playlists", "Playlists"], ["following", "Following"], ["activity", "Activity"], ["blocked", "Blocked"]];
  view.innerHTML = `<div class="pad"><h2 style="margin-top:0">Library</h2><div class="tabs" style="overflow:auto">${tabs.map(([k, n]) => `<button class="${k === tab ? "on" : ""}" data-t="${k}">${n}</button>`).join("")}</div>${body}<p class="dim" style="font-size:12px">This is your data from the app. Drafts and local videos stay on your phone.</p></div>`;
  view.querySelectorAll(".tabs button").forEach((b) => (b.onclick = () => libraryPage(b.dataset.t)));
}

async function rewardsPage() {
  if (!canRead()) return needSign("Rewards");
  const A = await loadAppState();
  if (!A) return libraryPage();
  const st = A.settings || {}, vids = A.videos || [], mine = vids.filter((v) => v.local);
  const likesGot = mine.reduce((a, v) => a + (v.likes || 0), 0), cms = mine.reduce((a, v) => a + (v.comments || []).length, 0);
  const xp = mine.length * 30 + likesGot + cms * 3 + (st.streak || 0) * 10, level = 1 + Math.floor(Math.sqrt(xp / 50)), next = level * level * 50, base = (level - 1) ** 2 * 50;
  const ev = A.events || [], wk = 7 * 864e5, cnt = (ty) => ev.filter((e) => e.ty === ty && Date.now() - e.t < wk).length;
  const ch = [["Post 3 times", cnt(6), 3], ["Like 10 posts", cnt(1), 10], ["Write 3 comments", cnt(2), 3], ["Follow 2 creators", cnt(5), 2]];
  const badges = [["🎬", "First post", mine.length >= 1], ["✨", "Creator", mine.length >= 10], ["🎭", "Drama maker", mine.some((v) => v.ser)], ["🔥", "On fire", (st.best || 0) >= 7], ["🤝", "Friendly", (A.following || []).length >= 3], ["❤️", "Fan", vids.filter((v) => v.liked).length >= 10], ["🔖", "Collector", vids.filter((v) => v.saved).length >= 5], ["⭐", "Premium", wallet.premium || st.prem]];
  const wl = A.wlog || {}, days = [...Array(7)].map((_, i) => { const d = new Date(Date.now() - (6 - i) * 864e5); const k = d.toISOString().slice(0, 10); return [k.slice(5), wl[k] || 0]; });
  const mx = Math.max(60, ...days.map((d) => d[1]));
  view.innerHTML = `<div class="pad"><h2 style="margin-top:0">Rewards</h2>
    <div class="set"><div class="line"><div><b style="font-size:22px">Level ${level}</b><br><span class="dim">${xp} of ${next} XP</span></div><div style="font-size:22px">🔥 ${st.streak || 0} day streak</div></div>
      <div style="height:8px;background:var(--card2);border-radius:9px;margin:8px 0 14px"><div style="height:8px;width:${Math.min(100, ((xp - base) / (next - base)) * 100)}%;background:var(--grad);border-radius:9px"></div></div></div>
    <div class="set"><h3>This week</h3>${ch.map(([n, h, g]) => `<div class="line"><span>${h >= g ? "✅ " : ""}${n}</span><span class="dim">${Math.min(h, g)}/${g}</span></div>`).join("")}</div>
    <div class="set"><h3>Badges</h3><div class="row" style="padding:10px 0">${badges.map(([i, n, e]) => `<span class="btn small ${e ? "" : "ghost"}" style="${e ? "" : "opacity:.5"}">${e ? i : "🔒"} ${n}</span>`).join("")}</div></div>
    <div class="set"><h3>Screen time (last 7 days)</h3><div style="display:flex;gap:10px;align-items:flex-end;height:140px;padding:10px 0">${days.map(([k, s]) => `<div style="flex:1;text-align:center"><div style="height:${Math.max(4, (s / mx) * 100)}px;background:var(--grad);border-radius:8px"></div><small class="dim">${k}</small><br><small>${Math.round(s / 60)}m</small></div>`).join("")}</div></div></div>`;
}

async function userByName(name) {
  const n = await getDoc(doc(db, "usernames", name.toLowerCase())); if (!n.exists()) return null;
  const u = await getDoc(doc(db, "users", n.data().uid)); return u.exists() ? { id: u.id, ...u.data() } : null;
}
async function profilePage(name) {
  view.innerHTML = `<p class="dim pad">Loading...</p>`;
  let u = null; try { u = await userByName(name); } catch (e) {}
  if (!u) { view.innerHTML = `<div class="hero"><h1>Account not found</h1></div>`; return; }
  let counts = "", posts = ""; const isMe = me && u.id === me.uid;
  if (canRead()) {
    try {
      const f1 = (await getCountFromServer(query(collection(db, "follows"), where("following", "==", u.id)))).data().count, f2 = (await getCountFromServer(query(collection(db, "follows"), where("follower", "==", u.id)))).data().count;
      counts = `<b>${f1}</b> followers · <b>${f2}</b> following`;
      const docs = (await getDocs(query(collection(db, "posts"), where("uid", "==", u.id), limit(60)))).docs.sort((a, b) => (b.data().createdAt?.seconds || 0) - (a.data().createdAt?.seconds || 0));
      posts = docs.length ? `<div class="grid">${docs.map(card).join("")}</div>` : `<p class="dim">No posts yet.</p>`;
    } catch (e) { posts = `<p class="err">Could not load posts.</p>`; }
  } else posts = `<p class="dim">Sign in to see posts.</p>`;
  view.innerHTML = `<div class="banner" style="${safeUrl(u.bannerUrl) ? `background-image:url('${safeUrl(u.bannerUrl)}')` : ""}"></div>
    <div class="pf">${avatar(u.avatarUrl, u.username)}<div style="flex:1"><h2 style="margin:0">${esc(u.displayName || u.username)}${u.verified ? `<span class="badge">✔</span>` : ""}</h2><span class="dim">@${esc(u.username)}</span></div>
      ${isMe ? `<a class="btn ghost small" href="/settings" data-link>Edit profile</a>` : canRead() ? `<button class="btn small" id="fl">Follow</button>` : ""}<button class="btn ghost small" id="sh">Share</button></div>
    <p style="margin:0 18px 8px">${linkify(u.bio || "")}</p><p class="dim" style="margin:0 18px 16px">${counts}</p><div class="pad">${posts}</div>`;
  $("#sh").onclick = () => { navigator.clipboard?.writeText(location.href); $("#sh").textContent = "Copied"; };
  if (!isMe && canRead()) {
    const ref = doc(db, "follows", me.uid + "_" + u.id); let on = (await getDoc(ref)).exists();
    const paint = () => { $("#fl").textContent = on ? "Following" : "Follow"; $("#fl").className = "btn small" + (on ? " ghost" : ""); }; paint();
    $("#fl").onclick = async () => { try { if (on) await writeBatch(db).delete(ref).commit(); else await writeBatch(db).set(ref, { follower: me.uid, following: u.id, at: serverTimestamp() }).commit(); on = !on; paint(); } catch (e) {} };
  }
}

async function postPage(id) {
  view.innerHTML = `<p class="dim pad">Loading...</p>`;
  let snap = null; try { snap = await getDoc(doc(db, "posts", id)); } catch (e) {}
  if (!snap || !snap.exists()) { view.innerHTML = `<div class="hero"><h1>Post not found</h1><p>It may have been deleted.</p></div>`; return; }
  const p = snap.data();
  view.innerHTML = `<div class="post"><div style="height:min(76dvh,720px);aspect-ratio:9/16;max-width:100%;margin:auto"><div class="st" id="stage"></div></div><div>
    <div class="row"><a href="/u/${esc(p.username)}" data-link class="row">${avatar("", p.username)}<b>@${esc(p.username)}</b></a><span class="dim">${esc(p.seriesTitle ? "· " + p.seriesTitle + " ep " + (p.episodeNo || 1) : "")}</span></div>
    <p>${linkify(p.caption || "")}</p><p class="dim">♫ ${esc(p.music || "Original sound")}</p>
    <div class="row"><button class="btn ghost small" id="like">❤ <span id="lc">${p.likesCount || 0}</span></button><button class="btn ghost small" id="cm">💬 ${p.commentsCount || 0}</button><button class="btn ghost small" id="share">Copy link</button><a class="btn small" href="${appLink("/v/" + id)}">Open in the app</a></div>
    <p class="dim" style="font-size:13px">Create, edit and go LIVE in the Twirlly app.</p></div></div>`;
  player = mountPlayer($("#stage"), ps(p));
  $("#share").onclick = () => { navigator.clipboard?.writeText(location.href); $("#share").textContent = "Copied"; };
  if (!canRead()) { $("#like").onclick = $("#cm").onclick = authModal; return; }
  $("#cm").onclick = () => openComments(id, p.uid);
  const likeRef = doc(db, "posts", id, "likes", me.uid); let liked = (await getDoc(likeRef)).exists();
  const paint = () => ($("#like").style.background = liked ? "var(--a1)" : ""); paint();
  $("#like").onclick = async () => { const b = writeBatch(db); if (liked) b.delete(likeRef); else b.set(likeRef, { at: serverTimestamp() }); b.update(doc(db, "posts", id), { likesCount: increment(liked ? -1 : 1) }); try { await b.commit(); liked = !liked; $("#lc").textContent = Number($("#lc").textContent) + (liked ? 1 : -1); paint(); } catch (e) {} };
}

// ---------------- settings ----------------
async function settingsPage() {
  if (!canRead()) return needSign("Settings");
  const A = await loadAppState(); const st = A?.settings || {};
  const sw = (id, on) => `<span class="sw ${on ? "on" : ""}" id="${id}"></span>`;
  const created = myProfile?.createdAt?.toDate?.();
  view.innerHTML = `<div class="pad"><h2 style="margin-top:0">Settings</h2>
    <div class="set"><h3>Look</h3>
      <div class="line"><span>Theme</span><select class="tx" id="th" style="width:auto;margin:0"><option value="auto">Auto</option><option value="dark">Dark</option><option value="light">Light</option></select></div>
      <div class="line"><span>Accent colour ${wallet.premium ? "" : `<small class="dim">(Premium for more)</small>`}</span><div class="dots">${ACCENTS.map((c, i) => `<button class="dot ${S.accent === i ? "on" : ""}" data-ac="${i}" style="background:${c}" title="${ANAMES[i]}${i >= 2 && !wallet.premium ? " (Premium)" : ""}">${i >= 2 && !wallet.premium ? "🔒" : ""}</button>`).join("")}</div></div>
      <div class="line"><span>Autoplay videos</span>${sw("ap", S.autoplay)}</div></div>
    <div class="set"><h3>Profile</h3>
      <input class="tx" id="dn" placeholder="Name" maxlength="40" value="${esc(myProfile?.displayName || "")}">
      <input class="tx" id="un" placeholder="username" maxlength="24" value="${esc(myProfile?.username || "")}">
      <textarea class="tx" id="bi" placeholder="Bio" maxlength="200" rows="3">${esc(myProfile?.bio || "")}</textarea>
      <div id="pm" class="err"></div><p class="dim" style="font-size:12px">Name and username can change once every 7 days. Pictures are changed in the app.</p><button class="btn small" id="ps">Save profile</button><div style="height:10px"></div></div>
    <div class="set"><h3>Your account</h3>
      <div class="line"><span>Email</span><span class="dim">${esc(me.email || "")}</span></div>
      <div class="line"><span>Coins</span><span>🪙 ${wallet.coins} <small class="dim">buy in the app</small></span></div>
      <div class="line"><span>Premium</span><span>${wallet.premium ? "⭐ Active" : "Not active"}</span></div>
      ${created ? `<div class="line"><span>Member since</span><span class="dim">${created.toLocaleDateString()}</span></div>` : ""}</div>
    <div class="set"><h3>From your phone (read only)</h3>${A ? `
      <div class="line"><span>Break reminder</span><span class="dim">${st.brk ? st.brk + " h" : "Off"}</span></div>
      <div class="line"><span>Bedtime mode</span><span class="dim">${st.bed ? `${st.bedS}:00 to ${st.bedE}:00` : "Off"}</span></div>
      <div class="line"><span>Kids mode</span><span class="dim">${st.kids ? "On" : "Off"}</span></div>
      <div class="line"><span>Push notifications</span><span class="dim">${st.notif ? "On" : "Off"}</span></div>
      <div class="line"><span>Private account</span><span class="dim">${A.profile?.private ? "Yes" : "No"}</span></div>
      <p class="dim" style="font-size:12px">Change these in the Twirlly app.</p>` : `<p class="dim">Open the app once while signed in.</p>`}</div>
    <div class="set"><h3>More</h3><div class="line"><a href="/privacy" data-link>Privacy policy</a></div><div class="line"><a href="/terms" data-link>Terms of service</a></div><div class="line"><a href="/delete-account" data-link>Delete my account</a></div><div class="line"><a href="/support" data-link>Support</a></div>
      <div class="line"><button class="btn ghost small" id="so">Sign out</button></div></div></div>`;
  $("#th").value = S.theme;
  $("#th").onchange = (e) => { S.theme = e.target.value; store.set("theme", S.theme); applyLook(); };
  view.querySelectorAll("[data-ac]").forEach((b) => (b.onclick = () => { const i = Number(b.dataset.ac); if (i >= 2 && !wallet.premium) return; S.accent = i; store.set("accent", i); applyLook(); settingsPage(); }));
  $("#ap").onclick = () => { S.autoplay = !S.autoplay; store.set("autoplay", S.autoplay); $("#ap").classList.toggle("on", S.autoplay); };
  $("#so").onclick = () => signOut(auth);
  $("#ps").onclick = async () => {
    const dn = $("#dn").value.trim(), un = $("#un").value.trim().toLowerCase(), bi = $("#bi").value.trim(), old = myProfile, wk = 7 * 864e5;
    const cool = (f) => old?.[f]?.toDate && Date.now() - old[f].toDate().getTime() < wk;
    if (!/^[a-z0-9_.]{3,24}$/.test(un)) return ($("#pm").textContent = "Username must be 3 to 24 letters, numbers, _ or .");
    const nameChanged = dn !== old.displayName, userChanged = un !== old.username;
    if (nameChanged && cool("nameChangedAt")) return ($("#pm").textContent = "You can change your name again 7 days after the last change.");
    if (userChanged && cool("usernameChangedAt")) return ($("#pm").textContent = "You can change your username again 7 days after the last change.");
    try {
      if (userChanged && (await getDoc(doc(db, "usernames", un))).exists()) return ($("#pm").textContent = "That username is already taken.");
      const b = writeBatch(db), data = { bio: bi, updatedAt: serverTimestamp() };
      if (nameChanged) { data.displayName = dn; data.nameChangedAt = serverTimestamp(); }
      if (userChanged) { data.username = un; data.usernameChangedAt = serverTimestamp(); b.set(doc(db, "usernames", un), { uid: me.uid }); b.delete(doc(db, "usernames", old.username)); }
      b.update(doc(db, "users", me.uid), data); await b.commit();
      $("#pm").className = "ok"; $("#pm").textContent = "Saved."; await boot(me, true);
    } catch (e) { $("#pm").className = "err"; $("#pm").textContent = "Could not save. Try again later."; }
  };
}

// ---------------- pages needed by Google Play ----------------
const LEGAL = {
  privacy: ["Privacy policy", `<p>Twirlly and Twali are made by the Twirlly team. Contact: ${SUPPORT}.</p>
<h2>What we store</h2><p>Your email and sign-in method (Google or email and password, handled by Google Firebase Authentication; we never see your password). Your name, username, bio and profile pictures. Your posts, drafts, stories, playlists, comments, likes, follows, settings, coins and Premium status, in your own private space online and on your phone. The kids-mode PIN is stored only as a salted, scrambled value.</p>
<h2>Where and how</h2><p>Data is kept with Google Firebase (Google Cloud), encrypted in transit and at rest. Security rules let only you read your private data. Other signed-in people can see your name, username, bio, picture and posts. We use no advertising or tracking tools and do not sell data.</p>
<h2>Your control</h2><p>Edit your profile, export your data and delete your account in the app (Settings). Deleting removes your account, username, profile and everything saved online. See <a href="/delete-account" data-link>delete account</a>.</p>
<h2>Children</h2><p>Not for children under 13.</p><h2>Changes</h2><p>We may update this policy; the latest version is on this page.</p>`],
  terms: ["Terms of service", `<p>By using Twirlly or Twali you agree to these terms. You must be 13 or older.</p><h2>Your content</h2><p>You own what you post and are responsible for having the right to use it. Do not post illegal, hateful, harassing, violent or sexual content involving minors, or other people's work without permission.</p>
<h2>Use</h2><p>Personal use only. Do not copy, reverse engineer or attack the service. We may remove content or accounts that break these rules.</p><h2>Premium and coins</h2><p>Payments are handled by Google Play and checked by our server. Refunds follow Google Play rules.</p>
<h2>No warranty</h2><p>The service is provided as is. To the extent allowed by law we are not liable for indirect losses.</p><p>Contact: ${SUPPORT}</p>`],
  "delete-account": ["Delete your account", `<p>You can delete your Twirlly / Twali account and all data saved online:</p><ol><li>Open the Twirlly app, go to <b>Settings &gt; Delete my account</b>, and confirm with your password or Google account.</li><li>Or email <a href="mailto:${SUPPORT}?subject=Delete%20my%20Twirlly%20account">${SUPPORT}</a> from the email address of your account with the subject "Delete my Twirlly account". We confirm and delete it.</li></ol>
<p>What is deleted: your account, username, profile, posts, comments, likes, follows, drafts, settings and saved data. Purchase records may be kept as required by law.</p>`],
  support: ["Support", `<p>Questions, problems or feedback? Email <a href="mailto:${SUPPORT}">${SUPPORT}</a>.</p><p>To report a post or user, use <b>Share &gt; Report</b> in the app.</p>`]
};
function legalPage(k) { const [t, h] = LEGAL[k]; view.innerHTML = `<div class="legal"><h1>${t}</h1>${h}</div>`; document.title = t + " - Twali"; }

// ---------------- routing ----------------
function route() {
  player?.destroy(); player = null; reelIO?.disconnect(); document.querySelector(".sheet")?.remove(); window.scrollTo(0, 0); renderChrome();
  document.title = "Twali - the web home of Twirlly";
  const parts = location.pathname.split("/").filter(Boolean), p0 = parts[0] || "";
  if (p0 === "v" && parts[1]) return postPage(parts[1]);
  if (p0 === "u" && parts[1]) return profilePage(decodeURIComponent(parts[1]));
  if (p0 === "following") return homePage(true);
  if (p0 === "discover") return discoverPage();
  if (p0 === "library") return libraryPage();
  if (p0 === "rewards") return rewardsPage();
  if (p0 === "settings") return settingsPage();
  if (LEGAL[p0]) return legalPage(p0);
  return homePage(false);
}
document.addEventListener("click", (e) => { const a = e.target.closest("a[data-link]"); if (a && a.origin === location.origin) { e.preventDefault(); history.pushState({}, "", a.pathname); route(); } });
window.addEventListener("popstate", route);

async function boot(user, quiet) {
  me = user; myProfile = null; APP = null;
  if (user && !needsVerify()) { try { const d = await getDoc(doc(db, "users", user.uid)); myProfile = d.exists() ? d.data() : null; } catch (e) {} await loadWallet(); }
  if (!quiet) { if (me && needsVerify()) verifyModal(); else if (me && !myProfile) onboardModal(); }
  route();
}
appBanner();
onAuthStateChanged(auth, (u) => boot(u));
// Twali is a website: remove any old installed copy so the real Twirlly app is the one to install
if ("serviceWorker" in navigator) navigator.serviceWorker.getRegistrations().then((rs) => rs.forEach((r) => r.unregister())).catch(() => {});
