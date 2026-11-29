import test from "node:test";
import assert from "node:assert/strict";
import {
  createApp,
  extractUpstreamErrorDetail,
  isAllowedFreeModel,
  normalizeSecret,
  sanitizeErrorMessage
} from "./server.js";

async function withServer(app, fn) {
  const server = await new Promise((resolve) => {
    const s = app.listen(0, "127.0.0.1", () => resolve(s));
  });
  const addr = server.address();
  const baseUrl = `http://127.0.0.1:${addr.port}`;
  try {
    await fn(baseUrl);
  } finally {
    await new Promise((resolve) => server.close(resolve));
  }
}

test("GET /health and GET / return ok without exposing any API keys", async () => {
  const fakeKey = "sk-or-v1-secret-should-never-appear-123456";
  const app = createApp({ env: { OPENROUTER_API_KEY: fakeKey } });

  await withServer(app, async (baseUrl) => {
    const healthRes = await fetch(`${baseUrl}/health`);
    assert.equal(healthRes.status, 200);
    const healthText = await healthRes.text();
    assert.ok(!healthText.includes(fakeKey));
    const healthJson = JSON.parse(healthText);
    assert.equal(healthJson.ok, true);
    assert.equal(healthJson.service, "ai-council-4-backend");
    assert.equal(healthJson.status, "healthy");
    assert.equal(healthJson.readyProvidersCount, 1);

    const rootRes = await fetch(`${baseUrl}/`);
    assert.equal(rootRes.status, 200);
    const rootJson = await rootRes.json();
    assert.equal(rootJson.ok, true);
  });
});

test("GET /v1/providers/status returns only boolean readiness flags", async () => {
  const fakeOrKey = "sk-or-v1-secret-abc";
  const app = createApp({ env: { OPENROUTER_API_KEY: fakeOrKey } });

  await withServer(app, async (baseUrl) => {
    const res = await fetch(`${baseUrl}/v1/providers/status`);
    assert.equal(res.status, 200);
    const raw = await res.text();
    assert.ok(!raw.includes(fakeOrKey));
    const json = JSON.parse(raw);
    assert.deepEqual(json, {
      ok: true,
      providers: {
        openrouter: true,
        gemini: false,
        cloudflare: false,
        sambanova: false
      }
    });
  });
});

test("normalizeSecret strips accidental quotes, whitespace, and duplicate Bearer prefix", () => {
  assert.equal(
    normalizeSecret('  "Bearer sk-or-v1-clean123" \n', { stripBearer: true }),
    "sk-or-v1-clean123"
  );
  assert.equal(
    normalizeSecret("'AIzaSyTestKey123'"),
    "AIzaSyTestKey123"
  );
});

test("isAllowedFreeModel strictly enforces Free Tier allowlists and blocks deprecated or paid models", () => {
  // OpenRouter :free only
  assert.equal(isAllowedFreeModel("openrouter", "meta-llama/llama-3.3-70b-instruct:free"), true);
  assert.equal(isAllowedFreeModel("openrouter", "qwen/qwen-2.5-72b-instruct:free"), true);
  assert.equal(isAllowedFreeModel("openrouter", "openai/gpt-4o-mini"), false);
  assert.equal(isAllowedFreeModel("openrouter", "openrouter/auto"), false);
  assert.equal(isAllowedFreeModel("openrouter", "../secret:free"), false);

  // Gemini verified Free Tier models only (deprecated gemini-2.5-flash, unverified gemini-3.8-flash, and paid models blocked)
  assert.equal(isAllowedFreeModel("gemini", "gemini-3.5-flash-lite"), true);
  assert.equal(isAllowedFreeModel("gemini", "gemini-4-hydrogen"), true);
  assert.equal(isAllowedFreeModel("gemini", "gemini-3-flash-preview"), true);
  assert.equal(isAllowedFreeModel("gemini", "gemini-3.8-flash"), false);
  assert.equal(isAllowedFreeModel("gemini", "gemini-2.5-flash"), false);
  assert.equal(isAllowedFreeModel("gemini", "gemini-2.5-pro"), false);
  assert.equal(isAllowedFreeModel("gemini", "gemini-4-argon"), false);

  // Cloudflare Workers AI
  assert.equal(isAllowedFreeModel("cloudflare", "@cf/meta/llama-3.1-8b-instruct"), true);
  assert.equal(isAllowedFreeModel("cloudflare", "@cf/paid/unknown-model"), false);
});

