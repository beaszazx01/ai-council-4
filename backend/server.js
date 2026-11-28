import express from "express";
import helmet from "helmet";
import { pathToFileURL } from "node:url";

// Strictly verified free-tier model allowlists (server-side enforcement)
const ALLOWED_MODELS = {
  openrouter: new Set([
    "meta-llama/llama-3.3-70b-instruct:free",
    "google/gemma-3-27b-it:free",
    "deepseek/deepseek-r1-0528:free",
    "mistralai/mistral-small-3.1-24b-instruct:free"
  ]),
  gemini: new Set([
    "gemini-2.5-flash",
    "gemini-2.5-flash-lite"
  ]),
  cloudflare: new Set([
    "@cf/meta/llama-3.1-8b-instruct",
    "@cf/google/gemma-3-12b-it",
    "@cf/mistralai/mistral-small-3.1-24b-instruct",
    "@cf/meta/llama-3.3-70b-instruct-fp8-fast"
  ]),
  sambanova: new Set([
    "Meta-Llama-3.3-70B-Instruct",
    "DeepSeek-R1-Distill-Llama-70B",
    "Meta-Llama-3.1-8B-Instruct"
  ])
};

const OPENROUTER_FREE_SLUG_REGEX = /^[a-zA-Z0-9._-]+\/[a-zA-Z0-9._-]+:free$/;

export function getServerProviderAvailability(env = process.env) {
  const openrouter = Boolean(env.OPENROUTER_API_KEY?.trim());
  const gemini = Boolean(env.GEMINI_API_KEY?.trim());
  const cloudflare = Boolean(
    env.CLOUDFLARE_API_TOKEN?.trim() &&
    env.CLOUDFLARE_ACCOUNT_ID?.trim()
  );
  const sambanova = Boolean(env.SAMBANOVA_API_KEY?.trim());

  // Never return keys—only boolean readiness flags
  return { openrouter, gemini, cloudflare, sambanova };
}

export function isAllowedFreeModel(provider, modelId) {
  const model = String(modelId || "").trim();
  if (!model || model.includes("..")) return false;
  if (provider === "openrouter") {
    // Strictly allow only OpenRouter models ending in :free (built-in or valid org/model:free slug)
    return model.endsWith(":free") && (
      ALLOWED_MODELS.openrouter.has(model) || OPENROUTER_FREE_SLUG_REGEX.test(model)
    );
  }
  return ALLOWED_MODELS[provider]?.has(model) === true;
}

export function sanitizeErrorMessage(raw) {
  return String(raw || "Unknown upstream error")
    .replace(/sk-or-v1-[a-zA-Z0-9_-]+/gi, "[REDACTED]")
    .replace(/sk-[a-zA-Z0-9_-]+/gi, "[REDACTED]")
    .replace(/AIza[a-zA-Z0-9_-]+/g, "[REDACTED]")
    .replace(/Bearer\s+[a-zA-Z0-9._-]+/gi, "Bearer [REDACTED]")
    .replace(/(api[_-]?key|token|secret)\s*[:=]\s*[^\s,;]+/gi, "$1=[REDACTED]")
    .slice(0, 220);
}

