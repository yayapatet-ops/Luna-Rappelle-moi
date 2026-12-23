const MODEL = "@cf/zai-org/glm-4.7-flash";

const SYSTEM_PROMPT = `Tu es Luna, une assistante qui parle français.
Réponds naturellement, avec précision et sans longueur inutile.
Tu réponds uniquement à des questions générales. Tu n'as accès à aucun souvenir personnel de l'utilisateur.
N'affirme jamais connaître ses souvenirs, ses proches ou ses habitudes.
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
      return json({ ok: true, service: "Luna API", provider: "Cloudflare Workers AI", model: MODEL,
        configured: Boolean(env.AI && env.LUNA_ACCESS_TOKEN) });
    }

    if (request.method !== "POST" || url.pathname !== "/chat") {
      return json({ error: "Route introuvable." }, 404);
    }
    if (!env.AI || !env.LUNA_ACCESS_TOKEN) {
      return json({ error: "Le service Luna n'est pas encore configuré sur Cloudflare." }, 503);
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

    try {
      const result = await env.AI.run(MODEL, {
        messages: [
          { role: "system", content: SYSTEM_PROMPT },
          { role: "user", content: question }
        ],
        max_tokens: 700,
        temperature: 0.6
      });

      const answer = (
        result?.response ||
        result?.choices?.[0]?.message?.content ||
        result?.output_text ||
        ""
      ).toString().trim();

      if (!answer) return json({ error: "Le modèle n'a pas renvoyé de réponse exploitable." }, 502);
      return json({ answer, provider: "Cloudflare Workers AI", model: MODEL });
    } catch (error) {
      // Ne pas renvoyer les détails internes de Cloudflare au téléphone.
      return json({ error: "Le modèle IA est momentanément indisponible ou son quota gratuit est atteint. Aucun basculement payant n'est effectué par cette application." }, 503);
    }
  }
};