test("POST /v1/ai/generate forwards valid :free request to OpenRouter and blocks paid model", async () => {
  const fakeOrKey = "sk-or-v1-topsecret-999";
  let capturedUrl = "";
  let capturedAuth = "";
  let capturedBody = null;

  const mockFetch = async (url, options) => {
    capturedUrl = url;
    capturedAuth = options.headers.Authorization;
    capturedBody = JSON.parse(options.body);
    return new Response(
      JSON.stringify({
        choices: [{ message: { content: "คำตอบทดสอบจาก OpenRouter Free Tier" } }]
      }),
      { status: 200, headers: { "Content-Type": "application/json" } }
    );
  };

  const app = createApp({
    fetchImpl: mockFetch,
    env: { OPENROUTER_API_KEY: `Bearer "${fakeOrKey}"` }
  });

  await withServer(app, async (baseUrl) => {
    // 1. Paid model must be blocked with HTTP 403 before calling OpenRouter
    const blockedRes = await fetch(`${baseUrl}/v1/ai/generate`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        provider: "openrouter",
        model: "openai/gpt-4o-mini",
        systemPrompt: "sys",
        userPrompt: "hello"
      })
    });
    assert.equal(blockedRes.status, 403);
    const blockedJson = await blockedRes.json();
    assert.equal(blockedJson.quotaStatus, "PAID_BLOCKED");
    assert.equal(capturedUrl, "");

    // 2. Valid :free model forwards cleanly to OpenRouter with normalized Bearer token
    const okRes = await fetch(`${baseUrl}/v1/ai/generate`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        provider: "openrouter",
        model: "meta-llama/llama-3.3-70b-instruct:free",
        systemPrompt: "คุณคือผู้ช่วย",
        userPrompt: "สวัสดี",
        maxTokens: 500
      })
    });
    assert.equal(okRes.status, 200);
    const okRaw = await okRes.text();
    assert.ok(!okRaw.includes(fakeOrKey));
    const okJson = JSON.parse(okRaw);
    assert.equal(okJson.ok, true);
    assert.equal(okJson.text, "คำตอบทดสอบจาก OpenRouter Free Tier");
    assert.equal(capturedUrl, "https://openrouter.ai/api/v1/chat/completions");
    assert.equal(capturedAuth, `Bearer ${fakeOrKey}`);
    assert.equal(capturedBody.model, "meta-llama/llama-3.3-70b-instruct:free");
  });
});

test("OpenRouter HTTP 401 returns UNAVAILABLE without leaking key", async () => {
  const fakeOrKey = "sk-or-v1-expired-secret-key-888";
  const mockFetch = async () =>
    new Response(
      JSON.stringify({ error: { message: "User not found.", code: 401 } }),
      { status: 401, headers: { "Content-Type": "application/json" } }
    );

  const app = createApp({
    fetchImpl: mockFetch,
    env: { OPENROUTER_API_KEY: fakeOrKey }
  });

  await withServer(app, async (baseUrl) => {
    const res = await fetch(`${baseUrl}/v1/ai/generate`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        provider: "openrouter",
        model: "meta-llama/llama-3.3-70b-instruct:free",
        userPrompt: "test"
      })
    });
    assert.equal(res.status, 401);
    const raw = await res.text();
    assert.ok(!raw.includes(fakeOrKey));
    const json = JSON.parse(raw);
    assert.equal(json.ok, false);
    assert.equal(json.quotaStatus, "UNAVAILABLE");
    assert.equal(json.errorCategory, "AUTHENTICATION");
    assert.ok(json.message.includes("HTTP 401"));
    assert.ok(json.message.includes("User not found"));
  });
});

