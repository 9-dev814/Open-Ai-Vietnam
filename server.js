import express from "express";

const app = express();
app.use(express.json({ limit: "2mb" }));

const PORT = process.env.PORT || 8080;
const GEMINI_API_KEY = process.env.GEMINI_API_KEY;
const OPENAI_API_KEY = process.env.OPENAI_API_KEY;
const GEMINI_MODEL = process.env.GEMINI_MODEL || "gemini-2.5-flash";
const OPENAI_MODEL = process.env.OPENAI_MODEL || "gpt-4.1-mini";
const SUPABASE_URL = process.env.SUPABASE_URL;
const SUPABASE_ANON_KEY = process.env.SUPABASE_ANON_KEY;

app.get("/health", (_req, res) => res.json({ ok: true, service: "do-ai-code" }));

async function verifySupabaseToken(req) {
  const auth = req.headers.authorization || "";
  if (!auth.startsWith("Bearer ")) return null;
  if (!SUPABASE_URL || !SUPABASE_ANON_KEY) return null;
  const response = await fetch(`${SUPABASE_URL}/auth/v1/user`, {
    headers: { apikey: SUPABASE_ANON_KEY, Authorization: auth }
  });
  if (!response.ok) return null;
  return response.json();
}

async function askGemini(prompt) {
  if (!GEMINI_API_KEY) throw new Error("Missing GEMINI_API_KEY");
  const url = `https://generativelanguage.googleapis.com/v1beta/models/${GEMINI_MODEL}:generateContent?key=${GEMINI_API_KEY}`;
  const r = await fetch(url, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      system_instruction: { parts: [{ text: "You are Do AI Code, a precise software engineering assistant. Produce complete, runnable code when asked. Explain file paths and setup briefly. Never claim tests passed unless run." }] },
      contents: [{ role: "user", parts: [{ text: prompt }] }],
      generationConfig: { temperature: 0.3 }
    })
  });
  const data = await r.json();
  if (!r.ok) throw new Error(data.error?.message || `Gemini HTTP ${r.status}`);
  return data.candidates?.[0]?.content?.parts?.map(p => p.text || "").join("\n").trim() || "";
}

async function askOpenAI(prompt) {
  if (!OPENAI_API_KEY) throw new Error("Missing OPENAI_API_KEY");
  const r = await fetch("https://api.openai.com/v1/responses", {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: `Bearer ${OPENAI_API_KEY}` },
    body: JSON.stringify({
      model: OPENAI_MODEL,
      instructions: "You are Do AI Code, a precise software engineering assistant. Produce complete, runnable code when asked. Explain file paths and setup briefly. Never claim tests passed unless run.",
      input: prompt
    })
  });
  const data = await r.json();
  if (!r.ok) throw new Error(data.error?.message || `OpenAI HTTP ${r.status}`);
  const parts = [];
  for (const item of data.output || []) {
    for (const content of item.content || []) if (content.type === "output_text") parts.push(content.text);
  }
  return parts.join("\n").trim();
}

app.post("/api/chat", async (req, res) => {
  try {
    const prompt = String(req.body?.prompt || "").trim();
    const provider = req.body?.provider || "auto";
    if (!prompt) return res.status(400).json({ error: "prompt is required" });
    if (prompt.length > 30000) return res.status(413).json({ error: "prompt too long" });

    // Auth is optional in this starter. When a token is supplied, reject invalid sessions.
    if (req.headers.authorization) {
      const user = await verifySupabaseToken(req);
      if (!user) return res.status(401).json({ error: "Invalid or expired login session" });
    }

    let answer = "";
    let used = "";
    let firstError = "";
    if (provider === "openai") {
      answer = await askOpenAI(prompt); used = "openai";
    } else if (provider === "gemini") {
      answer = await askGemini(prompt); used = "gemini";
    } else {
      try { answer = await askGemini(prompt); used = "gemini"; }
      catch (e) {
        firstError = e.message;
        answer = await askOpenAI(prompt); used = "openai";
      }
    }
    if (!answer) throw new Error("AI returned an empty response");
    res.json({ answer, provider: used, fallback: Boolean(firstError) });
  } catch (e) {
    res.status(502).json({ error: e.message || "AI provider error" });
  }
});

app.listen(PORT, () => console.log(`Do AI Code API listening on ${PORT}`));
