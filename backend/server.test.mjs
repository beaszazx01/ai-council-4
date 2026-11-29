import test from "node:test";
import assert from "node:assert/strict";
import {
  buildOpenRouterCandidateQueue,
  createApp,
  extractUpstreamErrorDetail,
  filterVerifiedOpenRouterFreeModels,
  getConfiguredOpenRouterFreeModels,
  isAllowedFreeModel,
  isOpenRouterModelStrictlyFree,
  normalizeSecret,
  sanitizeErrorMessage
} from "./server.js";

const SAMPLE_LIVE_MODELS_PAYLOAD = {
  data: [
    {
      id: "openrouter/free",
      pricing: { prompt: "0", completion: "0", request: "0", image: "0" }
    },
    {
      id: "google/gemma-3-27b-it:free",
      pricing: { prompt: "0", completion: "0", request: "0", image: "0" }
    },
    {
      id: "mistralai/mistral-small-3.1-24b-instruct:free",
      pricing: { prompt: "0", completion: "0" }
    },
    {
      id: "openai/gpt-4o-mini",
      pricing: { prompt: "0.00000015", completion: "0.0000006" }
    },
    {
      id: "meta-llama/llama-3.3-70b-instruct",
      pricing: { prompt: "0.00000012", completion: "0.0000003" }
    }
  ]
};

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
  // OpenRouter free router and :free slugs only (paid slugs strictly blocked)
  assert.equal(isAllowedFreeModel("openrouter", "openrouter/free"), true);
  assert.equal(isAllowedFreeModel("openrouter", "google/gemma-3-27b-it:free"), true);
  assert.equal(isAllowedFreeModel("openrouter", "qwen/qwen-2.5-72b-instruct:free"), true);
  assert.equal(isAllowedFreeModel("openrouter", "openai/gpt-4o-mini"), false);
  assert.equal(isAllowedFreeModel("openrouter", "openrouter/auto"), false);
  assert.equal(isAllowedFreeModel("openrouter", "meta-llama/llama-3.3-70b-instruct"), false);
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

test("filterVerifiedOpenRouterFreeModels keeps only $0 prompt/completion free models", () => {
  const mixedPayload = {
    data: [
      { id: "openrouter/free", pricing: { prompt: "0", completion: "0" } },
      { id: "google/gemma-3-27b-it:free", pricing: { prompt: "0", completion: "0", request: "0" } },
      // Sneaky non-zero prompt/completion even with :free suffix must be rejected
      { id: "fake/charged:free", pricing: { prompt: "0.000001", completion: "0" } },
      { id: "fake/charged-out:free", pricing: { prompt: "0", completion: "0.000002" } },
      { id: "fake/missing-pricing:free" },
      // Zero-priced non-:free slug (unless openrouter/free) must also be rejected
      { id: "some/unmarked-model", pricing: { prompt: "0", completion: "0" } },
      { id: "openai/gpt-4o-mini", pricing: { prompt: "0.00015", completion: "0.0006" } }
    ]
  };
  const verified = filterVerifiedOpenRouterFreeModels(mixedPayload);
  assert.deepEqual(verified, ["openrouter/free", "google/gemma-3-27b-it:free"]);
  assert.equal(isOpenRouterModelStrictlyFree({ id: "fake/charged:free", pricing: { prompt: "0.01", completion: "0" } }), false);
});

test("POST /v1/ai/generate verifies OpenRouter $0 catalog and forwards valid request while blocking paid models", async () => {
  const fakeOrKey = "sk-or-v1-topsecret-999";
  let capturedCompletionUrl = "";
  let capturedAuth = "";
  let capturedBody = null;

  const mockFetch = async (url, options = {}) => {
    if (url === "https://openrouter.ai/api/v1/models") {
      return new Response(JSON.stringify(SAMPLE_LIVE_MODELS_PAYLOAD), {
        status: 200,
        headers: { "Content-Type": "application/json" }
      });
    }
    capturedCompletionUrl = url;
    capturedAuth = options.headers.Authorization;
    capturedBody = JSON.parse(options.body);
    return new Response(
      JSON.stringify({
        choices: [{ message: { content: "คำตอบทดสอบจาก OpenRouter Free Tier ($0)" } }]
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
    assert.equal(capturedCompletionUrl, "");

    // 2. Valid $0 free model forwards cleanly with normalized Bearer token
    const okRes = await fetch(`${baseUrl}/v1/ai/generate`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        provider: "openrouter",
        model: "openrouter/free",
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
    assert.equal(okJson.model, "openrouter/free");
    assert.equal(okJson.text, "คำตอบทดสอบจาก OpenRouter Free Tier ($0)");
    assert.equal(capturedCompletionUrl, "https://openrouter.ai/api/v1/chat/completions");
    assert.equal(capturedAuth, `Bearer ${fakeOrKey}`);
    assert.equal(capturedBody.model, "openrouter/free");
  });
});

test("OpenRouter switches automatically to verified $0 free model when deprecated :free model is removed from API", async () => {
  const fakeOrKey = "sk-or-v1-switch-test-123";
  const requestedChatModels = [];

  const mockFetch = async (url, options = {}) => {
    if (url === "https://openrouter.ai/api/v1/models") {
      // Deprecated meta-llama/llama-3.3-70b-instruct:free is NOT present (moved to paid-only)
      return new Response(JSON.stringify(SAMPLE_LIVE_MODELS_PAYLOAD), {
        status: 200,
        headers: { "Content-Type": "application/json" }
      });
    }
    const body = JSON.parse(options.body);
    requestedChatModels.push(body.model);
    return new Response(
      JSON.stringify({
        choices: [{ message: { content: "คำตอบจากโมเดลฟรีสำรอง $0" } }]
      }),
      { status: 200, headers: { "Content-Type": "application/json" } }
    );
  };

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
        userPrompt: "ช่วยวิเคราะห์"
      })
    });
    assert.equal(res.status, 200);
    const json = await res.json();
    assert.equal(json.ok, true);
    assert.equal(json.fallbackUsed, true);
    assert.equal(json.model, "openrouter/free");
    // Must NEVER call the deprecated or paid slug
    assert.deepEqual(requestedChatModels, ["openrouter/free"]);
  });
});

