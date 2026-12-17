// Pin the current Flash model from Google AI Studio (verify before deploy that
// this model ID is active and callable by your key; a retired model returns 502
// and causes the app to silently fall back to the offline café scene).
const GEMINI_MODEL = "gemini-2.5-flash";

export default {
  async fetch(req, env) {
    if (req.method !== "POST") return new Response("Method not allowed", { status: 405 });
    if (req.headers.get("X-FrameLock-Token") !== env.APP_TOKEN)
      return new Response("Unauthorized", { status: 401 });

    const encoder = new TextEncoder();
    const raw = await req.text();
    const bytes = encoder.encode(raw).length;
    if (bytes > 24000) return new Response("Too large", { status: 413 });

    let body;
    try {
      body = JSON.parse(raw);
    } catch {
      return new Response("Bad JSON", { status: 400 });
    }

    const { systemPrompt, userPrompt } = body ?? {};
    if (
      typeof systemPrompt !== "string" ||
      typeof userPrompt !== "string" ||
      encoder.encode(systemPrompt).length > 1500 ||
      encoder.encode(userPrompt).length > 9000 ||
      !systemPrompt.startsWith("You are a film continuity assistant")
    ) {
      return new Response("Rejected", { status: 400 });
    }

    const r = await fetch(
      `https://generativelanguage.googleapis.com/v1beta/models/${GEMINI_MODEL}:generateContent`,
      {
        method: "POST",
        headers: { "Content-Type": "application/json", "x-goog-api-key": env.GEMINI_API_KEY },
        body: JSON.stringify({
          systemInstruction: { parts: [{ text: systemPrompt }] },
          contents: [{ role: "user", parts: [{ text: userPrompt }] }],
          generationConfig: { responseMimeType: "application/json", temperature: 0 }
        })
      }
    );
    if (!r.ok) return new Response("Upstream error", { status: 502 });
    const data = await r.json();
    const text = data?.candidates?.[0]?.content?.parts?.[0]?.text ?? "";
    return Response.json({ json: text });
  }
};
