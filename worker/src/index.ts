import PANEL from "../panel.html";

export interface Env {
  DB: D1Database;
  BOT_TOKEN: string;
  OWNER_CHAT_ID: string;
  INGEST_SECRET: string;
  WEBHOOK_SECRET: string;
  PANEL_KEY: string;
}

interface Cfg {
  url: string;
  capture: boolean;
  forward: boolean;
  lock: boolean;
  refresh: number;
  apps: string[];
  senders: string[];
  senderMode: "off" | "allow" | "block";
}

const HEAD = { "content-type": "application/json" };

const DEFAULTS: Cfg = {
  url: "https://cots.codro.me",
  capture: true,
  forward: true,
  lock: false,
  refresh: 300,
  apps: [],
  senders: [],
  senderMode: "off",
};

const json = (data: unknown, status = 200): Response =>
  new Response(JSON.stringify(data), { status, headers: HEAD });

const esc = (s: unknown): string =>
  String(s ?? "").replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");

const clip = (s: string, n: number): string => (s.length > n ? s.slice(0, n) + "…" : s);

const pad2 = (n: number): string => String(n).padStart(2, "0");

const hhmm = (ts: number): string => {
  const d = new Date(ts);
  return `${pad2(d.getDate())}/${pad2(d.getMonth() + 1)} ${pad2(d.getHours())}:${pad2(d.getMinutes())}`;
};

const LABELS: Record<string, string> = {
  sms: "SMS",
  "com.whatsapp": "WhatsApp",
  "com.whatsapp.w4b": "WhatsApp Biz",
  "org.telegram.messenger": "Telegram",
  "com.facebook.orca": "Messenger",
  "com.instagram.android": "Instagram",
  "com.google.android.apps.messaging": "Messages",
  "com.discord": "Discord",
  "com.viber.voip": "Viber",
  "com.snapchat.android": "Snapchat",
};

const label = (pkg: string): string =>
  LABELS[pkg] ?? (pkg.split(".").filter(Boolean).pop() || pkg);

async function tg(env: Env, method: string, body: Record<string, unknown>): Promise<any> {
  const r = await fetch(`https://api.telegram.org/bot${env.BOT_TOKEN}/${method}`, {
    method: "POST",
    headers: HEAD,
    body: JSON.stringify(body),
  });
  try {
    return await r.json();
  } catch {
    return { ok: false };
  }
}

const say = (
  env: Env,
  chatId: string,
  text: string,
  keyboard?: unknown,
): Promise<any> =>
  tg(env, "sendMessage", {
    chat_id: chatId,
    text,
    parse_mode: "HTML",
    disable_web_page_preview: true,
    ...(keyboard ? { reply_markup: keyboard } : {}),
  });

interface Row {
  id: number;
  hash: string;
  ts: number;
  source: string;
  pkg: string;
  sender: string;
  body: string;
  gid: string;
}

const card = (m: Row): string =>
  `<b>${esc(m.sender)}</b> · <i>${esc(label(m.pkg))}</i>\n` +
  `${esc(clip(m.body, 3400))}\n` +
  `<code>${hhmm(m.ts)}</code>`;

/* ---------- config ---------- */

const strList = (v: unknown): string[] =>
  Array.isArray(v)
    ? v.map((x) => String(x).trim()).filter((x) => x.length > 0).slice(0, 200)
    : [];

function normCfg(input: any, base: Cfg = DEFAULTS): Cfg {
  const o = input && typeof input === "object" ? input : {};
  const rawUrl = String(o.url ?? base.url).trim();
  const url = /^https?:\/\/\S+$/i.test(rawUrl) ? rawUrl : base.url;
  const mode = String(o.senderMode ?? base.senderMode);
  return {
    url,
    capture: o.capture === undefined ? base.capture : !!o.capture,
    forward: o.forward === undefined ? base.forward : !!o.forward,
    lock: o.lock === undefined ? base.lock : !!o.lock,
    refresh: Math.min(Math.max(Number(o.refresh ?? base.refresh) || base.refresh, 60), 3600),
    apps: o.apps === undefined ? base.apps : strList(o.apps),
    senders: o.senders === undefined ? base.senders : strList(o.senders),
    senderMode: mode === "allow" || mode === "block" ? mode : "off",
  };
}