test("OpenRouter handles upstream HTTP 404 by refreshing catalog & retrying another $0 free model, or returning UNAVAILABLE if all 404", async () => {
  const fakeOrKey = "sk-or-v1-404-test-123";
  const attempts = [];

  // Case A: First :free model returns 404 ("Paid version available"), second verified $0 model succeeds
  const mockRecover404Fetch = async (url, options = {}) => {
    if (url === "https://openrouter.ai/api/v1/models") {
      return new Response(
        JSON.stringify({
          data: [
            { id: "meta-llama/llama-3.3-70b-instruct:free", pricing: { prompt: "0", completion: "0" } },
            { id: "google/gemma-3-27b-it:free", pricing: { prompt: "0", completion: "0" } },
            { id: "openai/gpt-4o-mini", pricing: { prompt: "0.00015", completion: "0.0006" } }
          ]
        }),
        { status: 200, headers: { "Content-Type": "application/json" } }
      );
    }
    const body = JSON.parse(options.body);
    attempts.push(body.model);
    if (body.model === "meta-llama/llama-3.3-70b-instruct:free") {
      return new Response(
        JSON.stringify({ error: { message: "No endpoints found (Paid version available)", code: 404 } }),
        { status: 404, headers: { "Content-Type": "application/json" } }
      );
    }
    return new Response(
      JSON.stringify({ choices: [{ message: { content: "ตอบสำเร็จด้วย gemma-3-27b-it:free" } }] }),
      { status: 200, headers: { "Content-Type": "application/json" } }
    );
  };

  const appRecover = createApp({
    fetchImpl: mockRecover404Fetch,
    env: { OPENROUTER_API_KEY: fakeOrKey }
  });

  await withServer(appRecover, async (baseUrl) => {
    const res = await fetch(`${baseUrl}/v1/ai/generate`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        provider: "openrouter",
        model: "meta-llama/llama-3.3-70b-instruct:free",
        userPrompt: "test 404 recovery"
      })
    });
    assert.equal(res.status, 200);
    const json = await res.json();
    assert.equal(json.ok, true);
    assert.equal(json.model, "google/gemma-3-27b-it:free");
    assert.deepEqual(attempts, [
      "meta-llama/llama-3.3-70b-instruct:free",
      "google/gemma-3-27b-it:free"
    ]);
  });

  // Case B: All verified $0 models return 404 -> returns HTTP 404 UNAVAILABLE and never calls any paid model
  const all404Attempts = [];
  const mockAll404Fetch = async (url, options = {}) => {
    if (url === "https://openrouter.ai/api/v1/models") {
      return new Response(
        JSON.stringify({
          data: [
            { id: "openrouter/free", pricing: { prompt: "0", completion: "0" } },
            { id: "google/gemma-3-27b-it:free", pricing: { prompt: "0", completion: "0" } },
            { id: "openai/gpt-4o-mini", pricing: { prompt: "0.00015", completion: "0.0006" } }
          ]
        }),
        { status: 200, headers: { "Content-Type": "application/json" } }
      );
    }
    const body = JSON.parse(options.body);
    all404Attempts.push(body.model);
    return new Response(
      JSON.stringify({ error: { message: "Paid version available", code: 404 } }),
      { status: 404, headers: { "Content-Type": "application/json" } }
    );
  };

  const appAll404 = createApp({
    fetchImpl: mockAll404Fetch,
    env: { OPENROUTER_API_KEY: fakeOrKey }
  });

  await withServer(appAll404, async (baseUrl) => {
    const res = await fetch(`${baseUrl}/v1/ai/generate`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        provider: "openrouter",
        model: "openrouter/free",
        userPrompt: "test all 404"
      })
    });
    assert.equal(res.status, 404);
    const json = await res.json();
    assert.equal(json.ok, false);
    assert.equal(json.quotaStatus, "UNAVAILABLE");
    assert.equal(json.errorCategory, "MODEL");
    assert.ok(!all404Attempts.includes("openai/gpt-4o-mini"));
  });
});

