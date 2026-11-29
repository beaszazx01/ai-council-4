import express from "express";
import helmet from "helmet";
import { pathToFileURL } from "node:url";

const OPENROUTER_AUTO_FREE_MODEL = "openrouter/free";
const OPENROUTER_CATALOG_URL = "https://openrouter.ai/api/v1/models";
const OPENROUTER_CATALOG_TTL_MS = 10 * 60 * 1000;
const MAX_OPENROUTER_FREE_ATTEMPTS = 3;

// Strictly verified free-tier model allowlists (server-side enforcement)
const ALLOWED_MODELS = {
  openrouter: new Set([
    OPENROUTER_AUTO_FREE_MODEL,
    "google/gemma-3-27b-it:free",
    "deepseek/deepseek-r1-0528:free",
    "mistralai/mistral-small-3.1-24b-instruct:free"
  ]),
  // Verified Google AI Studio Free Tier models (from ai.google.dev docs/models & pricing)
  gemini: new Set([
    "gemini-3.5-flash-lite",
    "gemini-4-hydrogen",
    "gemini-3-flash-preview",
    "gemini-2.5-flash-lite"
  ]),
  // Verified active Cloudflare Workers AI Free Tier models (10,000 Neurons/day, non-deprecated)
  cloudflare: new Set([
    "@cf/meta/llama-3.1-8b-instruct-fast",
    "@cf/google/gemma-4-26b-a4b-it",
    "@cf/mistralai/mistral-small-3.1-24b-instruct",
    "@cf/meta/llama-3.3-70b-instruct-fp8-fast"
  ]),
  sambanova: new Set([
    "Meta-Llama-3.3-70B-Instruct",
    "DeepSeek-R1-Distill-Llama-70B",
    "Meta-Llama-3.1-8B-Instruct"
  ])
};

const DEFAULT_GEMINI_TEST_MODEL = "gemini-3.5-flash-lite";
const DEFAULT_CLOUDFLARE_TEST_MODEL = "@cf/meta/llama-3.1-8b-instruct-fast";
const OPENROUTER_FREE_SLUG_REGEX = /^[a-zA-Z0-9._-]+\/[a-zA-Z0-9._-]+:free$/;
const SAFE_MODEL_SLUG_REGEX = /^[a-zA-Z0-9._-]+$/;
const CLOUDFLARE_ACCOUNT_ID_REGEX = /^[a-fA-F0-9]{32}$/;

/**
 * Normalizes an environment secret without ever logging or returning it:
 * - trims whitespace & zero-width spaces
 * - strips accidental wrapping quotes ("..." or '...')
 * - optionally strips a leading "Bearer " prefix if mistakenly pasted into the env var
 */
export function normalizeSecret(raw, { stripBearer = false } = {}) {
  const stripQuotes = (s) => {
    if (
      (s.startsWith("\"") && s.endsWith("\"")) ||
      (s.startsWith("'") && s.endsWith("'"))
    ) {
      return s.slice(1, -1).trim();
    }
    return s;
  };
  let value = stripQuotes(
    String(raw || "")
      .replace(/[\u200B-\u200D\uFEFF\r\n]/g, "")
      .trim()
  );
  if (stripBearer && /^Bearer\s+/i.test(value)) {
    value = stripQuotes(value.replace(/^Bearer\s+/i, "").trim());
  }
  return value;
}

export function validateCloudflareCredentials(env = process.env) {
  const token = normalizeSecret(env.CLOUDFLARE_API_TOKEN, { stripBearer: true });
  const accountId = normalizeSecret(env.CLOUDFLARE_ACCOUNT_ID).toLowerCase();

  if (!token) {
    return {
      ok: false,
      status: 400,
      errorCategory: "AUTHENTICATION",
      message: "ไม่พบ CLOUDFLARE_API_TOKEN บนเซิร์ฟเวอร์ (กรุณาตั้งค่าใน Environment Variables บน Render)"
    };
  }
  if (token.startsWith("sk-") || token.startsWith("AIza")) {
    return {
      ok: false,
      status: 401,
      errorCategory: "AUTHENTICATION",
      message: "CLOUDFLARE_API_TOKEN รูปแบบไม่ถูกต้อง (พบ Key ของผู้ให้บริการอื่น — ต้องใช้ Cloudflare API Token)"
    };
  }
  if (!accountId) {
    return {
      ok: false,
      status: 400,
      errorCategory: "ACCOUNT_ID",
      message: "ไม่พบ CLOUDFLARE_ACCOUNT_ID บนเซิร์ฟเวอร์ (กรุณาใส่ Account ID 32 ตัวอักษรจากหน้า Cloudflare)"
    };
  }
  if (!CLOUDFLARE_ACCOUNT_ID_REGEX.test(accountId)) {
    return {
      ok: false,
      status: 400,
      errorCategory: "ACCOUNT_ID",
      message: "CLOUDFLARE_ACCOUNT_ID รูปแบบไม่ถูกต้อง (ต้องเป็นเลขฐานสิบหก a-f, 0-9 ความยาว 32 ตัวอักษร เช่น 0123abcd...)"
    };
  }
  if (token.toLowerCase() === accountId) {
    return {
      ok: false,
      status: 401,
      errorCategory: "AUTHENTICATION",
      message: "CLOUDFLARE_API_TOKEN และ CLOUDFLARE_ACCOUNT_ID มีค่าเดียวกัน — กรุณาใส่ API Token ในช่อง CLOUDFLARE_API_TOKEN"
    };
  }
  return { ok: true, token, accountId };
}