async function loadCfg(env: Env): Promise<Cfg> {
  const row = await env.DB.prepare("SELECT v FROM settings WHERE k = 'cfg'").first<{ v: string }>();
  if (!row?.v) return { ...DEFAULTS };
  try {
    return normCfg(JSON.parse(row.v));
  } catch {
    return { ...DEFAULTS };
  }
}

async function saveCfg(env: Env, cfg: Cfg): Promise<void> {
  await env.DB.prepare("INSERT OR REPLACE INTO settings (k, v) VALUES ('cfg', ?)")
    .bind(JSON.stringify(cfg))
    .run();
}

function allowed(cfg: Cfg, pkg: string, sender: string): boolean {
  if (cfg.apps.length && pkg !== "sms" && !cfg.apps.includes(pkg)) return false;
  if (cfg.senderMode === "off" || !cfg.senders.length) return true;
  const low = sender.toLowerCase();
  const hit = cfg.senders.some((s) => low.includes(s.toLowerCase()));
  return cfg.senderMode === "block" ? !hit : hit;
}

async function isMuted(env: Env, pkg: string): Promise<boolean> {
  const r = await env.DB.prepare("SELECT v FROM settings WHERE k = ?")
    .bind("mute:" + pkg)
    .first();
  return !!r;
}

/* ---------- ingest ---------- */

async function ingest(req: Request, env: Env): Promise<Response> {
  if (req.headers.get("x-bench-secret") !== env.INGEST_SECRET) {
    return json({ ok: false, error: "bad secret" }, 401);
  }

  let b: any;
  try {
    b = await req.json();
  } catch {
    return json({ ok: false, error: "bad json" }, 400);
  }

  const pkg = String(b.pkg ?? "").trim();
  const body = String(b.body ?? "").trim();
  if (!pkg || !body) return json({ ok: false, error: "empty" }, 400);

  const ts = Number(b.ts) || Date.now();
  const sender = String(b.sender ?? "unknown").slice(0, 200);
  const source = String(b.source ?? "notif").slice(0, 24);
  const gid = String(b.groupKey ?? pkg).slice(0, 200);
  const hash = String(b.hash ?? `${pkg}|${ts}|${body}`).slice(0, 128);

  const cfg = await loadCfg(env);
  if (!cfg.capture || !cfg.forward) return json({ ok: true, skipped: "off" });
  if (!allowed(cfg, pkg, sender)) return json({ ok: true, skipped: "filter" });

  const ins = await env.DB.prepare(
    "INSERT OR IGNORE INTO messages (hash, ts, source, pkg, sender, body, gid) VALUES (?,?,?,?,?,?,?)",
  )
    .bind(hash, ts, source, pkg, sender, body.slice(0, 4000), gid)
    .run();

  const added = Number(ins?.meta?.changes ?? 0) > 0;
  if (!added) return json({ ok: true, dup: true });

  if (await isMuted(env, pkg)) return json({ ok: true, muted: true });

  await say(env, env.OWNER_CHAT_ID, card({ id: 0, hash, ts, source, pkg, sender, body, gid }));
  return json({ ok: true });
}

/* ---------- telegram ---------- */

const HELP =
  "<b>cots-sms</b>\n\n" +
  "/recent [n]  آخر الرسائل\n" +
  "/today  رسائل النهارده\n" +
  "/search كلمة  بحث\n" +
  "/from اسم  رسائل شخص\n" +
  "/apps  التطبيقات\n" +
  "/stats  إحصائيات\n" +
  "/mute pkg · /unmute pkg · /muted\n\n" +
  "<b>التحكم</b>\n" +
  "/url رابط  الموقع اللي التطبيق يفتحه\n" +
  "/cfg  الإعدادات الحالية\n\n" +
  "اللوحة الكاملة: /panel على نفس الدومين.";