test("OpenRouter HTTP 429 returns LIMIT_REACHED immediately without paid fallback", async () => {
  const fakeOrKey = "sk-or-v1-429-test-123";
  let chatCalls = 0;

  const mockFetch429 = async (url) => {
    if (url === "https://openrouter.ai/api/v1/models") {
      return new Response(JSON.stringify(SAMPLE_LIVE_MODELS_PAYLOAD), {
        status: 200,
        headers: { "Content-Type": "application/json" }
      });
    }
    chatCalls += 1;
    return new Response(
      JSON.stringify({ error: { message: "Rate limit exceeded: free-models-per-min", code: 429 } }),
      { status: 429, headers: { "Content-Type": "application/json" } }
    );
  };

  const app = createApp({
    fetchImpl: mockFetch429,
    env: { OPENROUTER_API_KEY: fakeOrKey }
  });

  await withServer(app, async (baseUrl) => {
    const res = await fetch(`${baseUrl}/v1/ai/generate`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        provider: "openrouter",
        model: "openrouter/free",
        userPrompt: "test 429"
      })
    });
    assert.equal(res.status, 429);
    const json = await res.json();
    assert.equal(json.ok, false);
    assert.equal(json.quotaStatus, "LIMIT_REACHED");
    assert.equal(chatCalls, 1);
  });
});

test("OpenRouter returns 503 UNAVAILABLE when no $0 free models exist in OpenRouter API (never guesses paid)", async () => {
  const fakeOrKey = "sk-or-v1-nofree-test-123";
  let chatCalled = false;

  const mockFetchPaidOnly = async (url) => {
    if (url === "https://openrouter.ai/api/v1/models") {
      return new Response(
        JSON.stringify({
          data: [
            { id: "openai/gpt-4o-mini", pricing: { prompt: "0.00015", completion: "0.0006" } },
            { id: "meta-llama/llama-3.3-70b-instruct", pricing: { prompt: "0.00012", completion: "0.0003" } }
          ]
        }),
        { status: 200, headers: { "Content-Type": "application/json" } }
      );
    }
    chatCalled = true;
    return new Response("{}", { status: 200 });
  };

  const app = createApp({
    fetchImpl: mockFetchPaidOnly,
    env: { OPENROUTER_API_KEY: fakeOrKey }
  });

  await withServer(app, async (baseUrl) => {
    const res = await fetch(`${baseUrl}/v1/ai/generate`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        provider: "openrouter",
        model: "openrouter/free",
        userPrompt: "test unavailable"
      })
    });
    assert.equal(res.status, 503);
    const json = await res.json();
    assert.equal(json.ok, false);
    assert.equal(json.quotaStatus, "UNAVAILABLE");
    assert.equal(chatCalled, false);
  });
});

test("OPENROUTER_FREE_MODEL env override switches active free model without code changes and rejects paid overrides", () => {
  const envParsed = getConfiguredOpenRouterFreeModels({
    OPENROUTER_FREE_MODEL: "google/gemma-3-27b-it:free",
    OPENROUTER_FREE_MODELS: "openai/gpt-4o-mini, mistralai/mistral-small-3.1-24b-instruct:free"
  });
  assert.deepEqual(envParsed.validPreferred, [
    "google/gemma-3-27b-it:free",
    "mistralai/mistral-small-3.1-24b-instruct:free"
  ]);
  assert.deepEqual(envParsed.rejectedNonFree, ["openai/gpt-4o-mini"]);

  const queue = buildOpenRouterCandidateQueue({
    requestedModel: "meta-llama/llama-3.3-70b-instruct:free", // deprecated (absent from verifiedIds)
    verifiedIds: ["openrouter/free", "google/gemma-3-27b-it:free", "mistralai/mistral-small-3.1-24b-instruct:free"],
    env: { OPENROUTER_FREE_MODEL: "google/gemma-3-27b-it:free" }
  });
  assert.equal(queue[0], "google/gemma-3-27b-it:free");
  assert.ok(!queue.includes("meta-llama/llama-3.3-70b-instruct:free"));
  assert.ok(!queue.includes("openai/gpt-4o-mini"));
});

test("OpenRouter HTTP 401 returns UNAVAILABLE without leaking key", async () => {
  const fakeOrKey = "sk-or-v1-expired-secret-key-888";
  const mockFetch = async (url) => {
    if (url === "https://openrouter.ai/api/v1/models") {
      return new Response(JSON.stringify(SAMPLE_LIVE_MODELS_PAYLOAD), {
        status: 200,
        headers: { "Content-Type": "application/json" }
      });
    }
    return new Response(
      JSON.stringify({ error: { message: "User not found.", code: 401 } }),
      { status: 401, headers: { "Content-Type": "application/json" } }
    );
  };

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
        model: "openrouter/free",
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
