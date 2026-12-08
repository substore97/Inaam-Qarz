// Urdu Novels – Cloudflare Worker
// Kitabein Cloudflare R2 bucket me rakhta hai, readers ko deta hai,
// aur admin panel ke upload / edit / delete sambhalta hai.
//
// Settings (Worker → Settings → Variables and Secrets / Bindings):
//   BOOKS       = R2 bucket binding
//   ADMIN_USER  = admin ka username   (Secret)
//   ADMIN_PASS  = admin ka password   (Secret)

const KEY_RE = /^(pdfs|covers)\/[A-Za-z0-9._-]{1,120}$/;
const ID_RE = /^[A-Za-z0-9._-]{1,80}$/;
const CATALOG = "catalog.json";

const json = (obj, status = 200, headers = {}) =>
  new Response(JSON.stringify(obj), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", ...headers },
  });

async function digest(text) {
  return new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text)));
}

// Compares without leaking how many characters were right.
async function same(a, b) {
  const [x, y] = await Promise.all([digest(a), digest(b)]);
  let diff = 0;
  for (let i = 0; i < x.length; i++) diff |= x[i] ^ y[i];
  return diff === 0;
}

// Returns null when the request carries the right username + password,
// otherwise the error response. 5 wrong tries lock that internet address:
// 5 minutes, then 10, 20 ... up to 24 hours.
async function requireAdmin(request, env) {
  if (!env.ADMIN_USER || !env.ADMIN_PASS) return json({ error: "not_configured" }, 500);
  const ip = (request.headers.get("CF-Connecting-IP") || "unknown").replace(/[^0-9a-fA-F.:]/g, "_");
  const lockKey = `_auth/${ip}.json`;
  const saved = await env.BOOKS.get(lockKey);
  const lock = saved ? await saved.json().catch(() => ({})) : {};
  lock.fails = lock.fails || 0;
  lock.until = lock.until || 0;
  const now = Date.now();
  if (lock.until > now) return json({ error: "locked", minutes: Math.ceil((lock.until - now) / 60000) }, 429);

  let user = "";
  let pass = "";
  try {
    const raw = (request.headers.get("Authorization") || "").replace(/^Basic\s+/i, "");
    const text = new TextDecoder().decode(Uint8Array.from(atob(raw), (c) => c.charCodeAt(0)));
    const i = text.indexOf(":");
    if (i >= 0) {
      user = text.slice(0, i);
      pass = text.slice(i + 1);
    }
  } catch (e) {}

  const userOk = await same(user.trim().toLowerCase(), String(env.ADMIN_USER).trim().toLowerCase());
  const passOk = await same(pass, String(env.ADMIN_PASS));
  if (userOk && passOk) {
    if (saved) await env.BOOKS.delete(lockKey);
    return null;
  }
  lock.fails += 1;
  if (lock.fails >= 5) {
    const minutes = Math.min(5 * 2 ** Math.min(lock.fails - 5, 9), 1440);
    lock.until = now + minutes * 60000;
  }
  await env.BOOKS.put(lockKey, JSON.stringify(lock));
  if (lock.until > now) return json({ error: "locked", minutes: Math.ceil((lock.until - now) / 60000) }, 429);
  return json({ error: "bad_login" }, 401);
}

async function readCatalog(env) {
  const obj = await env.BOOKS.get(CATALOG);
  if (!obj) return { books: [] };
  try {
    const data = await obj.json();
    return Array.isArray(data.books) ? data : { books: [] };
  } catch (e) {
    return { books: [] };
  }
}

async function writeCatalog(env, catalog) {
  await env.BOOKS.put(CATALOG, JSON.stringify(catalog), {
    httpMetadata: { contentType: "application/json; charset=utf-8" },
  });
}

async function removeFiles(env, keys) {
  const list = keys.filter((k) => typeof k === "string" && KEY_RE.test(k));
  if (list.length) await env.BOOKS.delete(list);
}

async function serveCatalog(request, env) {
  const obj = await env.BOOKS.get(CATALOG, { onlyIf: request.headers });
  if (!obj) return json({ books: [] });
  const headers = {
    "content-type": "application/json; charset=utf-8",
    "cache-control": "no-cache",
    etag: obj.httpEtag,
  };
  if (!("body" in obj) || !obj.body) return new Response(null, { status: 304, headers });
  return new Response(obj.body, { headers });
}