async function onUpdate(update: any, env: Env): Promise<void> {
  const cb = update?.callback_query;
  const msg = update?.message;
  const chatId = String(msg?.chat?.id ?? cb?.message?.chat?.id ?? "");

  if (!chatId || chatId !== String(env.OWNER_CHAT_ID)) return;

  if (cb) {
    await tg(env, "answerCallbackQuery", { callback_query_id: cb.id });
    const data = String(cb.data ?? "");
    if (data.startsWith("app:")) await showApp(env, chatId, data.slice(4));
    else if (data === "apps") await apps(env, chatId);
    else if (data === "today") await today(env, chatId);
    else if (data === "recent") await recent(env, chatId, 10);
    return;
  }

  const raw = String(msg?.text ?? "").trim();
  if (!raw.startsWith("/")) return;

  const parts = raw.split(/\s+/);
  const cmd = parts[0].split("@")[0].toLowerCase();
  const arg = parts.slice(1).join(" ").trim();

  switch (cmd) {
    case "/start":
    case "/help":
      await say(env, chatId, HELP);
      break;
    case "/recent":
      await recent(env, chatId, arg ? Number(arg) || 10 : 10);
      break;
    case "/today":
      await today(env, chatId);
      break;
    case "/search":
      await search(env, chatId, arg);
      break;
    case "/from":
      await from(env, chatId, arg);
      break;
    case "/apps":
      await apps(env, chatId);
      break;
    case "/stats":
      await stats(env, chatId);
      break;
    case "/mute":
      await setMute(env, chatId, arg, true);
      break;
    case "/unmute":
      await setMute(env, chatId, arg, false);
      break;
    case "/muted":
      await listMuted(env, chatId);
      break;
    case "/url":
      await setUrl(env, chatId, arg);
      break;
    case "/cfg":
      await showCfg(env, chatId);
      break;
    default:
      await say(env, chatId, HELP);
  }
}

async function setUrl(env: Env, chatId: string, url: string): Promise<void> {
  if (!/^https?:\/\/\S+$/i.test(url)) {
    await say(env, chatId, "ابعت رابط كامل: /url https://cots.codro.me");
    return;
  }
  const cfg = await loadCfg(env);
  cfg.url = url;
  await saveCfg(env, cfg);
  await say(env, chatId, "التطبيق هيفتح: <code>" + esc(url) + "</code>");
}

async function showCfg(env: Env, chatId: string): Promise<void> {
  const c = await loadCfg(env);
  await say(
    env,
    chatId,
    "<b>الإعدادات</b>\n\n" +
      "الموقع: <code>" + esc(c.url) + "</code>\n" +
      "التسجيل: " + (c.capture ? "شغال" : "مقفول") + "\n" +
      "الإرسال: " + (c.forward ? "شغال" : "مقفول") + "\n" +
      "القفل: " + (c.lock ? "مفعّل" : "مقفول") + "\n" +
      "تحديث كل: " + c.refresh + "ث\n" +
      "تطبيقات: " + (c.apps.length ? c.apps.map(label).join(", ") : "الكل") + "\n" +
      "مرسلين: " + c.senderMode + (c.senders.length ? " · " + esc(c.senders.join(", ")) : ""),
  );
}

async function recent(env: Env, chatId: string, n: number): Promise<void> {
  const lim = Math.min(Math.max(n, 1), 20);
  const { results } = await env.DB.prepare(
    "SELECT * FROM messages ORDER BY ts DESC LIMIT ?",
  )
    .bind(lim)
    .all<Row>();

  const rows = results ?? [];
  if (!rows.length) {
    await say(env, chatId, "مفيش رسائل لسه.");
    return;
  }
  await say(env, chatId, rows.map(card).join("\n\n─────────\n\n"));
}

async function today(env: Env, chatId: string): Promise<void> {
  const startMs =
    Number(
      (
        await env.DB.prepare(
          "SELECT CAST(strftime('%s','now','start of day') AS INTEGER) * 1000 AS s",
        ).first<{ s: number }>()
      )?.s ?? 0,
    ) || 0;

  const { results } = await env.DB.prepare(
    "SELECT * FROM messages WHERE ts >= ? ORDER BY ts DESC LIMIT 10",
  )
    .bind(startMs)
    .all<Row>();

  const rows = results ?? [];
  if (!rows.length) {
    await say(env, chatId, "مفيش رسائل النهارده.");
    return;
  }
  await say(
    env,
    chatId,
    `<b>${rows.length}</b> النهارده:\n\n` + rows.map(card).join("\n\n─\n\n"),
  );
}

