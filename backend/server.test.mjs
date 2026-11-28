import test from "node:test";
import assert from "node:assert/strict";
import { createApp, isAllowedFreeModel, sanitizeErrorMessage } from "./server.js";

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

test("isAllowedFreeModel strictly allows OpenRouter :free and blocks paid models", () => {
  assert.equal(isAllowedFreeModel("openrouter", "meta-llama/llama-3.3-70b-instruct:free"), true);
  assert.equal(isAllowedFreeModel("openrouter", "qwen/qwen-2.5-72b-instruct:free"), true);
  assert.equal(isAllowedFreeModel("openrouter", "openai/gpt-4o-mini"), false);
  assert.equal(isAllowedFreeModel("openrouter", "openrouter/auto"), false);
  assert.equal(isAllowedFreeModel("openrouter", "../secret:free"), false);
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
    env: { OPENROUTER_API_KEY: fakeOrKey }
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

    // 2. Valid :free model forwards cleanly to OpenRouter with server Authorization header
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

test("sanitizeErrorMessage strips API keys and Bearer tokens", () => {
  const sanitized = sanitizeErrorMessage(
    "Upstream rejected Bearer sk-or-v1-abc123XYZ and AIzaSyDummyKey999"
  );
  assert.ok(!sanitized.includes("sk-or-v1-abc123XYZ"));
  assert.ok(!sanitized.includes("AIzaSyDummyKey999"));
  assert.ok(sanitized.includes("[REDACTED]"));
});