async function serveFile(request, env, key) {
  if (!KEY_RE.test(key)) return json({ error: "not_found" }, 404);
  const obj = await env.BOOKS.get(key, { range: request.headers, onlyIf: request.headers });
  if (!obj) return json({ error: "not_found" }, 404);
  const headers = new Headers();
  obj.writeHttpMetadata(headers);
  headers.set("etag", obj.httpEtag);
  headers.set("accept-ranges", "bytes");
  // File names are never reused, so phones may keep them for a year.
  headers.set("cache-control", "public, max-age=31536000, immutable");
  if (!("body" in obj) || !obj.body) return new Response(null, { status: 304, headers });
  let status = 200;
  if (request.headers.has("range") && obj.range && obj.range.length !== undefined) {
    const start = obj.range.offset || 0;
    const end = start + obj.range.length - 1;
    headers.set("content-range", `bytes ${start}-${end}/${obj.size}`);
    headers.set("content-length", String(obj.range.length));
    status = 206;
  } else {
    headers.set("content-length", String(obj.size));
  }
  return new Response(obj.body, { status, headers });
}

async function admin(request, env, url) {
  const denied = await requireAdmin(request, env);
  if (denied) return denied;

  const path = url.pathname;
  const method = request.method;
  const key = url.searchParams.get("key") || "";

  if (path === "/admin/login" && method === "POST") {
    const catalog = await readCatalog(env);
    return json({ ok: true, count: catalog.books.length });
  }

  // Small files (covers)
  if (path === "/admin/upload" && method === "PUT") {
    if (!KEY_RE.test(key)) return json({ error: "bad_key" }, 400);
    await env.BOOKS.put(key, request.body, {
      httpMetadata: { contentType: request.headers.get("content-type") || "application/octet-stream" },
    });
    return json({ ok: true });
  }

  // Big files (PDFs) go up in pieces so any size works and a bad connection only repeats one piece.
  if (path.startsWith("/admin/mpu/")) {
    if (!KEY_RE.test(key)) return json({ error: "bad_key" }, 400);
    const step = path.slice("/admin/mpu/".length);
    if (step === "create" && method === "POST") {
      const upload = await env.BOOKS.createMultipartUpload(key, {
        httpMetadata: { contentType: "application/pdf" },
      });
      return json({ uploadId: upload.uploadId });
    }
    const uploadId = url.searchParams.get("uploadId") || "";
    if (!uploadId) return json({ error: "bad_upload" }, 400);
    const upload = env.BOOKS.resumeMultipartUpload(key, uploadId);
    if (step === "part" && method === "PUT") {
      const number = parseInt(url.searchParams.get("part") || "0", 10);
      if (!(number >= 1 && number <= 10000)) return json({ error: "bad_part" }, 400);
      const part = await upload.uploadPart(number, request.body);
      return json({ partNumber: part.partNumber, etag: part.etag });
    }
    if (step === "complete" && method === "POST") {
      const body = await request.json();
      await upload.complete(body.parts);
      return json({ ok: true });
    }
    if (step === "abort" && method === "POST") {
      await upload.abort().catch(() => {});
      return json({ ok: true });
    }
    return json({ error: "not_found" }, 404);
  }

  // Add a book, or change an existing one (same id).
  if (path === "/admin/book" && method === "POST") {
    const b = await request.json();
    const id = String(b.id || "");
    if (!ID_RE.test(id)) return json({ error: "bad_id" }, 400);
    const title = String(b.title || "").trim().slice(0, 300);
    if (!title) return json({ error: "bad_title" }, 400);
    const catalog = await readCatalog(env);
    const index = catalog.books.findIndex((x) => x.id === id);
    const old = index >= 0 ? catalog.books[index] : null;
    const book = {
      id,
      title,
      author: String(b.author || "").trim().slice(0, 200),
      pdf: old ? old.pdf : "",
      cover: old ? old.cover || "" : "",
      added: old ? old.added : Date.now(),
    };
    if (b.new) book.new = true;
    const oldFiles = [];
    if (b.pdf) {
      if (!KEY_RE.test(b.pdf)) return json({ error: "bad_key" }, 400);
      if (old && old.pdf !== b.pdf) oldFiles.push(old.pdf);
      book.pdf = b.pdf;
    }
    if (b.cover) {
      if (!KEY_RE.test(b.cover)) return json({ error: "bad_key" }, 400);
      if (old && old.cover && old.cover !== b.cover) oldFiles.push(old.cover);
      book.cover = b.cover;
    }
    if (!book.pdf) return json({ error: "no_pdf" }, 400);
    if (index >= 0) catalog.books[index] = book;
    else catalog.books.unshift(book); // newest first
    await writeCatalog(env, catalog);
    await removeFiles(env, oldFiles);
    return json({ ok: true, count: catalog.books.length });
  }

  if (path === "/admin/book" && method === "DELETE") {
    const id = url.searchParams.get("id") || "";
    const catalog = await readCatalog(env);
    const old = catalog.books.find((x) => x.id === id);
    if (old) {
      catalog.books = catalog.books.filter((x) => x.id !== id);
      await writeCatalog(env, catalog);
      await removeFiles(env, [old.pdf, old.cover]);
    }
    return json({ ok: true, count: catalog.books.length });
  }

  return json({ error: "not_found" }, 404);
}