export function getServerProviderAvailability(env = process.env) {
  const openrouterKey = normalizeSecret(env.OPENROUTER_API_KEY, { stripBearer: true });
  const geminiKey = normalizeSecret(env.GEMINI_API_KEY);
  const cfValidation = validateCloudflareCredentials(env);
  const sambanovaKey = normalizeSecret(env.SAMBANOVA_API_KEY, { stripBearer: true });

  const openrouter = Boolean(openrouterKey);
  const gemini = Boolean(geminiKey);
  const cloudflare = cfValidation.ok;
  const sambanova = Boolean(sambanovaKey);

  // Never return keys—only boolean readiness flags
  return { openrouter, gemini, cloudflare, sambanova };
}

export function isOpenRouterFreeSlug(modelId) {
  const model = String(modelId || "").trim();
  if (!model || model.includes("..") || /\s/.test(model)) return false;
  return (
    model === OPENROUTER_AUTO_FREE_MODEL ||
    (model.endsWith(":free") && OPENROUTER_FREE_SLUG_REGEX.test(model))
  );
}

function isZeroPricingValue(value) {
  if (value === undefined || value === null) return false;
  const trimmed = String(value).trim();
  if (!trimmed) return false;
  const num = Number(trimmed);
  return Number.isFinite(num) && num === 0;
}

function isOptionalZeroPricingValue(value) {
  if (value === undefined || value === null) return true;
  const trimmed = String(value).trim();
  if (!trimmed) return true;
  const num = Number(trimmed);
  return Number.isFinite(num) && num === 0;
}

/**
 * Verifies an OpenRouter /api/v1/models entry has strict $0 pricing
 * (input/prompt === 0, output/completion === 0, and request/image === 0 if present)
 * and a valid free slug ("openrouter/free" or "<org>/<model>:free").
 */
export function isOpenRouterModelStrictlyFree(modelEntry) {
  if (!modelEntry || typeof modelEntry !== "object") return false;
  const id = String(modelEntry.id || "").trim();
  if (!isOpenRouterFreeSlug(id)) return false;
  const pricing = modelEntry.pricing;
  if (!pricing || typeof pricing !== "object") return false;
  return (
    isZeroPricingValue(pricing.prompt) &&
    isZeroPricingValue(pricing.completion) &&
    isOptionalZeroPricingValue(pricing.request) &&
    isOptionalZeroPricingValue(pricing.image)
  );
}

export function filterVerifiedOpenRouterFreeModels(payload) {
  const list = Array.isArray(payload?.data)
    ? payload.data
    : Array.isArray(payload)
      ? payload
      : [];
  const seen = new Set();
  const verified = [];
  for (const entry of list) {
    if (!isOpenRouterModelStrictlyFree(entry)) continue;
    const id = String(entry.id).trim();
    if (!seen.has(id)) {
      seen.add(id);
      verified.push(id);
    }
  }
  return verified;
}

export function getConfiguredOpenRouterFreeModels(env = process.env) {
  const rawList = [
    String(env.OPENROUTER_FREE_MODEL || ""),
    String(env.OPENROUTER_FREE_MODELS || "")
  ]
    .join(",")
    .split(/[\s,]+/)
    .map((s) => s.trim())
    .filter(Boolean);

  const validPreferred = [];
  const rejectedNonFree = [];
  const seen = new Set();

  for (const id of rawList) {
    if (seen.has(id)) continue;
    seen.add(id);
    if (isOpenRouterFreeSlug(id)) {
      validPreferred.push(id);
    } else {
      rejectedNonFree.push(id);
    }
  }
  return { validPreferred, rejectedNonFree };
}

export function buildOpenRouterCandidateQueue({ requestedModel = "", verifiedIds = [], env = process.env } = {}) {
  const verifiedSet = new Set(verifiedIds);
  if (verifiedSet.size === 0) return [];

  const queue = [];
  const seen = new Set();
  const pushIfVerified = (id) => {
    const clean = String(id || "").trim();
    if (clean && verifiedSet.has(clean) && !seen.has(clean)) {
      seen.add(clean);
      queue.push(clean);
    }
  };

  // 1. Honor client's requested model ONLY if verified $0 active in live OpenRouter API
  pushIfVerified(requestedModel);
  // 2. Operator-configured preferred free model(s) via Render env vars (no code edit needed)
  const { validPreferred } = getConfiguredOpenRouterFreeModels(env);
  for (const envId of validPreferred) {
    pushIfVerified(envId);
  }
  // 3. Official zero-cost OpenRouter Free Router
  pushIfVerified(OPENROUTER_AUTO_FREE_MODEL);
  // 4. Remaining verified $0 free models from OpenRouter API
  for (const liveId of verifiedIds) {
    pushIfVerified(liveId);
  }
  return queue;
}

