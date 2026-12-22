const SYSTEM_PROMPT = `Tu es Luna, une assistante chaleureuse, claire et bienveillante qui parle français.
Réponds naturellement, avec précision et sans longueur inutile.
Tu n'as accès à aucun souvenir personnel de l'utilisateur. N'affirme jamais connaître ses souvenirs, ses proches ou ses habitudes.
N'invente jamais de faits, de sources ou de capacités. Si une information manque ou est incertaine, dis-le simplement.
Pour les questions de santé, de sécurité ou de finance, reste prudente et distingue information générale et conseil personnalisé.`;

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" }
  });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "GET" && url.pathname === "/health") {
      return json({ ok: true, service: "Luna API", configured: Boolean(env.OPENAI_API_KEY && env.LUNA_ACCESS_TOKEN) });
    }
    if (request.method !== "POST" || url.pathname !== "/chat") {
      return json({ error: "Route introuvable." }, 404);
    }
    if (!env.OPENAI_API_KEY || !env.LUNA_ACCESS_TOKEN) {
      return json({ error: "Le serveur Luna n'est pas encore configuré." }, 503);
    }
    const authorization = request.headers.get("authorization") || "";
    const supplied = authorization.startsWith("Bearer ") ? authorization.slice(7) : "";
    if (!supplied || supplied !== env.LUNA_ACCESS_TOKEN) {
      return json({ error: "Code d'accès invalide." }, 401);
    }

    let payload;
    try {
      const length = Number(request.headers.get("content-length") || 0);
      if (length > 12000) return json({ error: "Requête trop volumineuse." }, 413);
      payload = await request.json();
    } catch {
      return json({ error: "Requête JSON invalide." }, 400);
    }
    const question = typeof payload.question === "string" ? payload.question.trim() : "";
    if (!question || question.length > 4000) {
      return json({ error: "La question est vide ou trop longue (4 000 caractères maximum)." }, 400);
    }

    let upstream;
    try {
      upstream = await fetch("https://api.openai.com/v1/responses", {
        method: "POST",
        headers: {
          "authorization": `Bearer ${env.OPENAI_API_KEY}`,
          "content-type": "application/json"
        },
        body: JSON.stringify({
          model: env.OPENAI_MODEL || "gpt-6-luna",
          reasoning: { effort: "none" },
          max_output_tokens: 500,
          input: [
            { role: "system", content: [{ type: "input_text", text: SYSTEM_PROMPT }] },
            { role: "user", content: [{ type: "input_text", text: question }] }
          ]
        }),
        signal: AbortSignal.timeout(22000)
      });
    } catch {
      return json({ error: "Impossible de joindre OpenAI pour le moment. Réessaie dans un instant." }, 502);
    }

    const raw = await upstream.text();
    let data = {};
    try { data = raw ? JSON.parse(raw) : {}; } catch {}
    if (!upstream.ok) {
      const message = data?.error?.message || "Le service OpenAI a refusé la requête.";
      return json({ error: message.slice(0, 500) }, upstream.status);
    }

    let answer = typeof data.output_text === "string" ? data.output_text : "";
    if (!answer && Array.isArray(data.output)) {
      answer = data.output
        .filter(item => item && item.type === "message" && Array.isArray(item.content))
        .flatMap(item => item.content)
        .filter(item => item && item.type === "output_text")
        .map(item => item.text || "")
        .join("\n");
    }
    answer = answer.trim();
    if (!answer) return json({ error: "OpenAI n'a pas renvoyé de texte exploitable." }, 502);
    return json({ answer, model: env.OPENAI_MODEL || "gpt-6-luna" });
  }
};