async function search(env: Env, chatId: string, q: string): Promise<void> {
  if (q.length < 2) {
    await say(env, chatId, "اكتب كلمتين على الأقل: /search فاتورة");
    return;
  }
  const like = `%${q}%`;
  const { results } = await env.DB.prepare(
    "SELECT * FROM messages WHERE body LIKE ? OR sender LIKE ? ORDER BY ts DESC LIMIT 15",
  )
    .bind(like, like)
    .all<Row>();

  const rows = results ?? [];
  if (!rows.length) {
    await say(env, chatId, `مفيش نتايج لـ «${esc(q)}».`);
    return;
  }
  await say(env, chatId, rows.map(card).join("\n\n─\n\n"));
}

async function from(env: Env, chatId: string, who: string): Promise<void> {
  if (!who) {
    await say(env, chatId, "اكتب الاسم: /from ماما");
    return;
  }
  const { results } = await env.DB.prepare(
    "SELECT * FROM messages WHERE sender LIKE ? ORDER BY ts DESC LIMIT 15",
  )
    .bind(`%${who}%`)
    .all<Row>();

  const rows = results ?? [];
  if (!rows.length) {
    await say(env, chatId, `مفيش رسائل من «${esc(who)}».`);
    return;
  }
  await say(env, chatId, rows.map(card).join("\n\n─\n\n"));
}

async function apps(env: Env, chatId: string): Promise<void> {
  const { results } = await env.DB.prepare(
    "SELECT pkg, COUNT(*) AS c FROM messages GROUP BY pkg ORDER BY c DESC LIMIT 12",
  ).all<{ pkg: string; c: number }>();

  const rows = results ?? [];
  if (!rows.length) {
    await say(env, chatId, "مفيش رسائل لسه.");
    return;
  }

  const buttons = rows.map((r) => [
    { text: `${label(r.pkg)} · ${r.c}`, callback_data: `app:${r.pkg}` },
  ]);

  await say(env, chatId, "<b>التطبيقات</b> — دوس على واحد:", { inline_keyboard: buttons });
}

async function showApp(env: Env, chatId: string, pkg: string): Promise<void> {
  const { results } = await env.DB.prepare(
    "SELECT * FROM messages WHERE pkg = ? ORDER BY ts DESC LIMIT 10",
  )
    .bind(pkg)
    .all<Row>();

  const rows = results ?? [];
  if (!rows.length) {
    await say(env, chatId, `مفيش رسائل من ${esc(label(pkg))}.`);
    return;
  }
  await say(
    env,
    chatId,
    `<b>${esc(label(pkg))}</b> — آخر ١٠:\n\n` + rows.map(card).join("\n\n─\n\n"),
  );
}

async function stats(env: Env, chatId: string): Promise<void> {
  const total =
    (await env.DB.prepare("SELECT COUNT(*) AS c FROM messages").first<{ c: number }>())?.c ?? 0;
  const week =
    (
      await env.DB.prepare("SELECT COUNT(*) AS c FROM messages WHERE ts >= ?")
        .bind(Date.now() - 7 * 86400_000)
        .first<{ c: number }>()
    )?.c ?? 0;
  const today =
    (
      await env.DB.prepare(
        "SELECT COUNT(*) AS c FROM messages WHERE ts >= CAST(strftime('%s','now','start of day') AS INTEGER)*1000",
      ).first<{ c: number }>()
    )?.c ?? 0;

  const { results } = await env.DB.prepare(
    "SELECT pkg, COUNT(*) AS c FROM messages GROUP BY pkg ORDER BY c DESC LIMIT 5",
  ).all<{ pkg: string; c: number }>();

  const top = (results ?? []).map((r) => `${esc(label(r.pkg))} · ${r.c}`).join("\n");

  await say(
    env,
    chatId,
    `<b>إحصائيات</b>\n\nإجمالي: <b>${total}</b>\nآخر ٧ أيام: ${week}\nالنهارده: ${today}\n\n<b>الأعلى</b>\n${top || "—"}`,
    {
      inline_keyboard: [
        [
          { text: "آخر الرسائل", callback_data: "recent" },
          { text: "التطبيقات", callback_data: "apps" },
        ],
      ],
    },
  );
}