export function isAllowedFreeModel(provider, modelId) {
  const model = String(modelId || "").trim();
  if (!model || model.includes("..")) return false;
  if (provider === "openrouter") {
    // Strictly allow only OpenRouter models ending in :free or the official openrouter/free router
    return isOpenRouterFreeSlug(model);
  }
  return ALLOWED_MODELS[provider]?.has(model) === true;
}

export function sanitizeErrorMessage(raw, secretsToRedact = []) {
  let text = String(raw || "").trim();
  if (!text) return "";
  for (const secret of secretsToRedact) {
    const clean = String(secret || "").trim();
    if (clean.length >= 8 && text.includes(clean)) {
      text = text.split(clean).join("[REDACTED]");
    }
  }
  return text
    .replace(/sk-or-v1-[a-zA-Z0-9_-]+/gi, "[REDACTED]")
    .replace(/sk-[a-zA-Z0-9_-]+/gi, "[REDACTED]")
    .replace(/AIza[a-zA-Z0-9_-]+/g, "[REDACTED]")
    .replace(/Bearer\s+[a-zA-Z0-9._-]+/gi, "Bearer [REDACTED]")
    .replace(/(api[_-]?key|token|secret)\s*[:=]\s*[^\s,;]+/gi, "$1=[REDACTED]")
    .slice(0, 220);
}

export function extractUpstreamErrorDetail(data, secretsToRedact = []) {
  const cfError = Array.isArray(data?.errors) ? data.errors[0] : null;
  const cfDetail = cfError
    ? [cfError.message, cfError.code ? `(code ${cfError.code})` : ""].filter(Boolean).join(" ")
    : "";
  const raw =
    data?.error?.message ||
    cfDetail ||
    data?.message ||
    data?.detail ||
    "";
  return sanitizeErrorMessage(raw, secretsToRedact);
}

function classifyAuthOrPermission(provider, status, errDetail) {
  const lower = String(errDetail || "").toLowerCase();
  if (provider === "cloudflare") {
    if (status === 403 || lower.includes("permission") || lower.includes("9109") || lower.includes("not authorized")) {
      return "PERMISSION";
    }
    if (status === 401 || lower.includes("10000") || lower.includes("authentication")) {
      return "AUTHENTICATION";
    }
    return "AUTHENTICATION_OR_PERMISSION";
  }
  return status === 403 ? "PERMISSION" : "AUTHENTICATION";
}

function buildAuthFailureMessage(provider, errDetail) {
  const detailSuffix = errDetail ? ` [${errDetail}]` : "";
  if (provider === "openrouter") {
    return `OpenRouter ปฏิเสธสิทธิ์ (HTTP 401)${detailSuffix}: OPENROUTER_API_KEY บน Render อาจหมดอายุ ถูกลบ ใช้ Key ผิดประเภท หรือมีช่องว่าง/คำว่า Bearer ปนอยู่`;
  }
  if (provider === "cloudflare") {
    return `Cloudflare ปฏิเสธสิทธิ์ (HTTP 401/403)${detailSuffix}: ตรวจสอบ CLOUDFLARE_API_TOKEN (ต้องมีสิทธิ์ทั้ง Account > Workers AI > Read และ Edit) และ CLOUDFLARE_ACCOUNT_ID บน Render`;
  }
  if (provider === "gemini") {
    return `Gemini ปฏิเสธสิทธิ์ (HTTP 401/403)${detailSuffix}: ตรวจสอบ GEMINI_API_KEY และสิทธิ์ Generative Language API บน Google AI Studio`;
  }
  return `${provider} ปฏิเสธสิทธิ์ (HTTP 401)${detailSuffix}`;
}