const PRIVACY_HTML = `<!doctype html>
<html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Privacy Policy - ASH Urdu Novels</title>
<style>body{font-family:system-ui,sans-serif;max-width:760px;margin:0 auto;padding:24px 16px;line-height:1.6;color:#1b1b1b;background:#fff}
h1{color:#083B32}h2{color:#083B32;margin-top:28px}a{color:#0b6b5a}</style></head><body>
<h1>Privacy Policy &ndash; ASH Urdu Novels</h1>
<p><em>Last updated: 8 December 2026</em></p>
<p>This policy explains how the Android app &ldquo;ASH Urdu Novels&rdquo; (package com.ash.urdunovels) handles information.
Contact: <a href="mailto:substore97@gmail.com">substore97@gmail.com</a></p>
<h2>Information we collect</h2>
<p>The app does not require an account. We do not collect your name, email, phone number, contacts, photos or files.
Your reading progress (the last page of each book) and your language setting are stored only on your device.</p>
<h2>Advertising (Google AdMob)</h2>
<p>The app shows ads from Google AdMob. To show and measure ads, Google may collect and share information such as
your device&rsquo;s advertising ID, IP address (approximate location), app interactions, and crash and diagnostic data.
Users in the EEA, UK and Switzerland are asked for consent before personalised ads are shown.
Learn more: <a href="https://policies.google.com/technologies/partner-sites">How Google uses information from apps that use its services</a>.</p>
<p>You can reset or delete your advertising ID in your phone settings (Settings &rarr; Google &rarr; Ads, or Settings &rarr; Privacy &rarr; Ads).</p>
<h2>Books and internet</h2>
<p>Books are streamed from our server over an encrypted (HTTPS) connection. Our server, hosted on Cloudflare, receives standard
request data such as your IP address to deliver the files; we do not use it to identify you.
Opened books are kept temporarily in the app&rsquo;s private cache so they open faster; this cache is removed when you clear the app&rsquo;s data or uninstall it.</p>
<h2>Data security</h2>
<p>All data sent between the app and our server or Google is encrypted in transit.</p>
<h2>Children</h2>
<p>This app is not directed at children under 13 and we do not knowingly collect information from children.</p>
<h2>Your choices</h2>
<p>You can stop all collection by uninstalling the app. For any question or request, email
<a href="mailto:substore97@gmail.com">substore97@gmail.com</a>.</p>
<h2>Changes</h2>
<p>We may update this policy from time to time. Changes will be posted on this page.</p>
</body></html>`;

export default {
  async fetch(request, env) {
    try {
      const url = new URL(request.url);
      if (url.pathname === "/privacy") {
        return new Response(PRIVACY_HTML, {
          headers: { "content-type": "text/html; charset=utf-8", "cache-control": "public, max-age=3600" },
        });
      }
      if (!env.BOOKS) return json({ error: "not_configured" }, 500);
      if (url.pathname.startsWith("/admin/")) return await admin(request, env, url);
      if (request.method !== "GET" && request.method !== "HEAD") return json({ error: "not_found" }, 404);
      if (url.pathname === "/catalog") return await serveCatalog(request, env);
      if (url.pathname.startsWith("/file/")) {
        return await serveFile(request, env, decodeURIComponent(url.pathname.slice("/file/".length)));
      }
      if (url.pathname === "/") return json({ ok: true, service: "urdu-novels" });
      return json({ error: "not_found" }, 404);
    } catch (e) {
      return json({ error: "server", detail: String((e && e.message) || e) }, 500);
    }
  },
};