async function setMute(env: Env, chatId: string, pkg: string, mute: boolean): Promise<void> {
  if (!pkg) {
    await say(env, chatId, `استخدم: /${mute ? "mute" : "unmute"} com.whatsapp`);
    return;
  }
  if (mute) {
    await env.DB.prepare("INSERT OR REPLACE INTO settings (k, v) VALUES (?, '1')")
      .bind("mute:" + pkg)
      .run();
  } else {
    await env.DB.prepare("DELETE FROM settings WHERE k = ?").bind("mute:" + pkg).run();
  }
  await say(env, chatId, `${mute ? "اتكتم" : "اتفتح"}: <code>${esc(pkg)}</code>`);
}

async function listMuted(env: Env, chatId: string): Promise<void> {
  const { results } = await env.DB.prepare(
    "SELECT k FROM settings WHERE k LIKE 'mute:%' ORDER BY k",
  ).all<{ k: string }>();

  const rows = results ?? [];
  if (!rows.length) {
    await say(env, chatId, "مفيش حاجة مكتومة.");
    return;
  }
  await say(
    env,
    chatId,
    "<b>مكتوم</b>\n" + rows.map((r) => `<code>${esc(r.k.slice(5))}</code>`).join("\n"),
  );
}

/* ---------- panel api ---------- */

const panelOk = (req: Request, env: Env): boolean =>
  !!env.PANEL_KEY && req.headers.get("x-panel-key") === env.PANEL_KEY;

async function panel(env: Env, url: URL): Promise<Response> {
  const path = url.pathname;

  if (path === "/panel") {
    return new Response(PANEL, {
      headers: {
        "content-type": "text/html; charset=utf-8",
        "cache-control": "no-store",
        "x-frame-options": "DENY",
      },
    });
  }

  if (path === "/panel/config") {
    const cfg = await loadCfg(env);
    return json({ ok: true, cfg });
  }

  if (path === "/panel/apps") {
    const { results } = await env.DB.prepare(
      "SELECT pkg, COUNT(*) AS c FROM messages GROUP BY pkg ORDER BY c DESC LIMIT 40",
    ).all<{ pkg: string; c: number }>();
    const muted = await env.DB.prepare(
      "SELECT k FROM settings WHERE k LIKE 'mute:%'",
    ).all<{ k: string }>();
    return json({
      ok: true,
      apps: (results ?? []).map((r) => ({ pkg: r.pkg, label: label(r.pkg), count: r.c })),
      muted: (muted.results ?? []).map((r) => r.k.slice(5)),
    });
  }

  if (path === "/panel/messages") {
    const q = (url.searchParams.get("q") ?? "").trim();
    const limit = Math.min(Math.max(Number(url.searchParams.get("limit") ?? 60) || 60, 1), 200);
    const like = `%${q}%`;
    const { results } = await env.DB.prepare(
      q
        ? "SELECT * FROM messages WHERE body LIKE ? OR sender LIKE ? ORDER BY ts DESC LIMIT ?"
        : "SELECT * FROM messages ORDER BY ts DESC LIMIT ?",
    )
      .bind(...(q ? [like, like, limit] : [limit]))
      .all<Row>();
    return json({ ok: true, messages: results ?? [] });
  }

  if (path === "/panel/status") {
    const me = await tg(env, "getMe", {});
    const wh = await tg(env, "getWebhookInfo", {});
    return json({
      ok: true,
      bot: me?.result?.username ?? null,
      webhook: wh?.result?.url ? true : false,
      pending: wh?.result?.pending_update_count ?? null,
    });
  }

  return json({ ok: false, error: "not found" }, 404);
}