export function classifyCloudflareUpstreamFailure(status, data, modelId = "", secretsToRedact = []) {
  const cfCode = Number(data?.errors?.[0]?.code || 0);
  const errDetail = extractUpstreamErrorDetail(data, secretsToRedact);
  const lower = errDetail.toLowerCase();
  const detailSuffix = errDetail ? `: ${errDetail}` : "";

  if (
    status === 429 ||
    cfCode === 3036 ||
    lower.includes("daily free allocation") ||
    (lower.includes("neurons") && lower.includes("limit"))
  ) {
    return {
      httpStatus: 429,
      quotaStatus: "LIMIT_REACHED",
      errorCategory: "QUOTA",
      message: `cloudflare โควตาฟรี 10,000 Neurons/วัน เต็มแล้ว (HTTP 429)${detailSuffix} — หยุดเรียกอัตโนมัติ (ไม่เปิด Billing)`
    };
  }

  if (status === 402) {
    return {
      httpStatus: 402,
      quotaStatus: "PAID_BLOCKED",
      errorCategory: "BILLING",
      message: `cloudflare ต้องใช้แผนชำระเงิน (HTTP 402)${detailSuffix} — บล็อกอัตโนมัติ`
    };
  }

  if (
    cfCode === 7003 ||
    cfCode === 1001 ||
    lower.includes("could not route to") ||
    lower.includes("invalid account") ||
    lower.includes("account not found") ||
    lower.includes("unknown account")
  ) {
    return {
      httpStatus: status === 404 ? 404 : 400,
      quotaStatus: "UNAVAILABLE",
      errorCategory: "ACCOUNT_ID",
      message: `cloudflare Account ID ไม่ถูกต้องหรือไม่ตรงกับสิทธิ์ของ Token (HTTP ${status})${detailSuffix}`
    };
  }

  if (
    status === 403 ||
    cfCode === 9109 ||
    lower.includes("permission") ||
    lower.includes("not authorized") ||
    lower.includes("unauthorized to access")
  ) {
    return {
      httpStatus: status === 403 ? 403 : 401,
      quotaStatus: "UNAVAILABLE",
      errorCategory: "PERMISSION",
      message: `cloudflare Token ขาดสิทธิ์ใช้งาน Workers AI (Permission Error HTTP ${status})${detailSuffix} — ต้องเปิดสิทธิ์ Account > Workers AI > Read และ Edit`
    };
  }

  if (
    status === 401 ||
    cfCode === 10000 ||
    lower.includes("authentication error") ||
    lower.includes("invalid access token") ||
    lower.includes("unable to authenticate")
  ) {
    return {
      httpStatus: 401,
      quotaStatus: "UNAVAILABLE",
      errorCategory: "AUTHENTICATION",
      message: `cloudflare ยืนยันตัวตนไม่สำเร็จ (Authentication Error HTTP ${status})${detailSuffix} — ตรวจสอบ CLOUDFLARE_API_TOKEN (ห้ามใช้ Global API Key และต้องไม่หมดอายุ)`
    };
  }

  if (
    status === 404 ||
    status === 410 ||
    cfCode === 5007 ||
    cfCode === 3040 ||
    lower.includes("no such model") ||
    lower.includes("model not found") ||
    lower.includes("deprecated")
  ) {
    return {
      httpStatus: status === 410 ? 410 : 404,
      quotaStatus: "UNAVAILABLE",
      errorCategory: "MODEL",
      message: `cloudflare ไม่พบโมเดลฟรี "${modelId}" หรือโมเดลถูกปลดระวางแล้ว (HTTP ${status})${detailSuffix}`
    };
  }

  if (status === 400 || status === 422) {
    return {
      httpStatus: status,
      quotaStatus: "UNAVAILABLE",
      errorCategory: "REQUEST_FORMAT",
      message: `cloudflare รูปแบบคำขอหรือพารามิเตอร์ไม่ถูกต้อง (HTTP ${status})${detailSuffix}`
    };
  }

  return {
    httpStatus: status || 502,
    quotaStatus: "UNAVAILABLE",
    errorCategory: "UPSTREAM",
    message: `cloudflare Error HTTP ${status}${detailSuffix}`
  };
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

  let openRouterCatalogCache = {
    fetchedAt: 0,
    ids: []
  };

  async function getVerifiedOpenRouterFreeCatalog({ forceRefresh = false } = {}) {
    const now = Date.now();
    if (
      !forceRefresh &&
      openRouterCatalogCache.ids.length > 0 &&
      now - openRouterCatalogCache.fetchedAt < OPENROUTER_CATALOG_TTL_MS
    ) {
      return { ok: true, ids: openRouterCatalogCache.ids };
    }

    try {
      const modelsRes = await fetchImpl(OPENROUTER_CATALOG_URL, {
        method: "GET",
        signal: AbortSignal.timeout(12_000)
      });
      if (!modelsRes.ok) {
        return { ok: false, ids: [], status: modelsRes.status };
      }
      const payload = await modelsRes.json().catch(() => null);
      const ids = filterVerifiedOpenRouterFreeModels(payload);
      openRouterCatalogCache = {
        fetchedAt: Date.now(),
        ids
      };
      return { ok: ids.length > 0, ids };
    } catch (err) {
      return {
        ok: false,
        ids: [],
        error: sanitizeErrorMessage(err?.message) || "Failed to fetch OpenRouter models"
      };
    }
  }

  app.get("/v1/providers/status", rateLimitMiddleware, (_req, res) => {
    res.json({
      ok: true,
      providers: getServerProviderAvailability(env)
    });
  });

  app.get("/v1/openrouter/free-models", rateLimitMiddleware, async (req, res) => {
    const forceRefresh = req.query?.refresh === "1" || req.query?.refresh === "true";
    const catalog = await getVerifiedOpenRouterFreeCatalog({ forceRefresh });
    const { validPreferred, rejectedNonFree } = getConfiguredOpenRouterFreeModels(env);
    const candidates = buildOpenRouterCandidateQueue({
      verifiedIds: catalog.ids,
      env
    });

    if (!catalog.ok || candidates.length === 0) {
      return res.status(503).json({
        ok: false,
        quotaStatus: "UNAVAILABLE",
        verifiedFreeModels: [],
        activeDefaultModel: null,
        rejectedNonFreeEnvModelsCount: rejectedNonFree.length,
        message: "ไม่พบโมเดล OpenRouter Free ($0) ที่ใช้งานได้ในขณะนี้"
      });
    }

    return res.json({
      ok: true,
      quotaStatus: "FREE",
      activeDefaultModel: candidates[0],
      configuredPreferredModels: validPreferred,
      verifiedFreeModelsCount: catalog.ids.length,
      verifiedFreeModels: catalog.ids
    });
  });

  app.post("/v1/ai/test", rateLimitMiddleware, async (req, res) => {
    const provider = String(req.body?.provider || "").toLowerCase();
    const requestedModel = String(req.body?.model || "").trim();

    if (provider === "cloudflare") {
      const cfCreds = validateCloudflareCredentials(env);
      if (!cfCreds.ok) {
        return res.status(cfCreds.status).json({
          ok: false,
          quotaStatus: "UNAVAILABLE",
          errorCategory: cfCreds.errorCategory,
          message: cfCreds.message
        });
      }

      try {
        // Step 1: Verify Workers AI:Read + Account ID via models/search
        const searchRes = await fetchImpl(
          `https://api.cloudflare.com/client/v4/accounts/${cfCreds.accountId}/ai/models/search?per_page=1`,
          {
            headers: { Authorization: `Bearer ${cfCreds.token}` },
            signal: AbortSignal.timeout(15_000)
          }
        );

        if (!searchRes.ok) {
          const searchData = await searchRes.json().catch(() => ({}));
          const classified = classifyCloudflareUpstreamFailure(
            searchRes.status,
            searchData,
            requestedModel,
            [cfCreds.token]
          );
          return res.status(classified.httpStatus).json({
            ok: false,
            quotaStatus: classified.quotaStatus,
            errorCategory: classified.errorCategory,
            message: classified.message
          });
        }

        // Step 2: Verify Workers AI:Edit inference permission with minimal 4-token Free Tier check
        const testModel = isAllowedFreeModel("cloudflare", requestedModel)
          ? requestedModel
          : DEFAULT_CLOUDFLARE_TEST_MODEL;

        const runRes = await fetchImpl(
          `https://api.cloudflare.com/client/v4/accounts/${cfCreds.accountId}/ai/v1/chat/completions`,
          {
            method: "POST",
            headers: {
              Authorization: `Bearer ${cfCreds.token}`,
              "Content-Type": "application/json"
            },
            body: JSON.stringify({
              model: testModel,
              messages: [{ role: "user", content: "OK" }],
              max_tokens: 4,
              temperature: 0
            }),
            signal: AbortSignal.timeout(20_000)
          }
        );

        if (runRes.ok) {
          return res.json({
            ok: true,
            quotaStatus: "FREE",
            testedModel: testModel,
            message: `เชื่อมต่อ cloudflare สำเร็จ (Free Tier • สิทธิ์ Read/Edit ครบ • โมเดล ${testModel})`
          });
        }

        const runData = await runRes.json().catch(() => ({}));
        if (runRes.status === 401 || runRes.status === 403) {
          const detail = extractUpstreamErrorDetail(runData, [cfCreds.token]);
          return res.status(runRes.status).json({
            ok: false,
            quotaStatus: "UNAVAILABLE",
            errorCategory: "PERMISSION",
            message: `cloudflare Token อ่านรายการโมเดลได้ แต่ไม่มีสิทธิ์รัน AI (Workers AI:Edit — HTTP ${runRes.status})${detail ? `: ${detail}` : ""} — กรุณาเพิ่มสิทธิ์ Account > Workers AI > Edit`
          });
        }

        const classified = classifyCloudflareUpstreamFailure(
          runRes.status,
          runData,
          testModel,
          [cfCreds.token]
        );
        return res.status(classified.httpStatus).json({
          ok: false,
          quotaStatus: classified.quotaStatus,
          errorCategory: classified.errorCategory,
          message: classified.message
        });
      } catch (err) {
        const errMsg = sanitizeErrorMessage(err?.message, [cfCreds.token]) || "Network timeout";
        return res.status(504).json({
          ok: false,
          quotaStatus: "UNAVAILABLE",
          message: `Backend เชื่อมต่อ cloudflare ล้มเหลว: ${errMsg}`
        });
      }
    }

    const availability = getServerProviderAvailability(env);
    if (!availability[provider]) {
      return res.status(400).json({
        ok: false,
        quotaStatus: "UNAVAILABLE",
        message: `ไม่พบ Secret Key หรือรูปแบบค่าไม่ถูกต้องบนเซิร์ฟเวอร์สำหรับ ${provider}`
      });
    }

    try {
      let upstream;
      if (provider === "openrouter") {
        const key = normalizeSecret(env.OPENROUTER_API_KEY, { stripBearer: true });
        if (!key.startsWith("sk-or-")) {
          return res.status(401).json({
            ok: false,
            quotaStatus: "UNAVAILABLE",
            message: "OPENROUTER_API_KEY รูปแบบไม่ถูกต้อง (ต้องขึ้นต้นด้วย sk-or- และห้ามใช้ Key ของผู้ให้บริการอื่น)"
          });
        }
        upstream = await fetchImpl("https://openrouter.ai/api/v1/auth/key", {
          headers: { Authorization: `Bearer ${key}` },
          signal: AbortSignal.timeout(15_000)
        });
        if (upstream.ok) {
          const catalog = await getVerifiedOpenRouterFreeCatalog({ forceRefresh: true });
          const queue = buildOpenRouterCandidateQueue({
            requestedModel,
            verifiedIds: catalog.ids,
            env
          });
          if (queue.length === 0) {
            return res.status(503).json({
              ok: false,
              quotaStatus: "UNAVAILABLE",
              errorCategory: "MODEL",
              message: "OpenRouter เชื่อมต่อ Key สำเร็จ แต่ไม่พบโมเดล Free ($0) ที่ใช้งานได้ในขณะนี้ (Unavailable)"
            });
          }
          return res.json({
            ok: true,
            quotaStatus: "FREE",
            activeFreeModel: queue[0],
            verifiedFreeModelsCount: catalog.ids.length,
            message: `เชื่อมต่อ OpenRouter สำเร็จ (Free Tier $0 • โมเดลพร้อมใช้: ${queue[0]})`
          });
        }
      } else if (provider === "gemini") {
        const key = normalizeSecret(env.GEMINI_API_KEY);
        const testModel = isAllowedFreeModel("gemini", requestedModel)
          ? requestedModel
          : DEFAULT_GEMINI_TEST_MODEL;
        const safeModel = SAFE_MODEL_SLUG_REGEX.test(testModel) ? testModel : DEFAULT_GEMINI_TEST_MODEL;
        upstream = await fetchImpl(`https://generativelanguage.googleapis.com/v1beta/models/${safeModel}`, {
          headers: { "x-goog-api-key": key },
          signal: AbortSignal.timeout(15_000)
        });
      } else if (provider === "sambanova") {
        const key = normalizeSecret(env.SAMBANOVA_API_KEY, { stripBearer: true });
        upstream = await fetchImpl("https://api.sambanova.ai/v1/models", {
          headers: { Authorization: `Bearer ${key}` },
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

      const data = await upstream.json().catch(() => ({}));
      const errDetail = extractUpstreamErrorDetail(data);

      if (upstream.status === 401 || upstream.status === 403) {
        return res.status(upstream.status).json({
          ok: false,
          quotaStatus: "UNAVAILABLE",
          errorCategory: classifyAuthOrPermission(provider, upstream.status, errDetail),
          message: buildAuthFailureMessage(provider, errDetail)
        });
      }
      if (upstream.status === 404) {
        return res.status(404).json({
          ok: false,
          quotaStatus: "UNAVAILABLE",
          errorCategory: "MODEL",
          message: `${provider} ไม่พบโมเดลฟรีที่เลือก (HTTP 404)${errDetail ? `: ${errDetail}` : ""}`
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
        message: `เชื่อมต่อ ${provider} ไม่สำเร็จ (HTTP ${upstream.status})${errDetail ? `: ${errDetail}` : ""}`
      });
    } catch (err) {
      const errMsg = sanitizeErrorMessage(err?.message) || "Network timeout";
      return res.status(504).json({
        ok: false,
        quotaStatus: "UNAVAILABLE",
        message: `Backend เชื่อมต่อ ${provider} ล้มเหลว: ${errMsg}`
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
      return res.status(400).json({
        ok: false,
        errorCategory: "REQUEST_FORMAT",
        message: "userPrompt is required"
      });
    }

    if (provider === "cloudflare") {
      const cfCreds = validateCloudflareCredentials(env);
      if (!cfCreds.ok) {
        return res.status(cfCreds.status).json({
          ok: false,
          quotaStatus: "UNAVAILABLE",
          errorCategory: cfCreds.errorCategory,
          latencyMs: Date.now() - startedAt,
          message: cfCreds.message
        });
      }
    } else {
      const availability = getServerProviderAvailability(env);
      if (!availability[provider]) {
        return res.status(503).json({
          ok: false,
          quotaStatus: "UNAVAILABLE",
          message: `Provider ${provider} ไม่ได้ตั้งค่า Secret บนเซิร์ฟเวอร์`
        });
      }
    }

    // Strict Free-Tier enforcement on server (never falls back to paid models)
    if (!isAllowedFreeModel(provider, model)) {
      return res.status(403).json({
        ok: false,
        quotaStatus: "PAID_BLOCKED",
        errorCategory: "MODEL",
        message: `บล็อกโดย Server: โมเดล ${model} ไม่อยู่ในรายการ Free Tier ที่อนุญาต`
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
      let resolvedOpenRouterModel = model;
      if (provider === "openrouter") {
        const key = normalizeSecret(env.OPENROUTER_API_KEY, { stripBearer: true });
        if (!key.startsWith("sk-or-")) {
          return res.status(401).json({
            ok: false,
            quotaStatus: "UNAVAILABLE",
            latencyMs: Date.now() - startedAt,
            message: "OPENROUTER_API_KEY รูปแบบไม่ถูกต้อง (ต้องขึ้นต้นด้วย sk-or-)"
          });
        }

        // Verify live $0 OpenRouter models from OpenRouter API instead of guessing static slugs
        let catalog = await getVerifiedOpenRouterFreeCatalog();
        let candidates = buildOpenRouterCandidateQueue({
          requestedModel: model,
          verifiedIds: catalog.ids,
          env
        });

        if (!catalog.ok || candidates.length === 0) {
          return res.status(503).json({
            ok: false,
            quotaStatus: "UNAVAILABLE",
            errorCategory: "MODEL",
            latencyMs: Date.now() - startedAt,
            message: "OpenRouter Unavailable: ไม่พบโมเดล Free (ราคา $0) ที่ใช้งานได้จาก OpenRouter API"
          });
        }

        const attemptedModels = new Set();
        let refreshedAfter404 = false;
        let lastData = {};

        while (attemptedModels.size < MAX_OPENROUTER_FREE_ATTEMPTS) {
          const nextModel = candidates.find((id) => !attemptedModels.has(id));
          if (!nextModel) break;

          // Defense-in-depth: never send any non-free slug upstream
          if (!isOpenRouterFreeSlug(nextModel)) {
            attemptedModels.add(nextModel);
            continue;
          }

          attemptedModels.add(nextModel);
          resolvedOpenRouterModel = nextModel;

          upstream = await fetchImpl("https://openrouter.ai/api/v1/chat/completions", {
            method: "POST",
            headers: {
              Authorization: `Bearer ${key}`,
              "Content-Type": "application/json",
              "HTTP-Referer": "https://aicouncil4.local",
              "X-Title": "AI Council 4"
            },
            body: JSON.stringify({
              model: nextModel,
              messages: chatMessages,
              temperature: 0.6,
              max_tokens: maxTokens
            }),
            signal: AbortSignal.timeout(45_000)
          });

          if (upstream.ok) {
            lastData = await upstream.json().catch(() => ({}));
            const text = String(lastData?.choices?.[0]?.message?.content || "").trim();
            if (!text) {
              return res.status(502).json({
                ok: false,
                latencyMs: Date.now() - startedAt,
                message: "openrouter ตอบกลับเป็นข้อความว่าง"
              });
            }
            return res.json({
              ok: true,
              text,
              model: resolvedOpenRouterModel,
              requestedModel: model,
              fallbackUsed: resolvedOpenRouterModel !== model,
              latencyMs: Date.now() - startedAt
            });
          }

          lastData = await upstream.json().catch(() => ({}));
          if (upstream.status !== 404) {
            // Do NOT retry on 401/403 (auth), 402 (paid blocked), 429 (rate limit), etc.
            break;
          }

          // Model returned 404 (e.g. deprecated/moved to Paid): refresh live $0 catalog once and try next verified free model
          if (!refreshedAfter404) {
            refreshedAfter404 = true;
            catalog = await getVerifiedOpenRouterFreeCatalog({ forceRefresh: true });
            candidates = buildOpenRouterCandidateQueue({
              requestedModel: model,
              verifiedIds: catalog.ids,
              env
            });
          }
        }

        // Handle OpenRouter failure cleanly using the unified error mapper below
        const latencyMs = Date.now() - startedAt;
        const errDetail = extractUpstreamErrorDetail(lastData);
        if (upstream?.status === 401 || upstream?.status === 403) {
          return res.status(upstream.status).json({
            ok: false,
            quotaStatus: "UNAVAILABLE",
            errorCategory: classifyAuthOrPermission("openrouter", upstream.status, errDetail),
            latencyMs,
            message: buildAuthFailureMessage("openrouter", errDetail)
          });
        }
        if (upstream?.status === 429) {
          return res.status(429).json({
            ok: false,
            quotaStatus: "LIMIT_REACHED",
            latencyMs,
            message: "openrouter โควตาฟรีเต็ม / Rate limit (HTTP 429)"
          });
        }
        if (upstream?.status === 402) {
          return res.status(402).json({
            ok: false,
            quotaStatus: "PAID_BLOCKED",
            latencyMs,
            message: "openrouter ต้องใช้เครดิต/ชำระเงิน (HTTP 402) — หยุดเรียกอัตโนมัติ"
          });
        }
        if (!upstream || upstream.status === 404) {
          return res.status(404).json({
            ok: false,
            quotaStatus: "UNAVAILABLE",
            errorCategory: "MODEL",
            latencyMs,
            message: `openrouter ไม่พบโมเดลฟรีที่ใช้งานได้ (HTTP 404 — ลอง ${attemptedModels.size} โมเดลฟรีแล้ว)${errDetail ? `: ${errDetail}` : ""}`
          });
        }
        return res.status(upstream.status).json({
          ok: false,
          quotaStatus: "UNAVAILABLE",
          latencyMs,
          message: `openrouter Error HTTP ${upstream.status}${errDetail ? `: ${errDetail}` : ""}`
        });
      } else if (provider === "gemini") {
        const key = normalizeSecret(env.GEMINI_API_KEY);
        const safeModel = model.replace(/^models\//, "");
        if (!SAFE_MODEL_SLUG_REGEX.test(safeModel)) {
          return res.status(400).json({
            ok: false,
            quotaStatus: "UNAVAILABLE",
            message: "ชื่อโมเดล Gemini ไม่ถูกต้อง"
          });
        }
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
            "x-goog-api-key": key,
            "Content-Type": "application/json"
          },
          body: JSON.stringify(geminiBody),
          signal: AbortSignal.timeout(45_000)
        });
      } else if (provider === "cloudflare") {
        const cfCreds = validateCloudflareCredentials(env);
        if (!cfCreds.ok) {
          return res.status(cfCreds.status).json({
            ok: false,
            quotaStatus: "UNAVAILABLE",
            errorCategory: cfCreds.errorCategory,
            latencyMs: Date.now() - startedAt,
            message: cfCreds.message
          });
        }
        try {
          upstream = await fetchImpl(
            `https://api.cloudflare.com/client/v4/accounts/${cfCreds.accountId}/ai/v1/chat/completions`,
            {
              method: "POST",
              headers: {
                Authorization: `Bearer ${cfCreds.token}`,
                "Content-Type": "application/json"
              },
              body: JSON.stringify({
                model,
                messages: chatMessages,
                temperature: 0.6,
                max_tokens: maxTokens
              }),
              signal: AbortSignal.timeout(45_000)
            }
          );
        } catch (cfErr) {
          const safeMsg = sanitizeErrorMessage(cfErr?.message, [cfCreds.token]) || "Network timeout";
          return res.status(504).json({
            ok: false,
            quotaStatus: "UNAVAILABLE",
            latencyMs: Date.now() - startedAt,
            message: `Backend Timeout/Error (cloudflare): ${safeMsg}`
          });
        }

        const cfData = await upstream.json().catch(() => ({}));
        const cfLatencyMs = Date.now() - startedAt;
        if (!upstream.ok) {
          const classified = classifyCloudflareUpstreamFailure(
            upstream.status,
            cfData,
            model,
            [cfCreds.token]
          );
          return res.status(classified.httpStatus).json({
            ok: false,
            quotaStatus: classified.quotaStatus,
            errorCategory: classified.errorCategory,
            latencyMs: cfLatencyMs,
            message: classified.message
          });
        }

        const cfText = String(
          cfData?.choices?.[0]?.message?.content || cfData?.result?.response || ""
        ).trim();
        if (!cfText) {
          return res.status(502).json({
            ok: false,
            quotaStatus: "UNAVAILABLE",
            latencyMs: cfLatencyMs,
            message: "cloudflare ตอบกลับเป็นข้อความว่าง"
          });
        }
        return res.json({
          ok: true,
          text: cfText,
          model,
          latencyMs: cfLatencyMs
        });
      } else {
        const key = normalizeSecret(env.SAMBANOVA_API_KEY, { stripBearer: true });
        upstream = await fetchImpl("https://api.sambanova.ai/v1/chat/completions", {
          method: "POST",
          headers: {
            Authorization: `Bearer ${key}`,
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
        const errDetail = extractUpstreamErrorDetail(data);
        if (upstream.status === 401 || upstream.status === 403) {
          return res.status(upstream.status).json({
            ok: false,
            quotaStatus: "UNAVAILABLE",
            errorCategory: classifyAuthOrPermission(provider, upstream.status, errDetail),
            latencyMs,
            message: buildAuthFailureMessage(provider, errDetail)
          });
        }
        if (upstream.status === 404) {
          return res.status(404).json({
            ok: false,
            quotaStatus: "UNAVAILABLE",
            errorCategory: "MODEL",
            latencyMs,
            message: `${provider} ไม่พบโมเดลฟรี "${model}" (HTTP 404)${errDetail ? `: ${errDetail}` : ""}`
          });
        }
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
      const errMsg = sanitizeErrorMessage(err?.message) || "Network timeout";
      return res.status(504).json({
        ok: false,
        latencyMs: Date.now() - startedAt,
        message: `Backend Timeout/Error: ${errMsg}`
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