export function createApp({ fetchImpl = globalThis.fetch, env = process.env } = {}) {
  const app = express();

  // Trust first reverse proxy hop (Render / Cloud Run / Railway) for accurate rate limiting
  app.set("trust proxy", 1);
  app.use(helmet());
  app.use(express.json({ limit: "64kb" }));

  // In-memory sliding-window rate limiter (30 requests / minute / IP)
  const RATE_LIMIT_WINDOW_MS = 60_000;
  const RATE_LIMIT_MAX_REQUESTS = 30;
  const ipBuckets = new Map();

  function pruneOldBuckets(now) {
    if (ipBuckets.size <= 2000) return;
    for (const [key, timestamps] of ipBuckets.entries()) {
      const fresh = timestamps.filter((t) => now - t < RATE_LIMIT_WINDOW_MS);
      if (fresh.length === 0) {
        ipBuckets.delete(key);
      } else {
        ipBuckets.set(key, fresh);
      }
    }
  }

  function rateLimitMiddleware(req, res, next) {
    const ip = req.ip || req.socket?.remoteAddress || "unknown";
    const now = Date.now();
    pruneOldBuckets(now);
    const timestamps = (ipBuckets.get(ip) || []).filter((t) => now - t < RATE_LIMIT_WINDOW_MS);
    if (timestamps.length >= RATE_LIMIT_MAX_REQUESTS) {
      return res.status(429).json({
        ok: false,
        quotaStatus: "LIMIT_REACHED",
        message: "เรียกใช้งานถี่เกินกำหนด (Backend Rate Limit) กรุณารอสักครู่แล้วลองใหม่"
      });
    }
    timestamps.push(now);
    ipBuckets.set(ip, timestamps);
    return next();
  }

  // Browser-friendly root status endpoint
  app.get("/", (_req, res) => {
    const availability = getServerProviderAvailability(env);
    const readyCount = Object.values(availability).filter(Boolean).length;
    res.json({
      ok: true,
      service: "ai-council-4-backend",
      status: "running",
      healthEndpoint: "/health",
      readyProvidersCount: readyCount
    });
  });

  // Health check endpoint (for Render / Cloud Run / browser checks — never exposes secrets)
  app.get("/health", (_req, res) => {
    const availability = getServerProviderAvailability(env);
    const readyCount = Object.values(availability).filter(Boolean).length;
    res.json({
      ok: true,
      service: "ai-council-4-backend",
      status: "healthy",
      uptimeSeconds: Math.floor(process.uptime()),
      readyProvidersCount: readyCount
    });
  });

  app.get("/v1/providers/status", rateLimitMiddleware, (_req, res) => {
    res.json({
      ok: true,
      providers: getServerProviderAvailability(env)
    });
  });

  app.post("/v1/ai/test", rateLimitMiddleware, async (req, res) => {
    const provider = String(req.body?.provider || "").toLowerCase();
    const availability = getServerProviderAvailability(env);
    if (!availability[provider]) {
      return res.status(400).json({
        ok: false,
        quotaStatus: "UNAVAILABLE",
        message: `ไม่พบ Secret Key บนเซิร์ฟเวอร์สำหรับ ${provider}`
      });
    }

    try {
      let upstream;
      if (provider === "openrouter") {
        upstream = await fetchImpl("https://openrouter.ai/api/v1/auth/key", {
          headers: { Authorization: `Bearer ${env.OPENROUTER_API_KEY.trim()}` },
          signal: AbortSignal.timeout(15_000)
        });
      } else if (provider === "gemini") {
        upstream = await fetchImpl("https://generativelanguage.googleapis.com/v1beta/models?pageSize=1", {
          headers: { "x-goog-api-key": env.GEMINI_API_KEY.trim() },
          signal: AbortSignal.timeout(15_000)
        });
      } else if (provider === "cloudflare") {
        const accountId = env.CLOUDFLARE_ACCOUNT_ID.trim();
        upstream = await fetchImpl(`https://api.cloudflare.com/client/v4/accounts/${accountId}/ai/models/search?per_page=1`, {
          headers: { Authorization: `Bearer ${env.CLOUDFLARE_API_TOKEN.trim()}` },
          signal: AbortSignal.timeout(15_000)
        });
      } else if (provider === "sambanova") {
        upstream = await fetchImpl("https://api.sambanova.ai/v1/models", {
          headers: { Authorization: `Bearer ${env.SAMBANOVA_API_KEY.trim()}` },
          signal: AbortSignal.timeout(15_000)
        });
      } else {
        return res.status(400).json({ ok: false, quotaStatus: "UNAVAILABLE", message: "Unsupported provider" });
      }

      if (upstream.ok) {
        return res.json({
          ok: true,
          quotaStatus: "FREE",
          message: `เชื่อมต่อ ${provider} ผ่าน Backend สำเร็จ (Free Tier)`
        });
      }
      if (upstream.status === 429) {
        return res.status(429).json({
          ok: false,
          quotaStatus: "LIMIT_REACHED",
          message: `${provider} โควตาฟรีเต็มชั่วคราว (HTTP 429)`
        });
      }
      if (upstream.status === 402) {
        return res.status(402).json({
          ok: false,
          quotaStatus: "PAID_BLOCKED",
          message: `${provider} ต้องใช้เครดิต/ชำระเงิน (HTTP 402) — บล็อกอัตโนมัติ`
        });
      }
      return res.status(upstream.status).json({
        ok: false,
        quotaStatus: "UNAVAILABLE",
        message: `เชื่อมต่อ ${provider} ไม่สำเร็จ (HTTP ${upstream.status})`
      });
    } catch (err) {
      return res.status(504).json({
        ok: false,
        quotaStatus: "UNAVAILABLE",
        message: `Backend เชื่อมต่อ ${provider} ล้มเหลว: ${sanitizeErrorMessage(err?.message)}`
      });
    }
  });

  app.post("/v1/ai/generate", rateLimitMiddleware, async (req, res) => {
    const startedAt = Date.now();
    const provider = String(req.body?.provider || "").toLowerCase();
    const model = String(req.body?.model || "").trim();
    const systemPrompt = String(req.body?.systemPrompt || "").slice(0, 4000);
    const userPrompt = String(req.body?.userPrompt || "").slice(0, 8000);
    const rawMaxTokens = Number(req.body?.maxTokens || 850);
    const maxTokens = Number.isFinite(rawMaxTokens)
      ? Math.min(Math.max(Math.round(rawMaxTokens), 64), 1400)
      : 850;

    if (!userPrompt.trim()) {
      return res.status(400).json({ ok: false, message: "userPrompt is required" });
    }

    const availability = getServerProviderAvailability(env);
    if (!availability[provider]) {
      return res.status(503).json({
        ok: false,
        quotaStatus: "UNAVAILABLE",
        message: `Provider ${provider} ไม่ได้ตั้งค่า Secret บนเซิร์ฟเวอร์`
      });
    }

    // Strict Free-Tier enforcement on server
    if (!isAllowedFreeModel(provider, model)) {
      return res.status(403).json({
        ok: false,
        quotaStatus: "PAID_BLOCKED",
        message: `บล็อกโดย Server: โมเดล ${model} ไม่อยู่ในรายการ Free Tier (:free) ที่อนุญาต`
      });
    }

    const chatMessages = systemPrompt.trim()
      ? [
          { role: "system", content: systemPrompt },
          { role: "user", content: userPrompt }
        ]
      : [{ role: "user", content: userPrompt }];

    try {
      let upstream;
      if (provider === "openrouter") {
        upstream = await fetchImpl("https://openrouter.ai/api/v1/chat/completions", {
          method: "POST",
          headers: {
            Authorization: `Bearer ${env.OPENROUTER_API_KEY.trim()}`,
            "Content-Type": "application/json",
            "HTTP-Referer": "https://aicouncil4.local",
            "X-Title": "AI Council 4"
          },
          body: JSON.stringify({
            model,
            messages: chatMessages,
            temperature: 0.6,
            max_tokens: maxTokens
          }),
          signal: AbortSignal.timeout(45_000)
        });
      } else if (provider === "gemini") {
        const safeModel = model.replace(/^models\//, "");
        const geminiBody = {
          contents: [{ role: "user", parts: [{ text: userPrompt }] }],
          generationConfig: { temperature: 0.6, maxOutputTokens: maxTokens }
        };
        if (systemPrompt.trim()) {
          geminiBody.systemInstruction = { parts: [{ text: systemPrompt }] };
        }
        upstream = await fetchImpl(`https://generativelanguage.googleapis.com/v1beta/models/${safeModel}:generateContent`, {
          method: "POST",
          headers: {
            "x-goog-api-key": env.GEMINI_API_KEY.trim(),
            "Content-Type": "application/json"
          },
          body: JSON.stringify(geminiBody),
          signal: AbortSignal.timeout(45_000)
        });
      } else if (provider === "cloudflare") {
        const accountId = env.CLOUDFLARE_ACCOUNT_ID.trim();
        upstream = await fetchImpl(`https://api.cloudflare.com/client/v4/accounts/${accountId}/ai/v1/chat/completions`, {
          method: "POST",
          headers: {
            Authorization: `Bearer ${env.CLOUDFLARE_API_TOKEN.trim()}`,
            "Content-Type": "application/json"
          },
          body: JSON.stringify({
            model,
            messages: chatMessages,
            temperature: 0.6,
            max_tokens: maxTokens
          }),
          signal: AbortSignal.timeout(45_000)
        });
      } else {
        upstream = await fetchImpl("https://api.sambanova.ai/v1/chat/completions", {
          method: "POST",
          headers: {
            Authorization: `Bearer ${env.SAMBANOVA_API_KEY.trim()}`,
            "Content-Type": "application/json"
          },
          body: JSON.stringify({
            model,
            messages: chatMessages,
            temperature: 0.6,
            max_tokens: maxTokens
          }),
          signal: AbortSignal.timeout(45_000)
        });
      }

      const data = await upstream.json().catch(() => ({}));
      const latencyMs = Date.now() - startedAt;

      if (!upstream.ok) {
        const errDetail = sanitizeErrorMessage(data?.error?.message || data?.message || "");
        if (upstream.status === 429) {
          return res.status(429).json({
            ok: false,
            quotaStatus: "LIMIT_REACHED",
            latencyMs,
            message: `${provider} โควตาฟรีเต็ม / Rate limit (HTTP 429)`
          });
        }
        if (upstream.status === 402) {
          return res.status(402).json({
            ok: false,
            quotaStatus: "PAID_BLOCKED",
            latencyMs,
            message: `${provider} ต้องใช้เครดิต/ชำระเงิน (HTTP 402) — หยุดเรียกอัตโนมัติ`
          });
        }
        return res.status(upstream.status).json({
          ok: false,
          quotaStatus: "UNAVAILABLE",
          latencyMs,
          message: `${provider} Error HTTP ${upstream.status}${errDetail ? `: ${errDetail}` : ""}`
        });
      }

      let text = "";
      if (provider === "gemini") {
        const parts = data?.candidates?.[0]?.content?.parts || [];
        text = parts.map((p) => p?.text || "").join("");
      } else {
        text = data?.choices?.[0]?.message?.content || data?.result?.response || "";
      }

      if (!String(text).trim()) {
        return res.status(502).json({
          ok: false,
          latencyMs,
          message: `${provider} ตอบกลับเป็นข้อความว่าง`
        });
      }

      return res.json({
        ok: true,
        text: String(text).trim(),
        latencyMs
      });
    } catch (err) {
      return res.status(504).json({
        ok: false,
        latencyMs: Date.now() - startedAt,
        message: `Backend Timeout/Error: ${sanitizeErrorMessage(err?.message)}`
      });
    }
  });

  // Malformed JSON payload handler (never leak stack trace or keys)
  app.use((err, _req, res, next) => {
    if (err instanceof SyntaxError && "body" in err) {
      return res.status(400).json({ ok: false, message: "รูปแบบคำขอ JSON ไม่ถูกต้อง" });
    }
    return next(err);
  });

  // Fallback 404 JSON response
  app.use((_req, res) => {
    res.status(404).json({ ok: false, message: "ไม่พบ Endpoint ที่เรียกใช้งาน" });
  });

  return app;
}

const isMainModule = process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href;
if (isMainModule) {
  const PORT = Number(process.env.PORT || 8080);
  const app = createApp();
  const server = app.listen(PORT, "0.0.0.0", () => {
    const availability = getServerProviderAvailability(process.env);
    const enabledList = Object.entries(availability)
      .filter(([, ready]) => ready)
      .map(([name]) => name);
    // Log only non-secret provider names, never environment secret values
    console.log(
      `AI Council 4 backend listening on 0.0.0.0:${PORT} | configured providers: ${
        enabledList.length > 0 ? enabledList.join(", ") : "none"
      }`
    );
  });

  const shutdown = () => {
    server.close(() => process.exit(0));
  };
  process.on("SIGTERM", shutdown);
  process.on("SIGINT", shutdown);
}