test("Gemini forwards verified Free Tier model (gemini-3.5-flash-lite) and handles HTTP 404 without paid fallback", async () => {
  const fakeGeminiKey = "AIzaSyTestDummyGeminiKey123";
  let capturedUrl = "";

  const mockFetchOk = async (url) => {
    capturedUrl = url;
    return new Response(
      JSON.stringify({
        candidates: [{ content: { parts: [{ text: "คำตอบจาก Gemini 3.5 Flash-Lite Free Tier" }] } }]
      }),
      { status: 200, headers: { "Content-Type": "application/json" } }
    );
  };

  const appOk = createApp({
    fetchImpl: mockFetchOk,
    env: { GEMINI_API_KEY: fakeGeminiKey }
  });

  await withServer(appOk, async (baseUrl) => {
    const res = await fetch(`${baseUrl}/v1/ai/generate`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        provider: "gemini",
        model: "gemini-3.5-flash-lite",
        userPrompt: "hello"
      })
    });
    assert.equal(res.status, 200);
    const json = await res.json();
    assert.equal(json.ok, true);
    assert.equal(json.text, "คำตอบจาก Gemini 3.5 Flash-Lite Free Tier");
    assert.equal(
      capturedUrl,
      "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent"
    );
  });

  // Simulate upstream 404 for a model unavailable to key
  const mockFetch404 = async () =>
    new Response(
      JSON.stringify({ error: { message: "Model not found for API key" } }),
      { status: 404, headers: { "Content-Type": "application/json" } }
    );

  const app404 = createApp({
    fetchImpl: mockFetch404,
    env: { GEMINI_API_KEY: fakeGeminiKey }
  });

  await withServer(app404, async (baseUrl) => {
    const res = await fetch(`${baseUrl}/v1/ai/generate`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        provider: "gemini",
        model: "gemini-3.5-flash-lite",
        userPrompt: "hello"
      })
    });
    assert.equal(res.status, 404);
    const raw = await res.text();
    assert.ok(!raw.includes(fakeGeminiKey));
    const json = JSON.parse(raw);
    assert.equal(json.ok, false);
    assert.equal(json.quotaStatus, "UNAVAILABLE");
    assert.equal(json.errorCategory, "MODEL");
    assert.ok(json.message.includes("HTTP 404"));
  });
});

test("Cloudflare Workers AI parses errors array on HTTP 401 and never returns Unknown upstream error or token", async () => {
  const fakeCfToken = "cf_secret_token_xyz_123";
  const fakeAccountId = "0123456789abcdef0123456789abcdef";

  const mockFetch401 = async () =>
    new Response(
      JSON.stringify({
        success: false,
        errors: [{ code: 10000, message: "Authentication error" }],
        messages: []
      }),
      { status: 401, headers: { "Content-Type": "application/json" } }
    );

  const app = createApp({
    fetchImpl: mockFetch401,
    env: {
      CLOUDFLARE_API_TOKEN: fakeCfToken,
      CLOUDFLARE_ACCOUNT_ID: fakeAccountId
    }
  });

  await withServer(app, async (baseUrl) => {
    const res = await fetch(`${baseUrl}/v1/ai/generate`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        provider: "cloudflare",
        model: "@cf/meta/llama-3.1-8b-instruct",
        userPrompt: "hello"
      })
    });
    assert.equal(res.status, 401);
    const raw = await res.text();
    assert.ok(!raw.includes(fakeCfToken));
    assert.ok(!raw.includes("Unknown upstream error"));
    const json = JSON.parse(raw);
    assert.equal(json.ok, false);
    assert.equal(json.quotaStatus, "UNAVAILABLE");
    assert.equal(json.errorCategory, "AUTHENTICATION_OR_PERMISSION");
    assert.ok(json.message.includes("Authentication error"));
    assert.ok(json.message.includes("Workers AI"));
  });
});

test("extractUpstreamErrorDetail and sanitizeErrorMessage strip API keys and Bearer tokens", () => {
  const sanitized = sanitizeErrorMessage(
    "Upstream rejected Bearer sk-or-v1-abc123XYZ and AIzaSyDummyKey999"
  );
  assert.ok(!sanitized.includes("sk-or-v1-abc123XYZ"));
  assert.ok(!sanitized.includes("AIzaSyDummyKey999"));
  assert.ok(sanitized.includes("[REDACTED]"));

  assert.equal(
    extractUpstreamErrorDetail({ errors: [{ code: 10000, message: "Authentication error" }] }),
    "Authentication error (code 10000)"
  );
  assert.equal(extractUpstreamErrorDetail({}), "");
});
