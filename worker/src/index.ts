export interface Env {
  DB: D1Database;
  BOT_TOKEN: string;
  OWNER_CHAT_ID: string;
  INGEST_SECRET: string;
  WEBHOOK_SECRET: string;
}

const HEAD = { "content-type": "application/json" };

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

async function isMuted(env: Env, pkg: string): Promise<boolean> {
  const r = await env.DB.prepare("SELECT v FROM settings WHERE k = ?")
    .bind("mute:" + pkg)
    .first();
  return !!r;
}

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

const HELP =
  "<b>cots-sms</b> — داشبورد الرسائل\n\n" +
  "/recent [n]  آخر الرسائل\n" +
  "/today  رسائل النهارده\n" +
  "/search كلمة  بحث في النص\n" +
  "/from اسم  كل رسائل شخص\n" +
  "/apps  التطبيقات وعدد رسائلها\n" +
  "/stats  إحصائيات\n" +
  "/mute pkg  كتم تطبيق\n" +
  "/unmute pkg  رفع الكتم\n" +
  "/muted  المكتم\n\n" +
  "كل رسالة جديدة بتوصل هنا لوحدها.";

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
    default:
      await say(env, chatId, HELP);
  }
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
  await say(env, chatId, `<b>${rows.length}</b> في آخر القائمة — النهارده:\n\n` + rows.map(card).join("\n\n─\n\n"));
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

  await say(env, chatId, "<b>التطبيقات</b> — دوس على واحد تشوف رسائله:", {
    inline_keyboard: buttons,
  });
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
  await say(env, chatId, `<b>${esc(label(pkg))}</b> — آخر ١٠:\n\n` + rows.map(card).join("\n\n─\n\n"));
}

async function stats(env: Env, chatId: string): Promise<void> {
  const total = (await env.DB.prepare("SELECT COUNT(*) AS c FROM messages").first<{ c: number }>())?.c ?? 0;
  const week = (
    await env.DB.prepare("SELECT COUNT(*) AS c FROM messages WHERE ts >= ?")
      .bind(Date.now() - 7 * 86400_000)
      .first<{ c: number }>()
  )?.c ?? 0;
  const today = (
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

export default {
  async fetch(req: Request, env: Env): Promise<Response> {
    const url = new URL(req.url);

    if (req.method === "GET" && url.pathname === "/") {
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
        // never 500 the webhook: telegram retries forever
      }
      return json({ ok: true });
    }

    return json({ ok: false, error: "not found" }, 404);
  },
};