async function panelWrite(req: Request, env: Env, url: URL): Promise<Response> {
  const path = url.pathname;
  let body: any = {};
  try {
    body = await req.json();
  } catch {
    body = {};
  }

  if (path === "/panel/config") {
    const base = await loadCfg(env);
    const next = normCfg(body, base);
    await saveCfg(env, next);
    return json({ ok: true, cfg: next });
  }

  if (path === "/panel/delete") {
    const id = Number(body.id) || 0;
    if (!id) return json({ ok: false }, 400);
    await env.DB.prepare("DELETE FROM messages WHERE id = ?").bind(id).run();
    return json({ ok: true });
  }

  if (path === "/panel/mute") {
    const pkg = String(body.pkg ?? "").trim();
    if (!pkg) return json({ ok: false }, 400);
    if (body.on) {
      await env.DB.prepare("INSERT OR REPLACE INTO settings (k, v) VALUES (?, '1')")
        .bind("mute:" + pkg)
        .run();
    } else {
      await env.DB.prepare("DELETE FROM settings WHERE k = ?").bind("mute:" + pkg).run();
    }
    return json({ ok: true });
  }

  return json({ ok: false, error: "not found" }, 404);
}

/* ---------- router ---------- */

export default {
  async fetch(req: Request, env: Env): Promise<Response> {
    const url = new URL(req.url);

    if (url.pathname.startsWith("/panel")) {
      if (url.pathname === "/panel" && req.method === "GET") return panel(env, url);
      if (!panelOk(req, env)) return json({ ok: false, error: "unauthorized" }, 401);
      if (req.method === "GET") return panel(env, url);
      if (req.method === "POST") return panelWrite(req, env, url);
      return json({ ok: false }, 405);
    }

    if (url.pathname === "/config" && req.method === "GET") {
      if (req.headers.get("x-bench-secret") !== env.INGEST_SECRET) {
        return json({ ok: false }, 401);
      }
      return json(await loadCfg(env));
    }

    if (url.pathname === "/" && req.method === "GET") {
      return json({ ok: true, service: "cots-sms", ts: Date.now() });
    }

    if (url.pathname === "/setup") {
      if (req.headers.get("x-bench-secret") !== env.INGEST_SECRET) {
        return json({ ok: false }, 401);
      }
      const target = `${url.origin}/tg?k=${env.WEBHOOK_SECRET}`;
      const res = await tg(env, "setWebhook", {
        url: target,
        allowed_updates: ["message", "callback_query"],
      });
      const info = await tg(env, "getWebhookInfo", {});
      return json({
        ok: !!res?.ok,
        error: res?.description ?? null,
        target,
        info: info?.result ?? null,
      });
    }

    if (url.pathname === "/diag") {
      if (req.headers.get("x-bench-secret") !== env.INGEST_SECRET) {
        return json({ ok: false }, 401);
      }
      const me = await tg(env, "getMe", {});
      const wh = await tg(env, "getWebhookInfo", {});
      return json({
        ok: !!me?.ok,
        bot: me?.result?.username ?? null,
        botError: me?.description ?? null,
        webhook: wh?.result?.url ?? null,
        pending: wh?.result?.pending_update_count ?? null,
        lastError: wh?.result?.last_error_message ?? null,
        owner: env.OWNER_CHAT_ID,
      });
    }

    if (url.pathname === "/ingest") {
      if (req.method !== "POST") return json({ ok: false }, 405);
      try {
        return await ingest(req, env);
      } catch (e: any) {
        return json({ ok: false, error: String(e?.message ?? e) }, 500);
      }
    }

    if (url.pathname === "/tg") {
      if (req.method !== "POST") return json({ ok: false }, 405);
      if (url.searchParams.get("k") !== env.WEBHOOK_SECRET) {
        return json({ ok: false }, 401);
      }
      try {
        const update = await req.json();
        await onUpdate(update, env);
      } catch {
        // never 500 the webhook
      }
      return json({ ok: true });
    }

    return json({ ok: false, error: "not found" }, 404);
  },
};
