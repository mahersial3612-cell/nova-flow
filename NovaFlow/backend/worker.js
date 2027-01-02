// Nova Flow AI backend for Cloudflare Workers.
// Secrets (set in the Cloudflare dashboard, never in the Android app):
//   GEMINI_API_KEY  your Google AI Studio key
//   APP_TOKEN       a long password you invent; type the same one into the app
// Optional variable:
//   GEMINI_MODEL    defaults to gemini-3.8-flash

const json = (data, status = 200) =>
  new Response(JSON.stringify(data), { status, headers: { "Content-Type": "application/json" } });

export default {
  async fetch(request, env) {
    // Opening the URL in a browser shows whether the secrets are set (never their values).
    if (request.method === "GET") {
      return json({ service: "nova-backend", geminiKeySet: !!env.GEMINI_API_KEY, appTokenSet: !!env.APP_TOKEN });
    }
    if (request.method !== "POST") return json({ error: "Use POST" }, 405);
    if (!env.GEMINI_API_KEY || !env.APP_TOKEN) return json({ error: "Server secrets are not set" }, 500);
    if (request.headers.get("Authorization") !== `Bearer ${env.APP_TOKEN}`) {
      return json({ error: "Wrong app password" }, 401);
    }

    let input;
    try {
      const text = await request.text();
      if (text.length > 60000) return json({ error: "Request too large" }, 413);
      input = JSON.parse(text);
    } catch {
      return json({ error: "Invalid JSON" }, 400);
    }
    if (!Array.isArray(input.messages) || input.messages.length === 0) {
      return json({ error: "No messages" }, 400);
    }

    const contents = input.messages.slice(-20).map((m) => ({
      role: m.role === "assistant" ? "model" : "user",
      parts: [{ text: String(m.content) }],
    }));
    const model = env.GEMINI_MODEL || "gemini-3.8-flash";

    let response;
    try {
      response = await fetch(
        `https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent`,
        {
          method: "POST",
          headers: { "Content-Type": "application/json", "x-goog-api-key": env.GEMINI_API_KEY },
          body: JSON.stringify({
            systemInstruction: { parts: [{ text: String(input.system || "") }] },
            contents,
          }),
        },
      );
    } catch {
      return json({ error: "Could not reach the AI provider" }, 502);
    }

    const data = await response.json().catch(() => ({}));
    if (!response.ok) {
      return json({ error: data.error?.message || `AI provider error ${response.status}` }, 502);
    }
    const reply = (data.candidates?.[0]?.content?.parts || [])
      .filter((p) => !p.thought)
      .map((p) => p.text || "")
      .join("")
      .trim();
    return reply ? json({ reply }) : json({ error: "The AI returned an empty answer" }, 502);
  },
};
